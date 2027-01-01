/*
 * This file is part of git-commit-id-plugin-core by Konrad 'ktoso' Malawski <konrad.malawski@java.pl>
 *
 * git-commit-id-plugin-core is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * git-commit-id-plugin-core is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with git-commit-id-plugin-core.  If not, see <http://www.gnu.org/licenses/>.
 */

package pl.project13.core;

import static java.lang.String.format;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import pl.project13.core.git.GitDescribeConfig;
import pl.project13.core.log.LogInterface;


import java.io.*;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads the information with the native git executable. The environment variable {@code GIT_PATH}
 * can be used to specify its location.
 */
public class NativeGitProvider extends GitDataProvider {

  private transient ProcessRunner runner;

  private boolean fetched;

  // every time is exposed by multiple properties, but should only run git once
  private SupplierEx<Long> commitTimeSupplier;

  private SupplierEx<Long> commitAuthorTimeSupplier;

  final File dotGitDirectory;

  final long nativeGitTimeoutInMs;

  final File canonical;

  /**
   * Creates a provider for the given repository.
   *
   * @param dotGitDirectory the directory in which the git commands are executed
   * @param nativeGitTimeoutInMs the time in milliseconds after which a git command is aborted
   * @param log the logger to use
   * @return the new provider
   */
  @NonNull
  public static NativeGitProvider on(@NonNull File dotGitDirectory, long nativeGitTimeoutInMs, @NonNull LogInterface log) {
    return new NativeGitProvider(dotGitDirectory, nativeGitTimeoutInMs, log);
  }

  NativeGitProvider(@NonNull File dotGitDirectory, long nativeGitTimeoutInMs, @NonNull LogInterface log) {
    super(log);
    this.dotGitDirectory = dotGitDirectory;
    this.nativeGitTimeoutInMs = nativeGitTimeoutInMs;
    resetCommitTimes();
    try {
      this.canonical = dotGitDirectory.getCanonicalFile();
    } catch (IOException ex) {
      throw new RuntimeException(new GitCommitIdExecutionException("Passed a invalid directory, not a GIT repository: " + dotGitDirectory, ex));
    }
  }

  @Override
  public void init() throws GitCommitIdExecutionException {
    // the times depend on the commit that is evaluated
    resetCommitTimes();
  }

  @Override
  public String getBuildAuthorName() throws GitCommitIdExecutionException {
    try {
      return runGitCommand(canonical, nativeGitTimeoutInMs, "config --get user.name");
    } catch (NativeCommandException e) {
      if (e.getExitCode() == 1) { // No config file found
        return "";
      }
      throw new RuntimeException(e);
    }
  }

  @Override
  public String getBuildAuthorEmail() throws GitCommitIdExecutionException {
    try {
      return runGitCommand(canonical, nativeGitTimeoutInMs, "config --get user.email");
    } catch (NativeCommandException e) {
      if (e.getExitCode() == 1) { // No config file found
        return "";
      }
      throw new RuntimeException(e);
    }
  }

  @Override
  public void prepareGitToExtractMoreDetailedRepoInformation() throws GitCommitIdExecutionException {
  }

  @Override
  public String getBranchName() throws GitCommitIdExecutionException {
    if (evalCommitIsNotHead()) {
      // git branch --points-at $evaluateOnCommit
      return getBranchForCommitish(canonical);
    } else {
      // git symbolic-ref --short HEAD
      return getBranchForHead(canonical);
    }
  }

  private boolean evalCommitIsNotHead() {
    return (evaluateOnCommit != null) && !evaluateOnCommit.equals("HEAD");
  }

  private String getBranchForHead(File canonical) throws GitCommitIdExecutionException {
    String branch;
    try {
      branch = runGitCommand(canonical, nativeGitTimeoutInMs, "symbolic-ref --short " + evaluateOnCommit);
    } catch (NativeCommandException e) {
      // it seems that git repo is in 'DETACHED HEAD'-State, using Commit-Id as Branch
      String err = e.getStderr();
      if (err != null) {
        boolean noSymbolicRef = err.contains("ref " + evaluateOnCommit + " is not a symbolic ref");
        boolean noSuchRef = err.contains("No such ref: " + evaluateOnCommit);
        if (noSymbolicRef || noSuchRef) {
          branch = getCommitId();
        } else {
          throw new GitCommitIdExecutionException(e);
        }
      } else {
        throw new GitCommitIdExecutionException(e);
      }
    }
    return branch;
  }

  private String getBranchForCommitish(File canonical) throws GitCommitIdExecutionException {
    String branch = runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "branch --points-at " + evaluateOnCommit);
    if (branch != null && !branch.isEmpty()) {
      // multiple branches could point to the same commit - return them all...
      branch = Stream.of(branch.split("\n"))
              .map(s -> s.replaceAll("[\\* ]+", ""))
              // --points-at returns detached HEAD as branch, we don't like that
              .filter(s -> !s.startsWith("(HEAD detached at"))
              .collect(Collectors.joining(","));
    } else {
      // it seems that nothing is pointing to the commit, using Commit-Id as Branch
      branch = getCommitId();
    }
    return branch;
  }

  @Override
  public String getGitDescribe() throws GitCommitIdExecutionException {
    if (pathFilter != null) {
      // When path filter is present, we need to find the latest commit for that path first
      String latestCommitForPath = findLatestCommitForPath(pathFilter);
      if (latestCommitForPath != null && !latestCommitForPath.isEmpty()) {
        // Use the latest commit that touched this path
        final String argumentsForGitDescribe = getArgumentsForGitDescribe(gitDescribe);
        return runQuietGitCommand(
                canonical, nativeGitTimeoutInMs,
                "describe" + argumentsForGitDescribe + " " + latestCommitForPath);
      }
    }
    // Fallback to normal behavior
    final String argumentsForGitDescribe = getArgumentsForGitDescribe(gitDescribe);
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "describe" + argumentsForGitDescribe);
  }

  private String getArgumentsForGitDescribe(GitDescribeConfig describeConfig) {
    if (describeConfig == null) {
      return "";
    }

    StringBuilder argumentsForGitDescribe = new StringBuilder();
    boolean hasCommitish = evalCommitIsNotHead();
    boolean hasPathFilter = pathFilter != null;

    if (hasCommitish) {
      argumentsForGitDescribe.append(" " + evaluateOnCommit);
    }

    if (describeConfig.isAlways()) {
      argumentsForGitDescribe.append(" --always");
    }

    final String dirtyMark = describeConfig.getDirty();
    if ((dirtyMark != null) && !dirtyMark.isEmpty()) {
      // we can either have evaluateOnCommit or --dirty flag set, but not both
      // also, we can't have path filter and --dirty flag set at the same time
      if (hasCommitish || hasPathFilter) {
        log.warn("You might use strange arguments since it's unfortunately not supported to have evaluateOnCommit/path filter and the --dirty flag for the describe command set at the same time");
      } else {
        argumentsForGitDescribe.append(" --dirty=").append(dirtyMark);
      }
    }

    final String matchOption = describeConfig.getMatch();
    if (matchOption != null && !matchOption.isEmpty()) {
      argumentsForGitDescribe.append(" --match=").append(matchOption);
    }

    argumentsForGitDescribe.append(" --abbrev=").append(describeConfig.getAbbrev());

    if (describeConfig.getTags()) {
      argumentsForGitDescribe.append(" --tags");
    }

    if (describeConfig.getForceLongFormat()) {
      argumentsForGitDescribe.append(" --long");
    }
    return argumentsForGitDescribe.toString();
  }

  @Override
  public String getCommitId() throws GitCommitIdExecutionException {
    // For per-module versions, find the latest commit that touched the module path
    if (pathFilter != null && !pathFilter.isEmpty()) {
      String latestCommitForModule = findLatestCommitForPath(pathFilter);
      if (latestCommitForModule != null && !latestCommitForModule.isEmpty()) {
        // Use the latest commit that touched this module
        return runQuietGitCommand(
                canonical, nativeGitTimeoutInMs,
                "rev-parse " + latestCommitForModule);
      }
    }

    // Fallback to normal logic
    boolean evaluateOnCommitIsSet = evalCommitIsNotHead();
    if (evaluateOnCommitIsSet) {
      // if evaluateOnCommit represents a tag we need to perform the rev-parse on the actual commit reference
      // in case evaluateOnCommit is not a reference rev-list will just return the argument given
      // and thus it's always safe(r) to unwrap it
      // however when evaluateOnCommit is not set we don't want to waste calls to the native binary
      String actualCommitId = runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-list -n 1 " + evaluateOnCommit);
      return runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-parse " + actualCommitId);
    } else {
      return runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-parse HEAD");
    }
  }

  /**
   * Finds the latest commit that touched the specified path using native git.
   * Returns the commit hash or null if no commits found.
   */
  @Nullable
  private String findLatestCommitForPath(@NonNull String path) throws GitCommitIdExecutionException {
    try {
      return runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "log -n 1 --format=%H --no-show-signature " + evaluateOnCommit + " -- " + path);
    } catch (GitCommitIdExecutionException e) {
      log.warn("Failed to find latest commit for path: " + path + ", falling back to normal behavior");
      return null;
    }
  }

  @Override
  public String getAbbrevCommitId() throws GitCommitIdExecutionException {
    // we could run: tryToRunGitCommand(canonical, "rev-parse --short="+abbrevLength+" HEAD");
    // but minimum length for --short is 4, our abbrevLength could be 2
    String commitId = getCommitId();
    String abbrevCommitId = "";

    if (commitId != null && !commitId.isEmpty()) {
      abbrevCommitId = commitId.substring(0, abbrevLength);
    }

    return abbrevCommitId;
  }

  @Override
  public String getCommitTreeIdFull() throws GitCommitIdExecutionException {
    String commitId = getCommitId();
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "rev-parse " + commitId + "^{tree}");
  }

  @Override
  public boolean isDirty() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    return !tryCheckEmptyRunGitCommand(
            canonical, nativeGitTimeoutInMs,
            "status -s" + pathSpec);
  }

  @Override
  public String getCommitAuthorName() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "log -1 --pretty=format:%an --no-show-signature " + evaluateOnCommit + pathSpec);
  }

  @Override
  public String getCommitAuthorEmail() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "log -1 --pretty=format:%ae --no-show-signature " + evaluateOnCommit + pathSpec);
  }

  @Override
  public String getCommitMessageFull() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "log -1 --pretty=format:%B --no-show-signature " + evaluateOnCommit + pathSpec);
  }

  @Override
  public String getCommitMessageShort() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "log -1 --pretty=format:%s --no-show-signature " + evaluateOnCommit + pathSpec);
  }

  @Override
  public String getCommitTime() throws GitCommitIdExecutionException {
    return getSimpleDateFormatWithTimeZone().format(getCommitTimeLong());
  }

  @Override
  public long getCommitTimeLong() throws GitCommitIdExecutionException {
    return commitTimeSupplier.get();
  }

  @Override
  public String getCommitAuthorTime() throws GitCommitIdExecutionException {
    return getSimpleDateFormatWithTimeZone().format(getCommitAuthorTimeLong());
  }

  @Override
  public long getCommitAuthorTimeLong() throws GitCommitIdExecutionException {
    return commitAuthorTimeSupplier.get();
  }

  @Override
  public String getCommitCommitterTime() throws GitCommitIdExecutionException {
    return getSimpleDateFormatWithTimeZone().format(getCommitCommitterTimeLong());
  }

  @Override
  public long getCommitCommitterTimeLong() throws GitCommitIdExecutionException {
    return getCommitTimeLong();
  }

  private void resetCommitTimes() {
    commitTimeSupplier = memoize(() -> readTimeInMs("%ct"));
    commitAuthorTimeSupplier = memoize(() -> readTimeInMs("%at"));
  }

  private long readTimeInMs(String format) throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    String value = runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "log -1 --pretty=format:" + format + " --no-show-signature " + evaluateOnCommit + pathSpec);
    return Long.parseLong(value) * 1000L; // git is "by sec" and java is "by ms"
  }

  @Override
  public String getTags() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    final String result = runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "tag --contains " + evaluateOnCommit + pathSpec);
    return result.replace('\n', ',');
  }

  @Override
  public String getTag() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    final String result = runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "tag --points-at " + evaluateOnCommit + pathSpec);
    return result.replace('\n', ',');
  }

  @Override
  public String getRemoteOriginUrl() throws GitCommitIdExecutionException {
    return getOriginRemote(canonical, nativeGitTimeoutInMs);
  }

  @Override
  public String getClosestTagName() throws GitCommitIdExecutionException {
    if (pathFilter != null) {
      try {
        // When path filter is present, find the latest commit for that path first
        String latestCommitForPath = findLatestCommitForPath(pathFilter);
        if (latestCommitForPath != null && !latestCommitForPath.isEmpty()) {
          // Use git describe on the latest commit that touched this path
          StringBuilder argumentsForGitDescribe = new StringBuilder();
          argumentsForGitDescribe.append("describe " + latestCommitForPath + " --abbrev=0");
          if (gitDescribe != null) {
            if (gitDescribe.getTags()) {
              argumentsForGitDescribe.append(" --tags");
            }

            final String matchOption = gitDescribe.getMatch();
            if (matchOption != null && !matchOption.isEmpty()) {
              argumentsForGitDescribe.append(" --match=").append(matchOption);
            }
          }
          return runGitCommand(canonical, nativeGitTimeoutInMs, argumentsForGitDescribe.toString());
        }
      } catch (Exception e) {
        log.warn("Failed to find tags for path: " + pathFilter + ", falling back to normal behavior");
      }
    }
    // Fallback to normal behavior
    try {
      StringBuilder argumentsForGitDescribe = new StringBuilder();
      argumentsForGitDescribe.append("describe " + evaluateOnCommit + " --abbrev=0");
      if (gitDescribe != null) {
        if (gitDescribe.getTags()) {
          argumentsForGitDescribe.append(" --tags");
        }

        final String matchOption = gitDescribe.getMatch();
        if (matchOption != null && !matchOption.isEmpty()) {
          argumentsForGitDescribe.append(" --match=").append(matchOption);
        }
      }
      return runGitCommand(canonical, nativeGitTimeoutInMs, argumentsForGitDescribe.toString());
    } catch (NativeCommandException e) {
      // could not find any tags to describe
      String reason = e.getMessage();
      if (e.getStderr() != null && e.getStderr().contains("No tags can describe")) {
        // there are matching tags, but none of them is reachable from the commit
        reason += ". " + NO_REACHABLE_TAG_HINT;
      }
      log.debug("Could not find the closest tag of " + evaluateOnCommit + ": " + reason);
    }
    return "";
  }

  @Override
  public String getClosestTagCommitCount() throws GitCommitIdExecutionException {
    String closestTagName = getClosestTagName();
    if (closestTagName != null && !closestTagName.trim().isEmpty()) {
      String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
      return runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-list " + closestTagName + ".." + evaluateOnCommit + " --count" + pathSpec);
    }
    log.debug("Could not count the commits since the closest tag of " + evaluateOnCommit
        + ": no closest tag was found");
    return "";
  }

  @Override
  public String getTagMessageFull(String tagName) throws GitCommitIdExecutionException {
    // %(contents) includes the signature of a signed tag, so ask git for the signature as well
    // (separated by a NUL character, which can't be part of a message) and cut it off
    String contentsAndSignature = readTag(tagName, "%(contents)%00%(contents:signature)");
    int separator = contentsAndSignature.indexOf('\0');
    if (separator < 0) {
      // without a signature the output ends with the separator, which got trimmed
      return contentsAndSignature;
    }
    String contents = contentsAndSignature.substring(0, separator).trim();
    String signature = contentsAndSignature.substring(separator + 1).trim();
    if (contents.endsWith(signature)) {
      contents = contents.substring(0, contents.length() - signature.length()).trim();
    }
    return contents;
  }

  @Override
  public String getTagMessageShort(String tagName) throws GitCommitIdExecutionException {
    return readTag(tagName, "%(contents:subject)");
  }

  private String readTag(String tagName, String format) throws GitCommitIdExecutionException {
    if (tagName == null || tagName.trim().isEmpty()) {
      return "";
    }
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "for-each-ref --format=" + format + " refs/tags/" + tagName);
  }

  @Override
  public String getTotalCommitCount() throws GitCommitIdExecutionException {
    String pathSpec = pathFilter != null ? " -- " + pathFilter : "";
    return runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "rev-list " + evaluateOnCommit + " --count" + pathSpec);
  }

  @Override
  public void finalCleanUp() throws GitCommitIdExecutionException {
  }

  private String getOriginRemote(File directory, long nativeGitTimeoutInMs) throws GitCommitIdExecutionException {
    try {
      String remoteUrl = runGitCommand(directory, nativeGitTimeoutInMs, "ls-remote --get-url");

      return stripCredentialsFromOriginUrl(remoteUrl);
    } catch (NativeCommandException ignore) {
      // No remote configured to list refs from
    }
    return null;
  }

  /**
   * Runs a Git command and returns {@code true} if output was non empty.
   * Can be used to short cut reading output from command when we know it may be a rather long one.
   * Return true if the result is empty.
   **/
  private boolean tryCheckEmptyRunGitCommand(File directory, long nativeGitTimeoutInMs, String gitCommand) {
    try {
      String env = System.getenv("GIT_PATH");
      String exec = env == null ? "git" : env;
      String command = String.format("%s %s", exec, gitCommand);

      return getRunner().runEmpty(directory, nativeGitTimeoutInMs, command);
    } catch (IOException | GitCommitIdExecutionException ex) {
      log.error("Failed to run git command", ex);
      // Error means "non-empty"
      return false;
      // do nothing...
    }
  }

  private String runQuietGitCommand(File directory, long nativeGitTimeoutInMs, String gitCommand) throws GitCommitIdExecutionException {
    final String env = System.getenv("GIT_PATH");
    final String exec = env == null ? "git" : env;
    final String command = String.format("%s %s", exec, gitCommand);

    try {
      return getRunner().run(directory, nativeGitTimeoutInMs, command.trim()).trim();
    } catch (IOException e) {
      throw new GitCommitIdExecutionException(e);
    }
  }

  private String runGitCommand(File directory, long nativeGitTimeoutInMs, String gitCommand) throws GitCommitIdExecutionException {
    final String env = System.getenv("GIT_PATH");
    String exec = env == null ? "git" : env;
    final String command = String.format("%s %s", exec, gitCommand);

    try {
      return getRunner().run(directory, nativeGitTimeoutInMs, command.trim()).trim();
    } catch (NativeCommandException e) {
      throw e;
    } catch (IOException e) {
      throw new GitCommitIdExecutionException(e);
    }
  }

  /** Allows tests to replace the execution of the native git executable. */
  void setRunner(@NonNull ProcessRunner runner) {
    this.runner = runner;
  }

  private ProcessRunner getRunner() {
    if (runner == null) {
      runner = new JavaProcessRunner();
    }
    return runner;
  }

  /** Executes the commands of the {@link NativeGitProvider}. */
  public interface ProcessRunner {
    /** Run a command and return the entire output as a String - naive, we know.
     *
     * @param directory the directory where the command should be executed in
     * @param nativeGitTimeoutInMs the timeout in milliseconds before the command get's terminated
     * @param command the command to execute
     * @return the output obtained from stdout by running the command
     * @throws IOException if any underlying IOError occurred
     * @throws GitCommitIdExecutionException the command execution failed
     */
    String run(File directory, long nativeGitTimeoutInMs, String command) throws IOException, GitCommitIdExecutionException;

    /** Run a command and return false if it contains at least one output line
     *
     * @param directory the directory where the command should be executed in
     * @param nativeGitTimeoutInMs the timeout in milliseconds before the command get's terminated
     * @param command the command to execute
     * @return false if the output of the command contains at least one line on stdout, true otherwise
     * @throws IOException if any underlying IOError occurred
     * @throws GitCommitIdExecutionException the command execution failed
     */
    boolean runEmpty(File directory, long nativeGitTimeoutInMs, String command) throws IOException, GitCommitIdExecutionException;
  }

  /** Indicates that a git command exited with a status other than {@code 0}. */
  public static class NativeCommandException extends GitCommitIdExecutionException {
    private static final long serialVersionUID = 3511033422542257748L;
    /** The exit status of the command. */
    private final int exitCode;
    /** The command that was executed. */
    private final String command;
    /** The directory in which the command was executed. */
    private final File directory;
    /** The standard output of the command. */
    private final String stdout;
    /** The error output of the command. */
    private final String stderr;

    /**
     * Creates an exception for a failed command.
     *
     * @param exitCode the exit status of the command
     * @param command the command that was executed
     * @param directory the directory in which the command was executed
     * @param stdout the standard output of the command
     * @param stderr the error output of the command
     */
    public NativeCommandException(
            int exitCode,
            String command,
            File directory,
            String stdout,
            String stderr) {
      this.exitCode = exitCode;
      this.command = command;
      this.directory = directory;
      this.stdout = stdout;
      this.stderr = stderr;
    }

    /**
     * Provides the exit status of the command.
     *
     * @return the exit status
     */
    public int getExitCode() {
      return exitCode;
    }

    /**
     * Provides the command that was executed.
     *
     * @return the command including its arguments
     */
    public String getCommand() {
      return command;
    }

    /**
     * Provides the directory in which the command was executed.
     *
     * @return the working directory of the command
     */
    public File getDirectory() {
      return directory;
    }

    /**
     * Provides the standard output of the command.
     *
     * @return the output, which is empty if it was not recorded
     */
    public String getStdout() {
      return stdout;
    }

    /**
     * Provides the error output of the command.
     *
     * @return the error output
     */
    public String getStderr() {
      return stderr;
    }

    @Override
    public String getMessage() {
      return format("Git command exited with invalid status [%d]: directory: `%s`, command: `%s`, stdout: `%s`, stderr: `%s`", exitCode, directory, command, stdout, stderr);
    }
  }

  /** Executes the commands as a {@link Process}. */
  protected static class JavaProcessRunner implements ProcessRunner {
    /** Creates a new runner. */
    protected JavaProcessRunner() {
    }

    @Override
    public String run(File directory, long nativeGitTimeoutInMs, String command) throws IOException, GitCommitIdExecutionException {
      String output = "";
      try {
        final StringBuilder commandResult = new StringBuilder();

        final Consumer<String> stdoutConsumer = line -> {
          if (line != null) {
            commandResult.append(line).append('\n');
          }
        };
        runProcess(directory, nativeGitTimeoutInMs, command, stdoutConsumer);

        output = commandResult.toString();
      } catch (final InterruptedException ex) {
        throw new IOException(ex);
      }
      return output;
    }

    @Override
    public boolean runEmpty(File directory, long nativeGitTimeoutInMs, String command) throws IOException, GitCommitIdExecutionException {
      final AtomicBoolean empty = new AtomicBoolean(true);

      try {
        final Consumer<String> stdoutConsumer = line -> {
          empty.set(false);
          // Ignore the content of the line
        };
        runProcess(directory, nativeGitTimeoutInMs, command, stdoutConsumer);
      } catch (final InterruptedException ex) {
        throw new IOException(ex);
      }
      return empty.get(); // was non-empty
    }

    private void runProcess(
            File directory,
            long nativeGitTimeoutInMs,
            String command,
            final Consumer<String> stdoutLineConsumer) throws InterruptedException, IOException, GitCommitIdExecutionException {

      final ProcessBuilder builder = new ProcessBuilder(command.split("\\s"));
      final Process proc = builder.directory(directory).start();

      try (ProcessHandler processHandler = new ProcessHandler(proc, stdoutLineConsumer)) {
        int exitValue = processHandler.exitValue(nativeGitTimeoutInMs, TimeUnit.MILLISECONDS);

        if (exitValue != 0) {
          throw new NativeCommandException(exitValue, command, directory, "", processHandler.getStderr());
        }

      } catch (TimeoutException e) {
        throw new RuntimeException(String.format("GIT-Command '%s' did not finish in %d milliseconds", command, nativeGitTimeoutInMs), e);
      } catch (ExecutionException e) {
        throw new RuntimeException(String.format("Executing GIT-Command '%s' threw an '%s' exception.", command, e.getMessage()), e);
      }
    }
  }

  @Override
  public AheadBehind getAheadBehind() throws GitCommitIdExecutionException {
    try {
      Optional<String> remoteBranch = remoteBranch();
      if (!remoteBranch.isPresent()) {
        return AheadBehind.NO_REMOTE;
      }
      if (!offline) {
        fetch(remoteBranch.get().replaceFirst("/", " "));
      }
      if (!remoteBranchExists(remoteBranch.get())) {
        // the branch is configured to track a branch that does not exist (anymore),
        // e.g. since it got deleted on the remote, which is what jgit reports as no remote as well
        log.debug("Could not find the upstream branch " + remoteBranch.get() + " of the local branch");
        return AheadBehind.NO_REMOTE;
      }
      String localBranchName = getBranchName();
      String ahead = runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-list --right-only --count " + remoteBranch.get() + "..." + localBranchName);
      String behind = runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-list --left-only --count " + remoteBranch.get() + "..." + localBranchName);
      return AheadBehind.of(ahead, behind);
    } catch (Exception e) {
      throw new GitCommitIdExecutionException("Failed to read ahead behind count: " + e.getMessage(), e);
    }
  }

  @Override
  public boolean isCommitPushed() throws GitCommitIdExecutionException {
    String commitId = getCommitId();
    Optional<String> remoteBranch = remoteBranch();
    if (!offline && remoteBranch.isPresent()) {
      fetch(remoteBranch.get().replaceFirst("/", " "));
    }
    if (isInRemoteTrackingBranch(commitId)) {
      return true;
    }
    if (offline || remoteBranch.isPresent() || !hasRemote()) {
      return false;
    }
    // without an upstream branch (e.g. a new branch or a detached HEAD) the commit might
    // be part of any branch, so ask git to update all branches of the default remote
    fetch("");
    return isInRemoteTrackingBranch(commitId);
  }

  private boolean isInRemoteTrackingBranch(String commitId) throws GitCommitIdExecutionException {
    return !runQuietGitCommand(
            canonical, nativeGitTimeoutInMs,
            "for-each-ref --count=1 --format=%(refname) --contains " + commitId + " refs/remotes").isEmpty();
  }

  private boolean hasRemote() throws GitCommitIdExecutionException {
    return !runQuietGitCommand(canonical, nativeGitTimeoutInMs, "remote").isEmpty();
  }

  private Optional<String> remoteBranch() {
    try {
      String remoteRef = runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "symbolic-ref -q " + evaluateOnCommit);
      if (remoteRef == null || remoteRef.isEmpty()) {
        log.debug("Could not find ref for: " + evaluateOnCommit);
        return Optional.empty();
      }
      String remoteBranch = runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "for-each-ref --format=%(upstream:short) " + remoteRef);
      return Optional.ofNullable(remoteBranch.isEmpty() ? null : remoteBranch);
    } catch (Exception e) {
      return Optional.empty();
    }
  }

  private boolean remoteBranchExists(String remoteBranch) throws GitCommitIdExecutionException {
    try {
      runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "rev-parse --verify --quiet " + remoteBranch + "^{commit}");
      return true;
    } catch (NativeCommandException e) {
      // git exits with a non-zero status in case the revision can not be resolved
      return false;
    }
  }

  private void fetch(String remoteAndBranch) {
    if (fetched) {
      return;
    }
    // even when it fails there is no point in trying it again for the next property
    fetched = true;
    try {
      runQuietGitCommand(
              canonical, nativeGitTimeoutInMs,
              "fetch " + remoteAndBranch);
    } catch (Exception e) {
      log.error("Failed to execute fetch", e);
    }
  }

  // Visible for testing
  /**
   * Sets the commit to evaluate. Only meant to be used by tests.
   *
   * @param evaluateOnCommit the commit that should be used as reference to generate the properties
   *     from
   */
  public void setEvaluateOnCommit(String evaluateOnCommit) {
    this.evaluateOnCommit = evaluateOnCommit;
  }
}
