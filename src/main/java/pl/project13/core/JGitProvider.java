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

import org.eclipse.jgit.api.FetchCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.*;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevObject;
import org.eclipse.jgit.revwalk.RevTag;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.revwalk.RevWalkUtils;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.eclipse.jgit.util.FS;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import pl.project13.core.jgit.DescribeResult;
import pl.project13.core.jgit.JGitCommon;
import pl.project13.core.jgit.DescribeCommand;
import pl.project13.core.log.LogInterface;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.eclipse.jgit.storage.file.WindowCacheConfig;

/**
 * Reads the information with JGit, a git implementation in Java. Does not need an installed git.
 */
public class JGitProvider extends GitDataProvider {
  private static final Pattern SIGNATURE_HEADER = Pattern.compile(
      "^-----BEGIN (PGP SIGNATURE|PGP MESSAGE|SSH SIGNATURE|SIGNED MESSAGE)-----", Pattern.MULTILINE);

  private File dotGitDirectory;
  private Repository git;
  private ObjectReader objectReader;
  private RevWalk revWalk;
  private RevCommit evalCommit;
  private JGitCommon jGitCommon;
  private boolean fetched;

  /**
   * Creates a provider for the given repository.
   *
   * @param dotGitDirectory the {@code .git} directory of the repository
   * @param log the logger to use
   * @return the new provider
   */
  @NonNull
  public static JGitProvider on(@NonNull File dotGitDirectory, @NonNull LogInterface log) {
    return new JGitProvider(dotGitDirectory, log);
  }

  JGitProvider(@NonNull File dotGitDirectory, @NonNull LogInterface log) {
    super(log);
    this.dotGitDirectory = dotGitDirectory;
    FS.FileStoreAttributes.setBackground(true);
    this.jGitCommon = new JGitCommon(log);
  }

  @Override
  public void init() throws GitCommitIdExecutionException {
    git = getGitRepository();
    objectReader = git.newObjectReader();
  }

  @Override
  public String getBuildAuthorName() throws GitCommitIdExecutionException {
    String userName = git.getConfig().getString("user", null, "name");
    return Optional.ofNullable(userName).orElse("");
  }

  @Override
  public String getBuildAuthorEmail() throws GitCommitIdExecutionException {
    String userEmail = git.getConfig().getString("user", null, "email");
    return Optional.ofNullable(userEmail).orElse("");
  }

  @Override
  public void prepareGitToExtractMoreDetailedRepoInformation() throws GitCommitIdExecutionException {
    try {
      // For per-module versions, we need to find the latest commit that touched the module path
      if (pathFilter != null && !pathFilter.isEmpty()) {
        String latestCommitForModule = findLatestCommitForPath(pathFilter);
        if (latestCommitForModule != null && !latestCommitForModule.isEmpty()) {
          // Override evaluateOnCommit with the latest commit that touched this module
          this.evaluateOnCommit = latestCommitForModule;
        }
      }

      // more details parsed out bellow
      Ref evaluateOnCommitReference = git.findRef(evaluateOnCommit);
      ObjectId evaluateOnCommitResolvedObjectId = git.resolve(evaluateOnCommit);

      if ((evaluateOnCommitReference == null) && (evaluateOnCommitResolvedObjectId == null)) {
        throw new GitCommitIdExecutionException(
                "Could not get " + evaluateOnCommit + " Ref, are you sure you have set the dotGitDirectory " +
                        "property of this plugin to a valid path (currently set to " + dotGitDirectory + ")?");
      }
      revWalk = new RevWalk(git);
      ObjectId headObjectId;
      if (evaluateOnCommitReference != null) {
        headObjectId = evaluateOnCommitReference.getObjectId();
      } else {
        headObjectId = evaluateOnCommitResolvedObjectId;
      }

      if (headObjectId == null) {
        throw new GitCommitIdExecutionException(
                "Could not get " + evaluateOnCommit + " Ref, are you sure you have some " +
                        "commits in the dotGitDirectory (currently set to " + dotGitDirectory + ")?");
      }
      evalCommit = revWalk.parseCommit(headObjectId);
      revWalk.markStart(evalCommit);
    } catch (GitCommitIdExecutionException e) {
      throw e;
    } catch (Exception e) {
      throw new GitCommitIdExecutionException(e.getMessage(), e);
    }
  }

  /**
   * Finds the latest commit that touched the specified path.
   * Returns the commit hash or null if no commits found.
   */
  @Nullable
  private String findLatestCommitForPath(@NonNull String path) throws GitCommitIdExecutionException {
    try {
      ObjectId start = git.resolve(evaluateOnCommit);
      if (start == null) {
        return null;
      }

      try (Git git = Git.wrap(this.git)) {
        Iterable<RevCommit> commits = git.log()
            .add(start)
            .addPath(path)
            .setMaxCount(1)
            .call();

        Iterator<RevCommit> it = commits.iterator();
        if (it.hasNext()) {
          return it.next().getName();
        }
      }
      return null;
    } catch (Exception e) {
      throw new GitCommitIdExecutionException("Failed to find latest commit for path: " + path, e);
    }
  }

  @Override
  public String getBranchName() throws GitCommitIdExecutionException {
    try {
      if (evalCommitIsNotHead()) {
        return getBranchForCommitish();
      } else {
        return getBranchForHead();
      }
    } catch (IOException e) {
      throw new GitCommitIdExecutionException(e);
    }
  }

  private String getBranchForHead() throws IOException {
    return git.getBranch();
  }

  private String getBranchForCommitish() throws GitCommitIdExecutionException {
    try {
      String commitId = getCommitId();

      boolean evaluateOnCommitPointsToTag = git.getRefDatabase().getRefsByPrefix(Constants.R_TAGS)
              .stream()
              .anyMatch(ref -> Repository.shortenRefName(ref.getName()).equalsIgnoreCase(evaluateOnCommit));

      if (evaluateOnCommitPointsToTag) {
        // 'git branch --points-at' only works for <sha-objects> and <branch> names
        // if the provided evaluateOnCommit points to a tag 'git branch --points-at' returns the commit-id instead
        return commitId;
      }

      List<String> branchesForCommit = git.getRefDatabase().getRefsByPrefix(Constants.R_HEADS)
              .stream()
              .filter(ref -> commitId.equals(ref.getObjectId().name()))
              .map(ref -> Repository.shortenRefName(ref.getName()))
              .distinct()
              .sorted()
              .collect(Collectors.toList());

      String branch = branchesForCommit.stream()
              .collect(Collectors.joining(","));

      if (branch != null && !branch.isEmpty()) {
        return branch;
      } else {
        return commitId;
      }
    } catch (IOException e) {
      throw new GitCommitIdExecutionException(e);
    }
  }

  private boolean evalCommitIsNotHead() {
    return (evaluateOnCommit != null) && !evaluateOnCommit.equals("HEAD");
  }

  @Override
  public String getGitDescribe() throws GitCommitIdExecutionException {
    try {
      Repository repo = getGitRepository();
      DescribeResult describeResult = DescribeCommand
          .on(evaluateOnCommit, repo, log, pathFilter)
          .apply(super.gitDescribe)
          .call();

      return describeResult.toString();
    } catch (GitAPIException ex) {
      throw new GitCommitIdExecutionException("Unable to obtain git.commit.id.describe information", ex);
    }
  }

  @Override
  public String getCommitId() throws GitCommitIdExecutionException {
    return evalCommit.getName();
  }

  @Override
  public String getAbbrevCommitId() throws GitCommitIdExecutionException {
    return getAbbrevCommitId(objectReader, evalCommit, abbrevLength);
  }

  @Override
  public String getCommitTreeIdFull() throws GitCommitIdExecutionException {
    return evalCommit.getTree().getName();
  }

  @Override
  public boolean isDirty() throws GitCommitIdExecutionException {
    try {
      return JGitCommon.isRepositoryInDirtyState(git, pathFilter);
    } catch (GitAPIException e) {
      throw new GitCommitIdExecutionException("Failed to get git status: " + e.getMessage(), e);
    }
  }

  @Override
  public String getCommitAuthorName() throws GitCommitIdExecutionException {
    return evalCommit.getAuthorIdent().getName();
  }

  @Override
  public String getCommitAuthorEmail() throws GitCommitIdExecutionException {
    return evalCommit.getAuthorIdent().getEmailAddress();
  }

  @Override
  public String getCommitMessageFull() throws GitCommitIdExecutionException {
    return evalCommit.getFullMessage().trim();
  }

  @Override
  public String getCommitMessageShort() throws GitCommitIdExecutionException {
    return evalCommit.getShortMessage().trim();
  }

  @Override
  public String getCommitTime() throws GitCommitIdExecutionException {
    return getSimpleDateFormatWithTimeZone().format(getCommitTimeLong());
  }

  @Override
  public long getCommitTimeLong() throws GitCommitIdExecutionException {
    return evalCommit.getCommitTime() * 1000L; // git is "by sec" and java is "by ms"
  }

  @Override
  public String getCommitAuthorTime() throws GitCommitIdExecutionException {
    return getSimpleDateFormatWithTimeZone().format(getCommitAuthorTimeLong());
  }

  @Override
  public long getCommitAuthorTimeLong() throws GitCommitIdExecutionException {
    return evalCommit.getAuthorIdent().getWhen().getTime();
  }

  @Override
  public String getCommitCommitterTime() throws GitCommitIdExecutionException {
    return getSimpleDateFormatWithTimeZone().format(getCommitCommitterTimeLong());
  }

  @Override
  public long getCommitCommitterTimeLong() throws GitCommitIdExecutionException {
    return evalCommit.getCommitterIdent().getWhen().getTime();
  }

  @Override
  public String getRemoteOriginUrl() throws GitCommitIdExecutionException {
    String url = git.getConfig().getString("remote", "origin", "url");
    return stripCredentialsFromOriginUrl(url);
  }

  @Override
  public String getTags() throws GitCommitIdExecutionException {
    try {
      Repository repo = getGitRepository();
      ObjectId headId = evalCommit.toObjectId();
      Collection<String> tags = jGitCommon.getTags(repo, headId);
      return String.join(",", tags);
    } catch (GitAPIException e) {
      log.error(String.format("Unable to extract tags from commit: %s", evalCommit.getName()), e);
      return "";
    }
  }

  @Override
  public String getTag() throws GitCommitIdExecutionException {
    try {
      Repository repo = getGitRepository();
      ObjectId headId = evalCommit.toObjectId();
      Collection<String> tags = jGitCommon.getTag(repo, headId);
      return String.join(",", tags);
    } catch (GitAPIException e) {
      log.error(String.format("Unable to extract tag from commit: %s", evalCommit.getName()), e);
      return "";
    }
  }

  @Override
  public String getClosestTagName() throws GitCommitIdExecutionException {
    if (pathFilter != null) {
      try {
        // When path filter is present, find the latest commit for that path first
        String latestCommitForPath = findLatestCommitForPath(pathFilter);
        if (latestCommitForPath != null && !latestCommitForPath.isEmpty()) {
          // Use jGitCommon.getClosestTagName on the latest commit that touched this path
          Repository repo = getGitRepository();
          return jGitCommon.getClosestTagName(latestCommitForPath, repo, gitDescribe);
        }
      } catch (Exception e) {
        log.warn("Failed to find tags for path: " + pathFilter + ", falling back to normal behavior");
      }
    }
    // Fallback to normal behavior
    Repository repo = getGitRepository();
    try {
      return jGitCommon.getClosestTagName(evaluateOnCommit, repo, gitDescribe);
    } catch (Throwable t) {
      // could not find any tags to describe
      log.debug("Could not find the closest tag of " + evaluateOnCommit + ": " + t);
    }
    return "";
  }

  @Override
  public String getClosestTagCommitCount() throws GitCommitIdExecutionException {
    if (pathFilter != null) {
      try {
        // When path filter is present, we need to find the latest commit for that path first
        String latestCommitForPath = findLatestCommitForPath(pathFilter);
        if (latestCommitForPath != null && !latestCommitForPath.isEmpty()) {
          Repository repo = getGitRepository();
          return jGitCommon.getClosestTagCommitCount(latestCommitForPath, repo, gitDescribe);
        }
      } catch (Exception e) {
        log.warn("Failed to find latest commit for path: " + pathFilter + ", falling back to normal behavior");
      }
    }
    // Fallback to normal behavior
    Repository repo = getGitRepository();
    try {
      return jGitCommon.getClosestTagCommitCount(evaluateOnCommit, repo, gitDescribe);
    } catch (Throwable t) {
      // could not find any tags to describe
      log.debug("Could not count the commits since the closest tag of " + evaluateOnCommit + ": " + t);
    }
    return "";
  }

  @Override
  public String getTagMessageFull(String tagName) throws GitCommitIdExecutionException {
    if (tagName == null || tagName.trim().isEmpty()) {
      return "";
    }
    try (RevWalk walk = new RevWalk(git)) {
      Ref tagRef = git.exactRef(Constants.R_TAGS + tagName);
      if (tagRef == null) {
        log.debug("Could not find the tag " + tagName + " to read its message");
        return "";
      }
      RevObject taggedObject = walk.parseAny(tagRef.getObjectId());
      walk.parseBody(taggedObject);
      if (taggedObject instanceof RevTag) {
        return stripSignature(((RevTag) taggedObject).getFullMessage()).trim();
      }
      if (taggedObject instanceof RevCommit) {
        // a lightweight tag has no message, so use the one of the commit like native git does
        return ((RevCommit) taggedObject).getFullMessage().trim();
      }
      return "";
    } catch (IOException e) {
      throw new GitCommitIdExecutionException("Unable to read the message of the tag " + tagName, e);
    }
  }

  @Override
  public String getTagMessageShort(String tagName) throws GitCommitIdExecutionException {
    // RevTag#getShortMessage might contain the signature (see below), so don't use it
    String firstParagraph = getTagMessageFull(tagName).split("\\n\\s*\\n", 2)[0];
    return firstParagraph.replaceAll("\\r?\\n", " ");
  }

  /**
   * jgit only removes PGP signatures from the message of a tag, but git can also sign with SSH
   * keys or X.509 certificates. Like native git, cut the message at the last signature header.
   */
  private static String stripSignature(String tagMessage) {
    int signatureStart = -1;
    Matcher matcher = SIGNATURE_HEADER.matcher(tagMessage);
    while (matcher.find()) {
      signatureStart = matcher.start();
    }
    return signatureStart < 0 ? tagMessage : tagMessage.substring(0, signatureStart);
  }

  @Override
  public String getTotalCommitCount() throws GitCommitIdExecutionException {
    try {
      if (pathFilter != null && !pathFilter.isEmpty()) {
        long count = 0;
        for (RevCommit ignored : Git.wrap(git).log().add(evalCommit).addPath(pathFilter).call()) {
          count++;
        }
        return String.valueOf(count);
      }
      return String.valueOf(RevWalkUtils.count(revWalk, evalCommit, null));
    } catch (Throwable t) {
      // could not find any tags to describe
    }
    return "";
  }

  @Override
  public void finalCleanUp() {
    if (revWalk != null) {
      revWalk.dispose();
    }
    // http://www.programcreek.com/java-api-examples/index.php?api=org.eclipse.jgit.storage.file.WindowCacheConfig
    // Example 3
    if (git != null) {
      git.close();
      // git.close() is not enough with jGit on Windows
      // remove the references from packFile by initializing cache used in the repository
      // fixing lock issues on Windows when repository has pack files
      WindowCacheConfig config = new WindowCacheConfig();
      config.install();
    }
  }

  private String getAbbrevCommitId(ObjectReader objectReader, RevCommit headCommit, int abbrevLength) throws GitCommitIdExecutionException {
    try {
      AbbreviatedObjectId abbreviatedObjectId = objectReader.abbreviate(headCommit, abbrevLength);
      return abbreviatedObjectId.name();
    } catch (IOException e) {
      throw new GitCommitIdExecutionException("Unable to abbreviate commit id! " +
                                         "You may want to investigate the <abbrevLength/> element in your configuration.", e);
    }
  }

  @NonNull
  private Repository getGitRepository() throws GitCommitIdExecutionException {
    Repository repository;

    FileRepositoryBuilder repositoryBuilder = new FileRepositoryBuilder();
    try {
      repository = repositoryBuilder
        .setGitDir(dotGitDirectory)
        .readEnvironment() // scan environment GIT_* variables
        .findGitDir() // scan up the file system tree
        .build();
    } catch (IOException e) {
      throw new GitCommitIdExecutionException("Could not initialize repository...", e);
    }

    if (repository == null) {
      throw new GitCommitIdExecutionException("Could not create git repository. Are you sure '" + dotGitDirectory + "' is the valid Git root for your project?");
    }

    return repository;
  }

  @Override
  public AheadBehind getAheadBehind() throws GitCommitIdExecutionException {
    try {
      if (!offline) {
        fetch();
      }
      Optional<BranchTrackingStatus> branchTrackingStatus = Optional.ofNullable(BranchTrackingStatus.of(git, getBranchName()));
      return branchTrackingStatus.map(bts -> AheadBehind.of(bts.getAheadCount(), bts.getBehindCount()))
                                 .orElse(AheadBehind.NO_REMOTE);
    } catch (Exception e) {
      throw new GitCommitIdExecutionException("Failed to read ahead behind count: " + e.getMessage(), e);
    }
  }

  @Override
  public boolean isCommitPushed() throws GitCommitIdExecutionException {
    if (!offline) {
      fetch();
    }
    try (RevWalk walk = new RevWalk(git)) {
      RevCommit commit = walk.parseCommit(evalCommit);
      for (Ref ref : git.getRefDatabase().getRefsByPrefix(Constants.R_REMOTES)) {
        RevObject remoteObject = walk.peel(walk.parseAny(ref.getObjectId()));
        if (remoteObject instanceof RevCommit && walk.isMergedInto(commit, (RevCommit) remoteObject)) {
          return true;
        }
      }
      return false;
    } catch (IOException e) {
      throw new GitCommitIdExecutionException("Failed to check if the commit has been pushed: " + e.getMessage(), e);
    }
  }

  private void fetch() {
    if (fetched) {
      return;
    }
    // even when it fails there is no point in trying it again for the next property
    fetched = true;
    FetchCommand fetchCommand = Git.wrap(git).fetch();
    try {
      fetchCommand.setThin(true).call();
    } catch (Exception e) {
      log.error("Failed to perform fetch", e);
    }
  }

  // SETTERS FOR TESTS ----------------------------------------------------

  /**
   * Replaces the repository. Only meant to be used by tests.
   *
   * @param git the repository to use
   */
  public void setRepository(Repository git) {
    this.git = git;
  }
}
