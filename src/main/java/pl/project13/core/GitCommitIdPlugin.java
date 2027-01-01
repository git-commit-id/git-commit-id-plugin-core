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

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import pl.project13.core.cibuild.BuildServerDataProvider;
import pl.project13.core.git.GitDescribeConfig;
import pl.project13.core.log.LogInterface;
import pl.project13.core.util.BuildFileChangeListener;
import pl.project13.core.util.GitDirLocator;
import pl.project13.core.util.GitDirectories;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Entry point of this library, which is shared by the {@code git-commit-id} plugins of the
 * different build tools.
 */
public class GitCommitIdPlugin {
  /** Creates a new instance. Not needed to run the plugin, since {@link #runPlugin} is static. */
  public GitCommitIdPlugin() {
  }

  /**
   * Provides the configuration of the plugin and receives its results. Needs to be implemented by
   * every build tool specific plugin.
   */
  public interface Callback {

    /**
     * The system environment variables.
     * Implementations usually do not need to set or overwrite this,
     * this is mainly meant for testing purposes...
     * @return unmodifiable string map view of the current system environment {@link System#getenv}.
     */
    default Map<String, String> getSystemEnv() {
      return System.getenv();
    }

    /**
     * Provides access to the version of the project.
     *
     * @return Supplier that provides the version of the project that is currently evaluated.
     *         Used to determine {@link GitCommitPropertyConstant#BUILD_VERSION}.
     */
    Supplier<String> supplyProjectVersion();

    /**
     * Provides the logger that is used for all messages of this plugin.
     *
     * @return Logging Interface
     */
    @NonNull
    LogInterface getLogInterface();

    /**
     * Defines how dates are formatted.
     *
     * @return The date format to be used for any dates exported by this plugin.
     *         It should be a valid {@link SimpleDateFormat} string.
     */
    @NonNull
    String getDateFormat();

    /**
     * <p>The timezone used in the date format of dates exported by this plugin.
     * It should be a valid Timezone string such as {@code 'America/Los_Angeles'}, {@code 'GMT+10'} or {@code 'PST'}.</p>
     *
     * <p>Try to avoid three-letter time zone IDs because the same abbreviation is often used for multiple time zones.
     * Please review <a href="https://docs.oracle.com/javase/7/docs/api/java/util/TimeZone.html">https://docs.oracle.com/javase/7/docs/api/java/util/TimeZone.html</a> for more information on this issue.</p>
     *
     * @return The timezone used in the date format of dates exported by this plugin.
     */
    @NonNull
    String getDateFormatTimeZone();

    /**
     * The prefix to expose the properties on. For example {@code 'git'} would allow you to access {@code ${git.branch}}.
     *
     * @return The prefix to expose the properties on.
     */
    @NonNull
    String getPrefixDot();

    /**
     * <p>List of properties to exclude from the resulting file.
     * May be useful when you want to hide {@code 'git.remote.origin.url'} (maybe because it contains your repo password?)
     * or the email of the committer.</p>
     *
     * <p>Supports wildcards: you can write {@code 'git.commit.user.*'} to exclude both the {@code 'name'}
     * as well as {@code 'email'} properties from being emitted into the resulting files.</p>
     *
     * <p><b>Note:</b> The strings here are Java regular expressions: {@code '.*'} is a wildcard, not plain {@code '*'}.</p>
     *
     * @return List of properties to exclude
     */
    List<String> getExcludeProperties();

    /**
     * <p>List of properties to include into the resulting file. Only properties specified here will be included.
     * This list will be overruled by the {@code 'excludeProperties'}.</p>
     *
     * <p>Supports wildcards: you can write {@code 'git.commit.user.*'} to include both the {@code 'name'}
     * as well as {@code 'email'} properties into the resulting files.</p>
     *
     * <p><b>Note:</b> The strings here are Java regular expressions: {@code '.*'} is a wildcard, not plain {@code '*'}.</p>
     *
     * @return List of properties to include
     */
    List<String> getIncludeOnlyProperties();

    /**
     * Timestamp for reproducible output archive entries
     * (https://maven.apache.org/guides/mini/guide-reproducible-builds.html).
     * The value from <code>${project.build.outputTimestamp}</code> is either formatted as ISO 8601
     * <code>yyyy-MM-dd'T'HH:mm:ssXXX</code> or as an int representing seconds since the epoch (like
     * <a href="https://reproducible-builds.org/docs/source-date-epoch/">SOURCE_DATE_EPOCH</a>.
     *
     * @throws GitCommitIdExecutionException In case the user provided time stamp is invalid a GitCommitIdExecutionException is thrown
     * @return Timestamp for reproducible output archive entries.
     */
    @Nullable
    Date getReproducibleBuildOutputTimestamp() throws GitCommitIdExecutionException;

    /**
     * Set this to {@code 'true'} to use native Git executable to fetch information about the repository.
     * It is in most cases faster but requires a git executable to be installed in system.
     * By default the plugin will use jGit implementation as a source of information about the repository.
     *
     * @return Controls if this plugin should use the native Git executable.
     */
    boolean useNativeGit();

    /**
     * Allow to specify a timeout (in milliseconds) for fetching information with the native Git executable.
     * Note that {@code useNativeGit} needs to be set to {@code 'true'} to use native Git executable.
     *
     * @return A timeout (in milliseconds) for fetching information with the native Git executable.
     */
    long getNativeGitTimeoutInMs();

    /**
     * <p>Minimum length of {@code 'git.commit.id.abbrev'} property.
     * Value must be from 2 to 40 (inclusive), other values will result in an exception.</p>
     *
     * <p>An abbreviated commit is a shorter version of commit id. However, it is guaranteed to be unique.
     * To keep this contract, the plugin may decide to print an abbreviated version
     * that is longer than the value specified here.</p>
     *
     * <p><b>Example:</b> You have a very big repository, yet you set this value to 2. It's very probable that you'll end up
     * getting a 4 or 7 char long abbrev version of the commit id. If your repository, on the other hand,
     * has just 4 commits, you'll probably get a 2 char long abbreviation.</p>
     *
     * @return Minimum length of {@code 'git.commit.id.abbrev'} property.
     */
    int getAbbrevLength();

    /**
     * Configuration for the {@code 'git-describe'} command.
     * You can modify the dirty marker, abbrev length and other options here.
     *
     * @return Configuration for the {@code 'git-describe'} command.
     */
    GitDescribeConfig getGitDescribe();

    /**
     * <p>The mode of {@code 'git.commit.id'} property generation.</p>
     *
     * {@code 'git.commit.id'} property name is incompatible with json export
     * (see <a href="https://github.com/git-commit-id/git-commit-id-maven-plugin/issues/122">issue #122</a>).
     * This property allows one either to preserve backward compatibility or to enable fully valid json export:
     *
     * <ol>
     * <li>{@code 'flat'} (default) generates the property {@code 'git.commit.id'}, preserving backwards compatibility.</li>
     * <li>{@code 'full'} generates the property {@code 'git.commit.id.full'}, enabling fully valid json object export.</li>
     * </ol>
     *
     * <p><b>Note:</b> Depending on your plugin configuration you obviously can choose the `prefix` of your properties
     * by setting it accordingly in the plugin's configuration. As a result this is therefore only an illustration
     * what the switch means when the 'prefix' is set to it's default value.</p>
     * <p><b>Note:</b> If you set the value to something that's not equal to {@code 'flat'} or {@code 'full'} (ignoring the case)
     * the plugin will output a warning and will fallback to the default {@code 'flat'} mode.</p>
     *
     * @return The mode of {@code 'git.commit.id'} property generation.
     */
    CommitIdGenerationMode getCommitIdGenerationMode();

    /**
     * Use branch name from build environment. Set to {@code 'false'} to use JGit/GIT to get current branch name.
     * Useful when using the JGitflow maven plugin.
     * Note: If not using "Check out to specific local branch' and setting this to false may result in getting
     * detached head state and therefore a commit id as branch name.
     *
     * @return Controls if the branch name from build environment should be used.
     */
    boolean getUseBranchNameFromBuildEnvironment();

    /**
     * Controls whether the git plugin tries to access remote repos to fetch latest information
     * or only use local information.
     *
     * :warning: Before version 5.X.X the default was set to {@code false} causing the plugin to operate
     * in online-mode by default.
     *
     * @return Controls whether the git plugin tries to access remote repos to fetch latest information.
     */
    boolean isOffline();

    /**
     * Allow to tell the plugin what commit should be used as reference to generate the properties from.
     * By default this property is simply set to <p>HEAD</p> which should reference to the latest commit in your repository.
     *
     * In general this property can be set to something generic like <p>HEAD^1</p> or point to a branch or tag-name.
     * To support any kind or use-case this configuration can also be set to an entire commit-hash or it's abbreviated version.
     *
     * A use-case for this feature can be found in https://github.com/git-commit-id/git-commit-id-maven-plugin/issues/338.
     *
     * Please note that for security purposes not all references might be allowed as configuration.
     * If you have a specific use-case that is currently not white listed feel free to file an issue.
     *
     * @return Tell the plugin what commit should be used as reference to generate the properties from.
     */
    String getEvaluateOnCommit();

    /**
     * Defines where the {@code .git} directory is located.
     *
     * @return The root directory of the repository we want to check.
     */
    File getDotGitDirectory();

    /**
     * Set this to {@code 'true'} to generate a {@code 'git.properties'} file.
     * By default plugin only adds properties to maven project properties.
     *
     * @return Control if the plugin should generate a {@code 'git.properties'} file.
     */
    boolean shouldGenerateGitPropertiesFile();

    /**
     * Callback when the plugin wants to publish a set of properties.
     * @param properties The properties the plugin want's to publish to the user.
     */
    void performPublishToAllSystemEnvironments(Properties properties);

    /**
     * Callback when the plugin wants to perform the properties replacement.
     * @param properties The current set of properties.
     */
    void performPropertiesReplacement(Properties properties);

    /**
     * Defines the format of the file that is written when {@link
     * #shouldGenerateGitPropertiesFile()} is enabled.
     *
     * @return The output format of the generated properties file.
     */
    CommitIdPropertiesOutputFormat getPropertiesOutputFormat();

    /**
     * Provides the listener that is informed about changed files.
     *
     * @return The BuildFileChangeListener that will be called when an output file of the plugin has changed
     */
    BuildFileChangeListener getBuildFileChangeListener();

    /**
     * Provides the name of the project, which is only used in log and error messages.
     *
     * @return The project name
     */
    String getProjectName();

    /**
     * Provides the base directory of the project. Relative output files are resolved against it.
     *
     * @return The project base dir
     */
    File getProjectBaseDir();

    /**
     * Defines the file that is written when {@link #shouldGenerateGitPropertiesFile()} is enabled.
     *
     * @return The optional properties file where properties should be dumped into
     */
    File getGenerateGitPropertiesFile();

    /**
     * Defines the encoding of the generated file. Files in the format {@link
     * CommitIdPropertiesOutputFormat#PROPERTIES} are always written as UTF-8.
     *
     * @return The Charset in which format the properties should be dumped (e.g. 'UTF-8')
     */
    Charset getPropertiesSourceCharset();

    /**
     * Controls whether special characters are written as unicode escape sequences. Only has an
     * effect for the format {@link CommitIdPropertiesOutputFormat#PROPERTIES}.
     *
     * @return {@code true} if non-ASCII characters should be escaped
     */
    boolean shouldPropertiesEscapeUnicode();

    /**
     * Controls whether the execution fails when no {@code .git} directory can be found.
     *
     * @return {@code true} to fail, {@code false} to continue without the git properties
     */
    boolean shouldFailOnNoGitDirectory();

    /**
     * When set to {@code true}, the plugin will only consider commits affecting
     * paths within the current project's base directory.
     *
     * <p>This is useful for multi-module projects stored in a single git repository where you want
     * properties like {@code git.commit.id.*} and {@code git.total.commit.count} to be based on the
     * latest commit that touched this module, not the whole repository.
     *
     * @return {@code true} if only commits that affect the project's base directory should be considered
     */
    boolean isPerModuleVersions();
  }

  /**
   * Characters that are allowed in {@link Callback#getEvaluateOnCommit()}. The value becomes part
   * of a command line when the native git executable is used, hence anything suspicious is
   * rejected.
   */
  protected static final Pattern allowedCharactersForEvaluateOnCommit = Pattern.compile("[a-zA-Z0-9\\_\\-\\^\\/\\.]+");

  /**
   * Runs the plugin: collects the git and build properties, filters and publishes them, and
   * generates the properties file if {@link Callback#shouldGenerateGitPropertiesFile()} is enabled.
   *
   * @param cb the configuration of the plugin
   * @param contextProperties the properties to add the results to, or {@code null} to start with an
   *     empty set. Properties that already exist are kept and not determined again.
   * @throws GitCommitIdExecutionException the properties could not be determined or written
   */
  public static void runPlugin(@NonNull Callback cb, @Nullable Properties contextProperties) throws GitCommitIdExecutionException {
    PropertiesFilterer propertiesFilterer = new PropertiesFilterer(cb.getLogInterface());

    // The properties we store our data in and then expose them.
    Properties properties = contextProperties == null
            ? new Properties()
            : contextProperties;

    loadGitData(cb, properties);
    loadBuildData(cb, properties);
    // first round of publication and filtering
    // (we need to make variables available for the ParameterExpressionEvaluator)
    propertiesFilterer.filter(properties, cb.getIncludeOnlyProperties(), cb.getPrefixDot());
    propertiesFilterer.filterNot(properties, cb.getExcludeProperties(), cb.getPrefixDot());
    cb.performPublishToAllSystemEnvironments(properties);

    cb.performPropertiesReplacement(properties);
    if (cb.shouldGenerateGitPropertiesFile()) {
      new PropertiesFileGenerator(
              cb.getLogInterface(),
              cb.getBuildFileChangeListener(),
              cb.getPropertiesOutputFormat(),
              cb.getPrefixDot(),
              cb.getProjectName()
      ).maybeGeneratePropertiesFile(
              properties,
              cb.getProjectBaseDir(),
              cb.getGenerateGitPropertiesFile(),
              cb.getPropertiesSourceCharset(),
              cb.shouldPropertiesEscapeUnicode()
      );
    }

    // publish properties again since we might have new properties gained by the replacement
    cb.performPublishToAllSystemEnvironments(properties);
  }

  /**
   * Adds all properties that describe the build, e.g. the build time, host and version.
   *
   * @param cb the configuration of the plugin
   * @param properties the properties to add the results to
   * @throws GitCommitIdExecutionException the configured output timestamp is invalid
   */
  protected static void loadBuildData(@NonNull Callback cb, @NonNull Properties properties) throws GitCommitIdExecutionException {
    Map<String, Supplier<String>> additionalProperties = Collections.singletonMap(
            GitCommitPropertyConstant.BUILD_VERSION, cb.supplyProjectVersion());
    BuildServerDataProvider buildServerDataProvider = BuildServerDataProvider.getBuildServerProvider(
            cb.getSystemEnv(), cb.getLogInterface());
    buildServerDataProvider
            .setDateFormat(cb.getDateFormat())
            .setDateFormatTimeZone(cb.getDateFormatTimeZone())
            .setAdditionalProperties(additionalProperties)
            .setPrefixDot(cb.getPrefixDot())
            .setExcludeProperties(cb.getExcludeProperties())
            .setIncludeOnlyProperties(cb.getIncludeOnlyProperties());
    buildServerDataProvider.loadBuildData(properties, cb.getReproducibleBuildOutputTimestamp());
  }

  /**
   * Adds all properties that describe the state of the git repository. Nothing is added if there is
   * no git directory, unless {@link Callback#shouldFailOnNoGitDirectory()} is enabled.
   *
   * @param cb the configuration of the plugin
   * @param properties the properties to add the results to
   * @throws GitCommitIdExecutionException the configuration is invalid or the repository could not
   *     be read
   */
  protected static void loadGitData(@NonNull Callback cb, @NonNull Properties properties) throws GitCommitIdExecutionException {
    String evaluateOnCommit = cb.getEvaluateOnCommit();
    if ((evaluateOnCommit == null) || !allowedCharactersForEvaluateOnCommit.matcher(evaluateOnCommit).matches()) {
      throw new GitCommitIdExecutionException("suspicious argument for evaluateOnCommit, aborting execution!");
    }

    GitDirLocator gitDirLocator = new GitDirLocator(
        cb.getProjectBaseDir(),
        cb.useNativeGit(),
        cb.shouldFailOnNoGitDirectory()
    );
    File dotGitDirectory = gitDirLocator.lookupGitDirectory(cb.getDotGitDirectory());
    if (dotGitDirectory != null) {
      cb.getLogInterface().info("dotGitDirectory '" + dotGitDirectory.getAbsolutePath() + "'");
    } else {
      cb.getLogInterface().info("dotGitDirectory is null, aborting execution!");
      return;
    }
    try {
      warnIfShallowClone(cb, gitDirLocator.lookupGitDirectories(cb.getDotGitDirectory()));
    } catch (GitCommitIdExecutionException e) {
      // only a warning is at stake here, the git data is still collected as before
      cb.getLogInterface().debug("Could not check for a shallow clone: " + e.getMessage());
    }

    if (cb.useNativeGit()) {
      loadGitDataWithNativeGit(cb, dotGitDirectory, properties);
    } else {
      loadGitDataWithJGit(cb, dotGitDirectory, properties);
    }
  }

  /**
   * Warns when the repository is a shallow clone, which is what many CI systems (e.g. Azure
   * Pipelines, GitHub Actions or GitLab CI) check out by default. Only a part of the history is
   * available in a shallow clone, so neither jgit nor the native git executable can find the tags
   * on older commits or count the commits. The properties that depend on that history then end up
   * empty or wrong, without any error from git.
   *
   * @param cb the callback that holds the configuration of the plugin
   * @param gitDirectories the directories git uses for the project, if they could be found
   */
  static void warnIfShallowClone(@NonNull Callback cb, @Nullable GitDirectories gitDirectories) {
    // git lists the boundary commits of a shallow clone in the "shallow" file, which is shared
    // by all worktrees of the repository and removed again once the full history is fetched
    if (gitDirectories == null || !new File(gitDirectories.getCommonDir(), "shallow").isFile()) {
      return;
    }
    List<String> historyDependentProperties = new ArrayList<>();
    GitDescribeConfig gitDescribe = cb.getGitDescribe();
    if (gitDescribe == null || !gitDescribe.isSkip()) {
      historyDependentProperties.add(GitCommitPropertyConstant.COMMIT_DESCRIBE);
      historyDependentProperties.add(GitCommitPropertyConstant.COMMIT_SHORT_DESCRIBE);
    }
    historyDependentProperties.add(GitCommitPropertyConstant.CLOSEST_TAG_NAME);
    historyDependentProperties.add(GitCommitPropertyConstant.CLOSEST_TAG_MESSAGE_FULL);
    historyDependentProperties.add(GitCommitPropertyConstant.CLOSEST_TAG_MESSAGE_SHORT);
    historyDependentProperties.add(GitCommitPropertyConstant.CLOSEST_TAG_COMMIT_COUNT);
    historyDependentProperties.add(GitCommitPropertyConstant.TOTAL_COMMIT_COUNT);

    List<String> affectedProperties = new ArrayList<>();
    for (String property : historyDependentProperties) {
      String keyWithPrefix = cb.getPrefixDot() + property;
      if (PropertiesFilterer.isIncluded(
          keyWithPrefix, cb.getIncludeOnlyProperties(), cb.getExcludeProperties())) {
        affectedProperties.add(keyWithPrefix);
      }
    }
    if (affectedProperties.isEmpty()) {
      return;
    }
    cb.getLogInterface().warn(
        "The git repository is a shallow clone (only the most recent commits have been fetched,"
            + " as many CI systems do by default). The properties " + affectedProperties
            + " depend on the history and might be empty or wrong. To get correct values fetch"
            + " the full history, e.g. with 'git fetch --unshallow --tags' or by setting the"
            + " fetch depth of the CI checkout to 0.");
  }

  private static void loadGitDataWithNativeGit(
      @NonNull Callback cb,
      @NonNull File dotGitDirectory,
      @NonNull Properties properties) throws GitCommitIdExecutionException {
    GitDataProvider nativeGitProvider = NativeGitProvider
            .on(dotGitDirectory, cb.getNativeGitTimeoutInMs(), cb.getLogInterface());

    configureCommonProvider(nativeGitProvider, cb, dotGitDirectory);

    nativeGitProvider.loadGitData(cb.getEvaluateOnCommit(), cb.getSystemEnv(), properties);
  }

  private static void loadGitDataWithJGit(
      @NonNull Callback cb,
      @NonNull File dotGitDirectory,
      @NonNull Properties properties) throws GitCommitIdExecutionException {
    GitDataProvider jGitProvider = JGitProvider
            .on(dotGitDirectory, cb.getLogInterface());

    configureCommonProvider(jGitProvider, cb, dotGitDirectory);

    jGitProvider.loadGitData(cb.getEvaluateOnCommit(), cb.getSystemEnv(), properties);
  }

  private static void configureCommonProvider(
      @NonNull GitDataProvider provider,
      @NonNull Callback cb,
      @NonNull File dotGitDirectory) {
    provider
            .setPrefixDot(cb.getPrefixDot())
            .setAbbrevLength(cb.getAbbrevLength())
            .setDateFormat(cb.getDateFormat())
            .setDateFormatTimeZone(cb.getDateFormatTimeZone())
            .setGitDescribe(cb.getGitDescribe())
            .setCommitIdGenerationMode(cb.getCommitIdGenerationMode())
            .setUseBranchNameFromBuildEnvironment(cb.getUseBranchNameFromBuildEnvironment())
            .setExcludeProperties(cb.getExcludeProperties())
            .setIncludeOnlyProperties(cb.getIncludeOnlyProperties())
            .setOffline(cb.isOffline())
            .setPathFilter(
                    cb.isPerModuleVersions()
                            ? resolveRelativeModulePath(cb, dotGitDirectory)
                            : null);
  }

  /**
   * Resolves the relative module path from repository root to project base directory.
   * This is used for per-module filtering to limit git operations to the current project.
   * Returns null if the project directory is not within the repository or if resolution fails.
   */
  @Nullable
  private static String resolveRelativeModulePath(@NonNull Callback cb, @NonNull File dotGitDirectory) {
    try {
      // Determine repository work tree
      // If dotGitDirectory is named ".git", the work tree is its parent
      // Otherwise, dotGitDirectory might be the work tree itself (for bare repos or special cases)
      File repoWorkTree;
      if (dotGitDirectory.getName().equals(".git")) {
        repoWorkTree = dotGitDirectory.getParentFile();
      } else {
        repoWorkTree = dotGitDirectory;
      }

      if (repoWorkTree == null || !repoWorkTree.exists()) {
        cb.getLogInterface().warn("Could not determine repository work tree from dotGitDirectory: " + dotGitDirectory);
        return null;
      }

      Path repoRoot = repoWorkTree.toPath().toAbsolutePath().normalize();
      Path moduleDir = cb.getProjectBaseDir().toPath().toAbsolutePath().normalize();

      if (!moduleDir.startsWith(repoRoot)) {
        cb.getLogInterface()
            .warn("Project directory is not within repository work tree. " +
                   "Project: " + moduleDir + ", Repo: " + repoRoot + ". " +
                   "Falling back to normal behavior.");
        return null;
      }

      String relative = repoRoot.relativize(moduleDir).toString();
      if (relative.isEmpty()) {
        relative = ".";
      }
      return relative.replace(File.separatorChar, '/');
    } catch (Exception e) {
      cb.getLogInterface()
          .warn("Failed to resolve relative module path: " + e.getMessage() + 
                ". Falling back to normal behavior.");
      return null;
    }
  }
}
