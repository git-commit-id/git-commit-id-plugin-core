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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Properties;
import java.util.stream.Stream;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pl.project13.core.log.LogInterface;

/**
 * Covers {@code git.commit.pushed}, see
 * https://github.com/git-commit-id/git-commit-id-plugin-core/issues/20.
 */
@ExtendWith(JGitFileStoreExtension.class)
public class CommitPushedTest {
  @TempDir
  public Path folder;

  private final LogInterface log = mock(LogInterface.class);
  private File origin;
  private File workingTree;

  /** Runs a test with the native git executable as well as with jgit, with and without a fetch. */
  static Stream<Arguments> providersAndOfflineModes() {
    return Stream.of(
        Arguments.of(true, true),
        Arguments.of(true, false),
        Arguments.of(false, true),
        Arguments.of(false, false));
  }

  /** Creates a clone of a bare repository, whose branch `main` holds one pushed commit. */
  @BeforeEach
  public void setUp() throws Exception {
    origin = folder.resolve("origin.git").toFile();
    Git.init().setBare(true).setDirectory(origin).setInitialBranch("main").call().close();
    workingTree = folder.resolve("clone").toFile();
    try (Git git = Git.init().setDirectory(workingTree).setInitialBranch("main").call()) {
      StoredConfig config = git.getRepository().getConfig();
      // the native git does not understand the `file:/` notation of File#toURI
      config.setString("remote", "origin", "url", origin.getAbsolutePath());
      config.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*");
      config.setString("branch", "main", "remote", "origin");
      config.setString("branch", "main", "merge", "refs/heads/main");
      // a background maintenance would write while JUnit deletes the temporary directory
      config.setBoolean("maintenance", null, "auto", false);
      config.save();
      commit(git, workingTree, "initial.txt");
      git.push().setRemote("origin").add("main").call();
    }
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldBeTrueForPushedCommit(boolean useNativeGit, boolean offline) throws Exception {
    assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo("true");
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldBeFalseUntilTheCommitIsPushed(boolean useNativeGit, boolean offline)
      throws Exception {
    try (Git git = Git.open(workingTree)) {
      commit(git, workingTree, "local.txt");
      assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo("false");

      // the parent commit still is available in the remote
      String parent = git.getRepository().resolve("HEAD~1").name();
      assertThat(commitPushed(useNativeGit, offline, parent)).isEqualTo("true");

      git.push().setRemote("origin").add("main").call();
      assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo("true");
    }
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldConsiderAnyRemoteBranch(boolean useNativeGit, boolean offline)
      throws Exception {
    // given a branch without an upstream, whose commit is part of `origin/main`
    try (Git git = Git.open(workingTree)) {
      git.checkout().setCreateBranch(true).setName("feature").call();
      assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo("true");

      // and a detached HEAD, which is what CI systems usually check out
      RevCommit head = git.log().setMaxCount(1).call().iterator().next();
      git.checkout().setName(head.name()).call();
      assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo("true");
    }
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldOnlyFetchWhenNotOffline(boolean useNativeGit, boolean offline)
      throws Exception {
    // given a commit that reached the remote without updating the remote-tracking branches
    try (Git git = Git.open(workingTree)) {
      git.checkout().setCreateBranch(true).setName("feature").call();
      commit(git, workingTree, "feature.txt");
      git.push().setRemote(origin.getAbsolutePath()).add("feature").call();
      // jgit updates the tracking branch of a remote with the same url as well
      git.branchDelete().setBranchNames("refs/remotes/origin/feature").setForce(true).call();
    }

    assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo(String.valueOf(!offline));
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldBeFalseWithoutRemote(boolean useNativeGit, boolean offline) throws Exception {
    workingTree = folder.resolve("local").toFile();
    try (Git git = Git.init().setDirectory(workingTree).call()) {
      commit(git, workingTree, "local.txt");
    }

    assertThat(commitPushed(useNativeGit, offline, "HEAD")).isEqualTo("false");
    if (useNativeGit) {
      verify(log, never()).error(anyString(), any());
    }
  }

  private static void commit(Git git, File workingTree, String fileName) throws Exception {
    Files.write(workingTree.toPath().resolve(fileName), fileName.getBytes(StandardCharsets.UTF_8));
    git.add().addFilepattern(fileName).call();
    // jgit fails to parse gpg.format=ssh from the global git config, even when not signing
    git.getRepository().getConfig().setString("gpg", null, "format", "openpgp");
    git.commit()
        .setMessage("add " + fileName)
        .setAuthor("Test", "test@example.com")
        .setCommitter("Test", "test@example.com")
        .setSign(false)
        .call();
  }

  private String commitPushed(boolean useNativeGit, boolean offline, String evaluateOnCommit)
      throws Exception {
    GitCommitIdPlugin.Callback cb = new GitCommitIdTestCallback()
        .setDotGitDirectory(new File(workingTree, ".git"))
        .setUseNativeGit(useNativeGit)
        .setOffline(offline)
        .setEvaluateOnCommit(evaluateOnCommit)
        .setLogInterface(log)
        .setIncludeOnlyProperties(Collections.singletonList("^git.commit.pushed$"))
        .build();
    Properties properties = new Properties();
    GitCommitIdPlugin.runPlugin(cb, properties);
    return properties.getProperty("git.commit.pushed");
  }
}
