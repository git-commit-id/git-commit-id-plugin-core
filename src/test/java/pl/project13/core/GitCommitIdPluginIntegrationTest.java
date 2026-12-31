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

import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonReader;
import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import org.eclipse.jgit.util.FS;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pl.project13.core.git.GitDescribeConfig;
import pl.project13.core.util.GenericFileManager;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

public class GitCommitIdPluginIntegrationTest {
  public static Stream<Arguments> useNativeGit() {
    return Stream.of(
            Arguments.of(true),
            Arguments.of(false)
    );
  }

  private Path sandbox;

  /**
   * {@link JGitProvider} enables {@code FS.FileStoreAttributes.setBackground(true)}: the first time
   * JGit sees a file store it measures the timestamp resolution by writing {@code .probe-*} files
   * into the repository directory, and if that takes longer than 100ms the measurement continues
   * in a background thread. On a fresh machine (e.g. CI without a cached
   * {@code ~/.config/jgit/config}) those probe files may still be written into the sandbox while
   * {@link #tearDown()} deletes it, which randomly fails with {@code DirectoryNotEmptyException}.
   *
   * <p>Measure the file store of the temp directory once, synchronously, before any test runs, so
   * JGit only uses the cached result afterwards.
   */
  @BeforeAll
  public static void measureFileStoreAttributesOfTempDirectory() throws IOException {
    Path probeDir = Files.createTempDirectory("sandbox.git-commit-id-core-probe");
    try {
      FS.FileStoreAttributes.setBackground(false);
      FS.FileStoreAttributes.get(probeDir);
    } finally {
      FileUtils.deleteDirectory(probeDir.toFile());
    }
  }

  @BeforeEach
  public void setUp() throws Exception {
    sandbox = Files.createTempDirectory("sandbox.git-commit-id-core");
  }

  @AfterEach
  public void tearDown() throws Exception {
    if (sandbox != null) {
      deleteDir(sandbox);
    }
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldIncludeExpectedProperties(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties).containsKeys(
        "git.branch",
        "git.dirty",
        "git.commit.id",
        "git.commit.id.abbrev",
        "git.commit.tree.id.full",
        "git.build.user.name",
        "git.build.user.email",
        "git.commit.user.name",
        "git.commit.user.email",
        "git.commit.message.full",
        "git.commit.message.short",
        "git.commit.time",
        "git.remote.origin.url"
    );
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldExcludeAsConfiguredProperties(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setExcludeProperties(Arrays.asList("git.remote.origin.url", ".*.user.*"))
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then

    // explicitly excluded
    assertThat(properties).doesNotContainKey("git.remote.origin.url");

    // glob excluded
    assertThat(properties).doesNotContainKeys(
        "git.build.user.name",
        "git.build.user.email",
        "git.commit.user.name",
        "git.commit.user.email"
    );

    // these stay
    assertThat(properties).containsKeys(
        "git.branch",
        "git.commit.id",
        "git.commit.id.abbrev",
        "git.commit.tree.id.full",
        "git.commit.message.full",
        "git.commit.message.short",
        "git.commit.time"
    );
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldIncludeOnlyAsConfiguredProperties(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setIncludeOnlyProperties(Arrays.asList("git.remote.origin.url", ".*.user.*", "^git.commit.id$"))
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // explicitly included
    assertThat(properties).containsKey("git.remote.origin.url");

    // glob included
    assertThat(properties).containsKeys(
        "git.build.user.name",
        "git.build.user.email",
        "git.commit.id",
        "git.commit.user.name",
        "git.commit.user.email"
    );

    // these excluded
    assertThat(properties).doesNotContainKeys(
        "git.branch",
        "git.commit.id.abbrev",
        "git.commit.tree.id.full",
        "git.commit.message.full",
        "git.commit.message.short",
        "git.commit.time"
    );
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldExcludeAndIncludeAsConfiguredProperties(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setIncludeOnlyProperties(Arrays.asList("git.remote.origin.url", ".*.user.*"))
                    .setExcludeProperties(Collections.singletonList("git.build.user.email"))
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then

    // explicitly included
    assertThat(properties).containsKey("git.remote.origin.url");

    // explicitly excluded -> overrules include only properties
    assertThat(properties).doesNotContainKey("git.build.user.email");

    // glob included
    assertThat(properties).containsKeys(
        "git.build.user.name",
        "git.commit.user.name",
        "git.commit.user.email"
    );

    // these excluded
    assertThat(properties).doesNotContainKeys(
        "git.branch",
        "git.commit.id",
        "git.commit.id.abbrev",
        "git.commit.tree.id.full",
        "git.commit.message.full",
        "git.commit.message.short",
        "git.commit.time"
    );
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldHaveNoPrefixWhenConfiguredPrefixIsEmptyStringAsConfiguredProperties(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setPrefixDot("")
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    // explicitly excluded
    assertThat(properties).doesNotContainKeys(
        "git.remote.origin.url",
        ".remote.origin.url"
    );
    assertThat(properties).containsKey("remote.origin.url");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldSkipDescribeWhenConfiguredToDoSo(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitDescribeConfig config = new GitDescribeConfig();
    config.setSkip(true);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(config)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties).doesNotContainKey("git.commit.id.describe");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldNotUseBuildEnvironmentBranchInfoWhenParameterSet(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setUseBranchNameFromBuildEnvironment(false)
                    .build();
    Properties properties = new Properties();

    Map<String, String> env = new HashMap<>();

    env.put("JENKINS_URL", "http://myciserver.com");
    env.put("GIT_BRANCH", "mybranch");
    env.put("GIT_LOCAL_BRANCH", "localbranch");

    // reset repo and force detached HEAD
    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("b6a73ed").call();
      git.checkout().setCreateBranch(true).setName("test_branch").setForceRefUpdate(true).call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.branch", "test_branch");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldUseJenkinsBranchInfoWhenAvailable(boolean useNativeGit) throws Exception {
    // given
    Map<String, String> env = new HashMap<>();

    String detachedHeadSha1 = "b6a73ed747dd8dc98642d731ddbf09824efb9d48";
    String ciUrl = "http://myciserver.com";

    // when
    // in a detached head state, getBranch() will return the SHA1...standard behavior
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, detachedHeadSha1);

    // again, SHA1 will be returned if we're in jenkins, but GIT_BRANCH is not set
    env.put("JENKINS_URL", ciUrl);
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, detachedHeadSha1);

    // now set GIT_BRANCH too and see that the branch name from env var is returned
    env.clear();
    env.put("JENKINS_URL", ciUrl);
    env.put("GIT_BRANCH", "mybranch");
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, "mybranch");

    // same, but for hudson
    env.clear();
    env.put("HUDSON_URL", ciUrl);
    env.put("GIT_BRANCH", "mybranch");
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, "mybranch");

    // now set GIT_LOCAL_BRANCH too and see that the branch name from env var is returned
    env.clear();
    env.put("JENKINS_URL", ciUrl);
    env.put("GIT_BRANCH", "mybranch");
    env.put("GIT_LOCAL_BRANCH", "mylocalbranch");
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, "mylocalbranch");

    // same, but for hudson
    env.clear();
    env.put("HUDSON_URL", ciUrl);
    env.put("GIT_BRANCH", "mybranch");
    env.put("GIT_LOCAL_BRANCH", "mylocalbranch");
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, "mylocalbranch");

    // GIT_BRANCH but no HUDSON_URL or JENKINS_URL
    env.clear();
    env.put("GIT_BRANCH", "mybranch");
    env.put("GIT_LOCAL_BRANCH", "mylocalbranch");
    shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(useNativeGit, env, detachedHeadSha1);
  }

  private void shouldUseJenkinsBranchInfoWhenAvailableHelperAndAssertBranch(boolean useNativeGit, Map<String, String> env, String expectedBranchName) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setSystemEnv(env)
                    .setUseBranchNameFromBuildEnvironment(true)
                    .build();
    Properties properties = new Properties();

    // given

    // reset repo and force detached HEAD
    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("b6a73ed").call();
      git.checkout().setName("b6a73ed").setForceRefUpdate(true).call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.branch", expectedBranchName);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldResolvePropertiesOnDefaultSettingsForNonPomProject(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldFailWithExceptionWhenNoGitRepoFound(boolean useNativeGit) throws Exception {
    // given
    File emptyGitDir = sandbox.resolve("empty_git_dir").toFile();
    emptyGitDir.deleteOnExit();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(emptyGitDir)
                    .setUseNativeGit(useNativeGit)
                    .setShouldFailOnNoGitDirectory(true)
                    .build();
    Properties properties = new Properties();

    // when
    org.junit.jupiter.api.Assertions.assertThrows(GitCommitIdExecutionException.class, () -> {
      GitCommitIdPlugin.runPlugin(cb, properties);
    });
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCustomPropertiesFileProperties(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT_WITH_SPECIAL_CHARACTERS);

    File targetFilePath = sandbox.resolve("custom-git.properties").toFile();
    targetFilePath.delete();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setShouldGenerateGitPropertiesFile(true)
                    .setGenerateGitPropertiesFilename(targetFilePath)
                    .build();
    Properties properties = new Properties();

    // when
    try {
      GitCommitIdPlugin.runPlugin(cb, properties);
      // then
      assertThat(targetFilePath).exists();
    } finally {
      targetFilePath.delete();
    }
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCustomPropertiesFileJson(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT_WITH_SPECIAL_CHARACTERS);
    CommitIdPropertiesOutputFormat commitIdPropertiesOutputFormat = CommitIdPropertiesOutputFormat.JSON;

    File targetFilePath = sandbox.resolve("custom-git.json").toFile();
    targetFilePath.delete();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setShouldGenerateGitPropertiesFile(true)
                    .setGenerateGitPropertiesFilename(targetFilePath)
                    .setPropertiesOutputFormat(commitIdPropertiesOutputFormat)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);
    // then
    assertThat(targetFilePath).exists();
    Properties p = GenericFileManager.readPropertiesAsUtf8(commitIdPropertiesOutputFormat, targetFilePath);
    assertThat(p.size()).isGreaterThan(10);
    Assertions.assertEquals(p, properties);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  // https://github.com/git-commit-id/git-commit-id-maven-plugin/pull/123
  public void shouldGenerateJsonWithCorrectObjectStructure(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT_WITH_SPECIAL_CHARACTERS);
    CommitIdPropertiesOutputFormat commitIdPropertiesOutputFormat = CommitIdPropertiesOutputFormat.JSON;

    File targetFilePath = sandbox.resolve("custom-git.json").toFile();
    targetFilePath.delete();

    GitCommitIdPlugin.Callback cb =
        new GitCommitIdTestCallback()
        .setDotGitDirectory(dotGitDirectory)
        .setUseNativeGit(useNativeGit)
        .setShouldGenerateGitPropertiesFile(true)
        .setCommitIdGenerationMode(CommitIdGenerationMode.FULL)
        .setGenerateGitPropertiesFilename(targetFilePath)
        .setPropertiesOutputFormat(commitIdPropertiesOutputFormat)
        .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);
    // then
    assertThat(targetFilePath).exists();

    try (FileInputStream fis = new FileInputStream(targetFilePath)) {
      try (InputStreamReader reader = new InputStreamReader(fis, StandardCharsets.UTF_8)) {
        try (JsonReader jsonReader = Json.createReader(reader)) {
          JsonObject jsonObject = jsonReader.readObject();
          // TODO / FIXME:
          //  Those two elements are now being generated by the github pipelines
          //  They should be convertible into an Json Object
          Set<String> generatedElements = jsonObject.keySet().stream()
                  .filter(s ->
                          !s.endsWith(GitCommitPropertyConstant.BUILD_NUMBER)
                                  &&
                                  !s.endsWith(GitCommitPropertyConstant.BUILD_NUMBER_UNIQUE))
                  .collect(Collectors.toSet());
          validateNoPrefixConflicts(generatedElements);
        }
      }
    }
  }

  private static void validateNoPrefixConflicts(Set<String> keys) {
    TreeNode root = new TreeNode();
    Map<TreeNode, String> pathMap = new HashMap<>();

    for (String key : keys) {
      String[] parts = key.split("\\.");
      TreeNode current = root;
      StringBuilder pathBuilder = new StringBuilder();

      for (int i = 0; i < parts.length; i++) {
        String part = parts[i];
        if (pathBuilder.length() > 0) {
          pathBuilder.append(".");
        }
        pathBuilder.append(part);

        if (!current.children.containsKey(part)) {
          current.children.put(part, new TreeNode());
        }

        current = current.children.get(part);
        String currentPath = pathBuilder.toString();
        pathMap.put(current, currentPath);

        if (current.isLeaf && i < parts.length - 1) {
          throw new IllegalArgumentException(
                  "Key '" + key + "' attempts to nest under existing key '" + currentPath + "', which is already a value."
          );
        }
      }

      if (!current.children.isEmpty()) {
        String conflictingPath = findDeepestChildPath(current, pathMap);
        throw new IllegalArgumentException(
                "Key '" + key + "' is a value but conflicts with existing nested key '" + conflictingPath + "'."
        );
      }

      current.isLeaf = true;
    }
  }

  private static String findDeepestChildPath(TreeNode node, Map<TreeNode, String> pathMap) {
    Queue<TreeNode> queue = new LinkedList<>();
    queue.add(node);

    while (!queue.isEmpty()) {
      TreeNode current = queue.poll();
      if (current.isLeaf) {
        return pathMap.get(current);
      }
      queue.addAll(current.children.values());
    }

    return pathMap.getOrDefault(node, "<unknown>");
  }

  static class TreeNode {
    Map<String, TreeNode> children = new HashMap<>();
    boolean isLeaf = false;
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCustomPropertiesFileXml(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT_WITH_SPECIAL_CHARACTERS);
    CommitIdPropertiesOutputFormat commitIdPropertiesOutputFormat = CommitIdPropertiesOutputFormat.XML;

    File targetFilePath = sandbox.resolve("custom-git.xml").toFile();
    targetFilePath.delete();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setShouldGenerateGitPropertiesFile(true)
                    .setGenerateGitPropertiesFilename(targetFilePath)
                    .setPropertiesOutputFormat(commitIdPropertiesOutputFormat)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);
    // then
    assertThat(targetFilePath).exists();
    Properties p = GenericFileManager.readPropertiesAsUtf8(commitIdPropertiesOutputFormat, targetFilePath);
    assertThat(p.size()).isGreaterThan(10);
    Assertions.assertEquals(p, properties);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCustomPropertiesFileYml(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT_WITH_SPECIAL_CHARACTERS);
    CommitIdPropertiesOutputFormat commitIdPropertiesOutputFormat = CommitIdPropertiesOutputFormat.YML;

    File targetFilePath = sandbox.resolve("custom-git.yml").toFile();
    targetFilePath.delete();

    GitCommitIdPlugin.Callback cb =
        new GitCommitIdTestCallback()
            .setDotGitDirectory(dotGitDirectory)
            .setUseNativeGit(useNativeGit)
            .setShouldGenerateGitPropertiesFile(true)
            .setGenerateGitPropertiesFilename(targetFilePath)
            .setPropertiesOutputFormat(commitIdPropertiesOutputFormat)
            .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);
    // then
    assertThat(targetFilePath).exists();
    Properties p = GenericFileManager.readPropertiesAsUtf8(commitIdPropertiesOutputFormat, targetFilePath);
    assertThat(p.size()).isGreaterThan(10);
    Assertions.assertEquals(p, properties);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateDescribeWithTagOnlyWhenForceLongFormatIsFalse(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(false, 7);
    gitDescribeConfig.setDirty("-dirty"); // checking if dirty works as expected

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "v1.0.0-dirty");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateDescribeWithTagOnlyWhenForceLongFormatIsFalseAndAbbrevLengthIsNonDefault(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(false, 10);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "v1.0.0");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe-short", "v1.0.0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateDescribeWithTagAndZeroAndCommitIdWhenForceLongFormatIsTrue(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "v1.0.0-0-gde4db35");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateDescribeWithTagAndZeroAndCommitIdWhenForceLongFormatIsTrueAndAbbrevLengthIsNonDefault(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 10);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "v1.0.0-0-gde4db35917");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe-short", "v1.0.0-0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCommitIdAbbrevWithDefaultLength(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setAbbrevLength(7)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "de4db35");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCommitIdAbbrevWithNonDefaultLength(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setAbbrevLength(10)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties).containsEntry("git.commit.id.abbrev", "de4db35917");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldFormatDate(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    String dateFormat = "MM/dd/yyyy";

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setDateFormat(dateFormat)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);

    SimpleDateFormat smf = new SimpleDateFormat(dateFormat);
    String expectedDate = smf.format(new Date());
    assertThat(properties).containsEntry("git.build.time", expectedDate);
    assertThat(properties).containsEntry("git.commit.time", "08/19/2012");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldSkipGitDescribe(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);
    gitDescribeConfig.setSkip(true);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties).doesNotContainKey("git.commit.id.describe");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldMarkGitDescribeAsDirty(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG_DIRTY);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);
    String dirtySuffix = "-dirtyTest";
    gitDescribeConfig.setDirty(dirtySuffix);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties).containsEntry("git.commit.id.describe", "v1.0.0-0-gde4db35" + dirtySuffix);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldAlwaysPrintGitDescribe(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);
    gitDescribeConfig.setAlways(true);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "0b0181b");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldWorkWithEmptyGitDescribe(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldWorkWithNullGitDescribe(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldExtractTagsOnGivenCommit(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("d37a598").call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);

    assertThat(properties).containsKey("git.tags");
    assertThat(properties.getProperty("git.tags")).doesNotContain("refs/tags/");

    assertThat(properties.getProperty("git.tags").split(","))
      .containsOnly("lightweight-tag", "newest-tag");
    assertPropertyPresentAndEqual(properties, "git.total.commit.count", "2");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldExtractTagsOnGivenCommitWithOldestCommit(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();


    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("9597545").call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);

    assertThat(properties).containsKey("git.tags");
    assertThat(properties.getProperty("git.tags")).doesNotContain("refs/tags/");

    assertThat(properties.getProperty("git.tags").split(","))
      .containsOnly("annotated-tag", "lightweight-tag", "newest-tag");
    assertPropertyPresentAndEqual(properties, "git.total.commit.count", "1");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldExtractTagsOnHead(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);

    assertThat(properties).containsKey("git.tags");
    assertThat(properties.getProperty("git.tags")).doesNotContain("refs/tags/");

    assertThat(properties.getProperty("git.tags").split(","))
      .containsOnly("v1.0.0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void runGitDescribeWithMatchOption(boolean useNativeGit) throws Exception {
    // given
    String headCommitId = "b0c6d28b3b83bf7b905321bae67d9ca4c75a203f";
    Map<String,String> gitTagMap = new HashMap<>();
    gitTagMap.put("v1.0", "f830b5f85cad3d33ba50d04c3d1454e1ae469057");
    gitTagMap.put("v2.0", "0e3495783c56589213ee5f2ae8900e2dc1b776c4");

    for (Map.Entry<String,String> entry : gitTagMap.entrySet()) {
      String gitDescribeMatchNeedle = entry.getKey();
      String commitIdOfMatchNeedle = entry.getValue();

      GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();
      gitDescribeConfig.setMatch(gitDescribeMatchNeedle);
      gitDescribeConfig.setAlways(false);

      File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_THREE_COMMITS_AND_TWO_TAGS_CURRENTLY_ON_COMMIT_WITHOUT_TAG);

      GitCommitIdPlugin.Callback cb =
              new GitCommitIdTestCallback()
                      .setDotGitDirectory(dotGitDirectory)
                      .setUseNativeGit(useNativeGit)
                      .setGitDescribeConfig(gitDescribeConfig)
                      .setCommitIdGenerationMode(CommitIdGenerationMode.FULL)
                      .build();
      Properties properties = new Properties();

      // when
      GitCommitIdPlugin.runPlugin(cb, properties);

      // then
      assertThat(properties).containsKey("git.commit.id.describe");
      assertThat(properties.getProperty("git.commit.id.describe")).startsWith(gitDescribeMatchNeedle);

      assertThat(properties).containsKey("git.commit.id.full");
      assertThat(properties.getProperty("git.commit.id.full")).isNotEqualTo(commitIdOfMatchNeedle);
      assertThat(properties.getProperty("git.commit.id.full")).isEqualTo(headCommitId);
      assertPropertyPresentAndEqual(properties, "git.total.commit.count", "3");
    }
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWhenOnATag(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(false, 7);
    gitDescribeConfig.setDirty("-dirty"); // checking if dirty works as expected

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "v1.0.0");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateTagInformationWhenOnATag(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(false, 7);
    gitDescribeConfig.setDirty("-dirty"); // checking if dirty works as expected

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.tag", "v1.0.0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWhenOnATagAndDirty(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG_DIRTY);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);
    String dirtySuffix = "-dirtyTest";
    gitDescribeConfig.setDirty(dirtySuffix);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "v1.0.0");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWhenCommitHasTwoTags(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("d37a598").call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    // AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS ==> Where the newest-tag was created latest
    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "newest-tag");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "0");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCommitterAndAuthorInformation(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.COMMITTER_DIFFERENT_FROM_AUTHOR);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX")
                    .setDateFormatTimeZone("UTC")
                    .setUseNativeGit(useNativeGit)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties)
            .containsKeys(
                    "git.commit.time",
                    "git.commit.committer.time",
                    "git.commit.author.time",
                    "git.commit.user.email",
                    "git.commit.user.name");

    assertThat(properties.getProperty("git.commit.committer.time")).isNotEqualTo(properties.getProperty("git.commit.author.time"));

    // Committer
    assertPropertyPresentAndEqual(properties, "git.commit.committer.time", "2014-09-19T15:23:04Z");
    assertThat(properties.getProperty("git.commit.committer.time")).isEqualTo(properties.getProperty("git.commit.time"));

    // Author
    assertPropertyPresentAndEqual(properties, "git.commit.author.time", "2012-07-04T13:54:01Z");
    assertPropertyPresentAndEqual(properties, "git.commit.user.email", "john.doe@domain.com");
    assertPropertyPresentAndEqual(properties, "git.commit.user.name", "John Doe");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldUseDateFormatTimeZone(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG_DIRTY);

    // RFC 822 time zone: Sign TwoDigitHours Minutes
    String dateFormat = "Z"; // we want only the timezone (formated in RFC 822) out of the dateformat (easier for asserts)
    String expectedTimeZoneOffset = "+0200";
    String executionTimeZoneOffset = "-0800";
    TimeZone expectedTimeZone = TimeZone.getTimeZone("GMT" + expectedTimeZoneOffset);
    TimeZone executionTimeZone = TimeZone.getTimeZone("GMT" + executionTimeZoneOffset);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .setDateFormat(dateFormat)
                    .setDateFormatTimeZone(expectedTimeZone.getID())
                    .build();
    Properties properties = new Properties();

    // override the default timezone for execution and testing
    TimeZone currentDefaultTimeZone = TimeZone.getDefault();
    TimeZone.setDefault(executionTimeZone);

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.time", expectedTimeZoneOffset);

    assertPropertyPresentAndEqual(properties, "git.build.time", expectedTimeZoneOffset);

    // set the timezone back
    TimeZone.setDefault(currentDefaultTimeZone);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateCommitIdOldFashioned(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG_DIRTY);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setCommitIdGenerationMode(CommitIdGenerationMode.FLAT)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties).containsKey("git.commit.id");
    assertThat(properties).doesNotContainKey("git.commit.id.full");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void testDetectCleanWorkingDirectory(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.GIT_WITH_NO_CHANGES);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);
    String dirtySuffix = "-dirtyTest";
    gitDescribeConfig.setDirty(dirtySuffix);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setCommitIdGenerationMode(CommitIdGenerationMode.FLAT)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties.getProperty("git.dirty")).isEqualTo("false");
    assertThat(properties).containsEntry("git.commit.id.describe", "85c2888"); // assert no dirtySuffix at the end!
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void testDetectDirtyWorkingDirectory(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_ONE_COMMIT);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 7);
    String dirtySuffix = "-dirtyTest";
    gitDescribeConfig.setDirty(dirtySuffix);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setCommitIdGenerationMode(CommitIdGenerationMode.FLAT)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertThat(properties.getProperty("git.dirty")).isEqualTo("true");
    assertThat(properties).containsEntry("git.commit.id.describe", "0b0181b" + dirtySuffix); // assert dirtySuffix at the end!
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWithExcludeLightweightTagsForClosestTag(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_LIGHTWEIGHT_TAG_BEFORE_ANNOTATED_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty("-customDirtyMark");
    gitDescribeConfig.setTags(false); // exclude lightweight tags

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "b6a73ed");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "annotated-tag-2-gb6a73ed74-customDirtyMark");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "b9c7d2fd2d966bc133dca9309bdf07b106e3c24b");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "annotated-tag");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "2");

    assertPropertyPresentAndEqual(properties, "git.total.commit.count", "3");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWithIncludeLightweightTagsForClosestTag(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_LIGHTWEIGHT_TAG_BEFORE_ANNOTATED_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty("-customDirtyMark");
    gitDescribeConfig.setTags(true); // include lightweight tags

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "b6a73ed");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "lightweight-tag-1-gb6a73ed74-customDirtyMark");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "b9c7d2fd2d966bc133dca9309bdf07b106e3c24b");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "lightweight-tag");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "1");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWithIncludeLightweightTagsForClosestTagAndPreferAnnotatedTags(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty("-customDirtyMark");
    gitDescribeConfig.setTags(true); // include lightweight tags

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "b6a73ed");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "newest-tag-1-gb6a73ed74-customDirtyMark");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "b9c7d2fd2d966bc133dca9309bdf07b106e3c24b");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "newest-tag");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "1");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGenerateClosestTagInformationWithIncludeLightweightTagsForClosestTagAndFilter(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_COMMIT_THAT_HAS_TWO_TAGS);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty("-customDirtyMark");
    gitDescribeConfig.setTags(true); // include lightweight tags
    gitDescribeConfig.setMatch("light*");

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "b6a73ed");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "lightweight-tag-1-gb6a73ed74-customDirtyMark");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "b9c7d2fd2d966bc133dca9309bdf07b106e3c24b");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "lightweight-tag");

    assertPropertyPresentAndEqual(properties, "git.closest.tag.commit.count", "1");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void verifyEvalOnDifferentCommitWithParentOfHead(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_TAG_ON_DIFFERENT_BRANCH);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty(null);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .setEvaluateOnCommit("HEAD^1")
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "e3d159d");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "e3d159dd7");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "553cb2a70e3820b490169f619ab591aa46269695");

    assertPropertyPresentAndEqual(properties, "git.tags", "test_tag");

    assertPropertyPresentAndEqual(properties, "git.dirty", "true");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void verifyEvalOnDifferentCommitWithBranchName(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_TAG_ON_DIFFERENT_BRANCH);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty(null);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .setEvaluateOnCommit("test")
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "9cb810e");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "test_tag-0-g9cb810e57");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "53926330ba010a18efab4af2244beb12d96de8de");

    assertPropertyPresentAndEqual(properties, "git.branch", "test");

    assertPropertyPresentAndEqual(properties, "git.tags", "test_tag");

    assertPropertyPresentAndEqual(properties, "git.dirty", "true");

    assertPropertyPresentAndEqual(properties, "git.total.commit.count", "2");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void verifyEvalOnDifferentCommitWithTagName(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_TAG_ON_DIFFERENT_BRANCH);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty(null);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .setEvaluateOnCommit("test_tag")
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "9cb810e");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "test_tag-0-g9cb810e57");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "53926330ba010a18efab4af2244beb12d96de8de");

    assertPropertyPresentAndEqual(properties, "git.branch", "9cb810e57e2994f38c7ec6a698a31de66fdd9e24");

    assertPropertyPresentAndEqual(properties, "git.tags", "test_tag");

    assertPropertyPresentAndEqual(properties, "git.dirty", "true");

    assertPropertyPresentAndEqual(properties, "git.total.commit.count", "2");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void verifyEvalOnDifferentCommitWithCommitHash(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_TAG_ON_DIFFERENT_BRANCH);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(true, 9);
    gitDescribeConfig.setDirty(null);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setGitDescribeConfig(gitDescribeConfig)
                    .setEvaluateOnCommit("9cb810e")
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "9cb810e");

    assertPropertyPresentAndEqual(properties, "git.commit.id.describe", "test_tag-0-g9cb810e57");

    assertPropertyPresentAndEqual(properties, "git.commit.tree.id.full", "53926330ba010a18efab4af2244beb12d96de8de");

    assertPropertyPresentAndEqual(properties, "git.branch", "test");

    assertPropertyPresentAndEqual(properties, "git.tags", "test_tag");

    assertPropertyPresentAndEqual(properties, "git.dirty", "true");

    assertPropertyPresentAndEqual(properties, "git.total.commit.count", "2");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void verifyEvalOnCommitWithTwoBranches(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_TAG_ON_DIFFERENT_BRANCH);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setEvaluateOnCommit("2343428")
                    .build();
    Properties properties = new Properties();

    // create a new branch on the current HEAD commit:
    //    2343428 - Moved master - Fri, 29 Nov 2013 10:38:34 +0100 (HEAD, branch: master)
    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("2343428").call();
      git.checkout().setCreateBranch(true).setName("another_branch").setForceRefUpdate(true).call();
      git.checkout().setCreateBranch(true).setName("z_branch").setForceRefUpdate(true).call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "2343428");
    assertPropertyPresentAndEqual(properties, "git.branch", "another_branch,master,z_branch");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void verifyDetachedHeadIsNotReportedAsBranch(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_TAG_ON_DIFFERENT_BRANCH);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    // .setEvaluateOnCommit("HEAD") // do not change this
                    .build();
    Properties properties = new Properties();

    // detach head
    try (final Git git = git(dotGitDirectory)) {
      git.reset().setMode(ResetCommand.ResetType.HARD).setRef("2343428").call();
    }

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "2343428");
    assertPropertyPresentAndEqual(properties, "git.branch", "master");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldGeneratePropertiesWithMultiplePrefixesAndReactorProject(boolean useNativeGit) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.ON_A_TAG);

    GitDescribeConfig gitDescribeConfig = createGitDescribeConfig(false, 7);
    gitDescribeConfig.setDirty("-dirty"); // checking if dirty works as expected

    Properties properties = new Properties();

    List<String> prefixes = Arrays.asList("prefix-one", "prefix-two");
    // when
    // simulate plugin execution with multiple prefixes
    // see https://github.com/git-commit-id/git-commit-id-maven-plugin/issues/137#issuecomment-418144756
    for (String prefix: prefixes) {
      GitCommitIdPlugin.Callback cb =
              new GitCommitIdTestCallback()
                      .setDotGitDirectory(dotGitDirectory)
                      .setUseNativeGit(useNativeGit)
                      .setGitDescribeConfig(gitDescribeConfig)
                      .setPrefixDot(prefix + ".")
                      .build();

      GitCommitIdPlugin.runPlugin(cb, properties);
    }

    // then
    // since we inject into all reactors both projects should have both properties
    for (String prefix: prefixes) {
      assertPropertyPresentAndEqual(properties, prefix + ".commit.id.abbrev", "de4db35");

      assertPropertyPresentAndEqual(properties, prefix + ".closest.tag.name", "v1.0.0");

      assertPropertyPresentAndEqual(properties, prefix + ".closest.tag.commit.count", "0");
    }
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldWorkWithRelativeSubmodules(boolean useNativeGit) throws Exception {
    // given
    File parentProjectDotGit =
        createTmpDotGitDirectory(AvailableGitTestRepo.WITH_REMOTE_SUBMODULES);
    File submoduleDotGitDirectory = parentProjectDotGit.getParentFile().toPath().resolve(
        "remote-module").resolve(".git").toFile();
    submoduleDotGitDirectory.getParentFile().mkdir();
    Files.write(
        submoduleDotGitDirectory.toPath(),
        "gitdir: ../.git/modules/remote-module".getBytes()
    );


    GitCommitIdPlugin.Callback cb =
        new GitCommitIdTestCallback()
        .setDotGitDirectory(submoduleDotGitDirectory)
        .setUseNativeGit(useNativeGit)
        .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertPropertyPresentAndEqual(properties, "git.commit.id.abbrev", "945bfe6");
  }

  static Stream<Arguments> linkedWorktreeLayouts() {
    return Stream.of(
        // the main checkout `.git` lives in a regular repository: `<sandbox>/.git/worktrees/linked-worktree`
        Arguments.of(AvailableGitTestRepo.WITH_LINKED_WORKTREE, ".git", false),
        Arguments.of(AvailableGitTestRepo.WITH_LINKED_WORKTREE, ".git", true),
        // a bare repository: `<sandbox>/repository.git/worktrees/linked-worktree`
        Arguments.of(AvailableGitTestRepo.BARE_WITH_LINKED_WORKTREE, "repository.git", false),
        Arguments.of(AvailableGitTestRepo.BARE_WITH_LINKED_WORKTREE, "repository.git", true)
    );
  }

  /**
   * Reproducer for https://github.com/git-commit-id/git-commit-id-plugin-core/issues/301.
   *
   * <p>The repository has a linked worktree (created by {@code git worktree add}) that is checked
   * out on {@code worktree-branch} while the main repository is on {@code master}.
   * Building inside the linked worktree must report the worktree's branch and commit:
   * <ul>
   *   <li>for a regular repository native git used to run in the main checkout and therefore
   *   reported {@code master}</li>
   *   <li>for a bare repository native git used to run inside {@code repository.git/worktrees}
   *   and failed with {@code fatal: this operation must be run in a work tree}</li>
   * </ul>
   * The {@code .git} file of the worktree is created by the test, either with an absolute
   * {@code gitdir:} (the default of {@code git worktree add}) or with a relative one
   * (as written with {@code worktree.useRelativePaths}, git 2.48+).
   */
  @ParameterizedTest
  @MethodSource("linkedWorktreeLayouts")
  public void shouldReportBranchAndCommitOfLinkedWorktreeWithNativeGit(
      AvailableGitTestRepo repo, String gitDirName, boolean relativeGitDir) throws Exception {
    // given
    Path commonGitDir = sandbox.resolve(gitDirName);
    FileUtils.copyDirectory(repo.getDir().getAbsoluteFile(), commonGitDir.toFile());
    Path worktree = Files.createDirectories(sandbox.resolve("linked-worktree"));
    Path worktreeAdminDir = commonGitDir.resolve("worktrees").resolve("linked-worktree");
    String gitDirValue = relativeGitDir
        ? worktree.relativize(worktreeAdminDir).toString()
        : worktreeAdminDir.toAbsolutePath().toString();
    Files.write(
        worktree.resolve(".git"),
        ("gitdir: " + gitDirValue + "\n").getBytes(StandardCharsets.UTF_8));

    GitCommitIdPlugin.Callback cb =
        new GitCommitIdTestCallback()
            .setDotGitDirectory(worktree.resolve(".git").toFile())
            .setProjectBaseDir(worktree.toFile())
            .setUseNativeGit(true)
            .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    // the main repository would be: master @ 7f6e7ca5944197a8432930a96851cd8f0420ec31
    assertPropertyPresentAndEqual(properties, "git.branch", "worktree-branch");
    assertPropertyPresentAndEqual(properties, "git.commit.id", "84cf8fee0d3776a8740cbc75db759e7e7369e588");
    assertPropertyPresentAndEqual(properties, "git.commit.message.short", "a change on worktree-branch");
    assertPropertyPresentAndEqual(properties, "git.closest.tag.name", "worktree-tag");
  }


  @Test
  public void verifyAllowedCharactersForEvaluateOnCommit() {
    Pattern p = GitCommitIdPlugin.allowedCharactersForEvaluateOnCommit;
    Assertions.assertTrue(p.matcher("5957e419d").matches());
    Assertions.assertTrue(p.matcher("my_tag").matches());
    Assertions.assertTrue(p.matcher("my-tag").matches());
    Assertions.assertTrue(p.matcher("my.tag").matches());
    Assertions.assertTrue(p.matcher("HEAD^1").matches());
    Assertions.assertTrue(p.matcher("feature/branch").matches());

    Assertions.assertFalse(p.matcher("; CODE INJECTION").matches());
    Assertions.assertFalse(p.matcher("|exit").matches());
    Assertions.assertFalse(p.matcher("&&cat /etc/passwd").matches());
  }

  static Stream<Arguments> useNativeGitWithSubmoduleName() {
    return useNativeGit().flatMap(arg ->
      Stream.of(
        "submodule-one",
        "submodule-two"
      ).map(str ->
        Arguments.of(arg.get()[0], str)
      )
    );
  }

  @ParameterizedTest
  @MethodSource("useNativeGitWithSubmoduleName")
  public void shouldGiveCommitIdForEachFolderWhenPerModuleVersionsEnabled(boolean useNativeGit, String submoduleName) throws Exception {
    // given
    File dotGitDirectory = createTmpDotGitDirectory(AvailableGitTestRepo.WITH_SUBMODULES_AND_MULTIPLE_COMMITS);

    GitCommitIdPlugin.Callback cb =
            new GitCommitIdTestCallback()
                    .setDotGitDirectory(dotGitDirectory)
                    .setUseNativeGit(useNativeGit)
                    .setPerModuleVersions(true)
                    .setDateFormatTimeZone("CET")
                    .setProjectBaseDir(dotGitDirectory.getParentFile().toPath().resolve(submoduleName).toFile())
                    .build();
    Properties properties = new Properties();

    // when
    GitCommitIdPlugin.runPlugin(cb, properties);

    // then
    assertGitPropertiesPresentInProject(properties);

    // setup expectations
    Map<String, Object> expectedValues = new HashMap<>();
    expectedValues.put("git.commit.id", null);
    expectedValues.put("git.closest.tag.name", "tag-" + submoduleName);
    expectedValues.put("git.closest.tag.commit.count", null);
    expectedValues.put("git.dirty", null);
    expectedValues.put("git.commit.message.full", "a change in " + submoduleName);
    expectedValues.put("git.commit.user.name", submoduleName + " Author");
    expectedValues.put("git.commit.user.email", submoduleName + "@example.com");
    expectedValues.put("git.commit.time", null);
    expectedValues.put("git.commit.author.time", null);
    expectedValues.put("git.commit.committer.time", null);

    if (submoduleName.equals("submodule-one")) {
      expectedValues.put("git.commit.id", "91e49245092c089624d3e770d902cfc8bc53a852");
      expectedValues.put("git.closest.tag.commit.count", 0);
      expectedValues.put("git.dirty", true); // Really?
      // date -d @$(git log -1 --pretty=format:%ct 91e4924) "+%Y-%m-%dT%H:%M:%S%z"
      expectedValues.put("git.commit.time", "2026-03-28T11:47:51+0100");
      // date -d @$(git log -1 --pretty=format:%at 91e4924) "+%Y-%m-%dT%H:%M:%S%z"
      expectedValues.put("git.commit.author.time", "2026-03-27T17:39:23+0100");
      // date -d @$(git log -1 --pretty=format:%ct 91e4924) "+%Y-%m-%dT%H:%M:%S%z"
      expectedValues.put("git.commit.committer.time", "2026-03-28T11:47:51+0100");
    } else if (submoduleName.equals("submodule-two")) {
      expectedValues.put("git.commit.id", "70a13b95591dac76ce92dd9087d557fca539f98a");
      expectedValues.put("git.closest.tag.commit.count", 0);
      expectedValues.put("git.dirty", true);
      // date -d @$(git log -1 --pretty=format:%ct 70a13b9) "+%Y-%m-%dT%H:%M:%S%z"
      expectedValues.put("git.commit.time", "2026-03-28T11:48:17+0100");
      // date -d @$(git log -1 --pretty=format:%at 70a13b9) "+%Y-%m-%dT%H:%M:%S%z"
      expectedValues.put("git.commit.author.time", "2026-03-27T17:39:59+0100");
      // date -d @$(git log -1 --pretty=format:%ct 70a13b9) "+%Y-%m-%dT%H:%M:%S%z"
      expectedValues.put("git.commit.committer.time", "2026-03-28T11:48:17+0100");
    }

    // Assertions
    for (Map.Entry<String, Object> entry : expectedValues.entrySet()) {
      String key = entry.getKey();
      Object expectedValue = entry.getValue();

      assertThat(expectedValue).isNotNull();
      assertThat(properties.getProperty(key))
              .as("useNativeGit=%s,submoduleName=%s,key=%s", useNativeGit, submoduleName, key)
              .isEqualTo(String.valueOf(expectedValue));
    }
  }

  private GitDescribeConfig createGitDescribeConfig(boolean forceLongFormat, int abbrev) {
    GitDescribeConfig gitDescribeConfig = new GitDescribeConfig();
    gitDescribeConfig.setTags(true);
    gitDescribeConfig.setForceLongFormat(forceLongFormat);
    gitDescribeConfig.setAbbrev(abbrev);
    gitDescribeConfig.setDirty("");
    return gitDescribeConfig;
  }

  private void assertPropertyPresentAndEqual(Properties properties, String key, String expected) {
    assertThat(properties).containsKey(key);
    assertThat(properties.getProperty(key)).isEqualTo(expected);
  }

  private void assertGitPropertiesPresentInProject(Properties properties) {
    assertThat(properties).containsKeys(
        "git.build.time",
        "git.build.host",
        "git.branch",
        "git.commit.id",
        "git.commit.id.abbrev",
        "git.commit.id.describe",
        "git.build.user.name",
        "git.build.user.email",
        "git.commit.user.name",
        "git.commit.user.email",
        "git.commit.message.full",
        "git.commit.message.short",
        "git.commit.time",
        "git.remote.origin.url",
        "git.closest.tag.name",
        "git.closest.tag.message.full",
        "git.closest.tag.message.short",
        "git.closest.tag.commit.count"
    );
  }

  private File createTmpDotGitDirectory(@NonNull AvailableGitTestRepo availableGitTestRepo) throws IOException {
    Path dotGitDirectory = sandbox.resolve(".git");
    deleteDir(dotGitDirectory);

    FileUtils.copyDirectory(availableGitTestRepo.getDir().getAbsoluteFile(), dotGitDirectory.toFile());

    return dotGitDirectory.toFile();
  }

  private void deleteDir(@NonNull Path toBeDeleted) throws IOException {
    if (toBeDeleted.toFile().exists()) {
      FileUtils.forceDelete(toBeDeleted.toFile());
    }
  }

  private Git git(@NonNull File dotGitDirectory) throws IOException {
    return Git.open(dotGitDirectory);
  }
}
