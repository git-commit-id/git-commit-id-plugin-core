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
import static org.mockito.Mockito.mock;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;
import java.util.stream.Stream;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.transport.RefSpec;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pl.project13.core.log.LogInterface;

/**
 * Covers the properties `git.local.branch.ahead` and `git.local.branch.behind`, which compare a
 * local branch with its upstream branch.
 */
@ExtendWith(JGitFileStoreExtension.class)
public class AheadBehindTest {
  private static final String BRANCH = "feature";

  @TempDir
  public Path folder;

  /** Runs a test with the native git executable as well as with jgit, with and without a fetch. */
  static Stream<Arguments> providersAndOfflineModes() {
    return Stream.of(
        Arguments.of(true, true),
        Arguments.of(true, false),
        Arguments.of(false, true),
        Arguments.of(false, false));
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldCountTheCommitsAheadAndBehindTheUpstream(boolean useNativeGit, boolean offline)
      throws Exception {
    // given a local branch that is one commit ahead of and one commit behind its upstream branch
    File origin = createOriginWithBranch();
    File workingTree = cloneBranch(origin);
    try (Git git = Git.open(workingTree)) {
      commit(git, workingTree, "local.txt");
    }
    File otherWorkingTree = folder.resolve("other").toFile();
    try (Git other = Git.cloneRepository()
        .setURI(origin.toURI().toString())
        .setDirectory(otherWorkingTree)
        .setBranch(BRANCH)
        .call()) {
      commit(other, otherWorkingTree, "remote.txt");
      other.push().setRemote("origin").call();
    }
    try (Git git = Git.open(workingTree)) {
      git.fetch().setRemote("origin").call();
    }

    // when
    Properties properties = runPlugin(workingTree, useNativeGit, offline);

    // then
    assertThat(properties.getProperty("git.local.branch.ahead")).isEqualTo("1");
    assertThat(properties.getProperty("git.local.branch.behind")).isEqualTo("1");
  }

  @ParameterizedTest
  @MethodSource("providersAndOfflineModes")
  public void shouldReportNoRemoteWhenTheUpstreamBranchWasDeleted(
      boolean useNativeGit, boolean offline) throws Exception {
    // given a local branch whose upstream branch was deleted with `git push origin --delete`
    File origin = createOriginWithBranch();
    File workingTree = cloneBranch(origin);
    try (Git git = Git.open(workingTree)) {
      git.push().setRemote("origin").setRefSpecs(new RefSpec(":refs/heads/" + BRANCH)).call();
      RefUpdate update = git.getRepository().updateRef("refs/remotes/origin/" + BRANCH);
      update.setForceUpdate(true);
      update.delete();
      assertThat(git.getRepository().exactRef("refs/remotes/origin/" + BRANCH)).isNull();
      // the branch still is configured to track the deleted upstream branch
      assertThat(git.getRepository().getConfig().getString("branch", BRANCH, "merge"))
          .isEqualTo("refs/heads/" + BRANCH);
    }

    // when
    Properties properties = runPlugin(workingTree, useNativeGit, offline);

    // then it behaves like a branch that has no upstream
    assertThat(properties.getProperty("git.local.branch.ahead"))
        .isEqualTo(AheadBehind.NO_REMOTE.ahead());
    assertThat(properties.getProperty("git.local.branch.behind"))
        .isEqualTo(AheadBehind.NO_REMOTE.behind());
  }

  /**
   * Creates a bare repository with the branches `main` and `feature`, which both hold one commit.
   *
   * @return the bare repository
   */
  private File createOriginWithBranch() throws Exception {
    File origin = folder.resolve("origin.git").toFile();
    Git.init().setBare(true).setDirectory(origin).setInitialBranch("main").call().close();
    File seedDir = folder.resolve("seed").toFile();
    try (Git seed = Git.init().setDirectory(seedDir).setInitialBranch("main").call()) {
      commit(seed, seedDir, "initial.txt");
      seed.branchCreate().setName(BRANCH).call();
      StoredConfig config = seed.getRepository().getConfig();
      config.setString("remote", "origin", "url", origin.toURI().toString());
      config.save();
      seed.push()
          .setRemote("origin")
          .setRefSpecs(new RefSpec("refs/heads/main"), new RefSpec("refs/heads/" + BRANCH))
          .call();
    }
    return origin;
  }

  /** Clones the branch `feature`, which then tracks `origin/feature`. */
  private File cloneBranch(File origin) throws Exception {
    File workingTree = folder.resolve("clone").toFile();
    try (Git git = Git.cloneRepository()
        .setURI(origin.toURI().toString())
        .setDirectory(workingTree)
        .setBranch(BRANCH)
        .call()) {
      // `git fetch` may start a maintenance in the background, which still writes to the
      // repository while JUnit deletes the temporary directory
      StoredConfig config = git.getRepository().getConfig();
      config.setBoolean("maintenance", null, "auto", false);
      config.save();
    }
    return workingTree;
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

  private Properties runPlugin(File workingTree, boolean useNativeGit, boolean offline)
      throws Exception {
    GitCommitIdPlugin.Callback cb = new GitCommitIdTestCallback()
        .setDotGitDirectory(new File(workingTree, ".git"))
        .setUseNativeGit(useNativeGit)
        .setOffline(offline)
        .setLogInterface(mock(LogInterface.class))
        .setIncludeOnlyProperties(Arrays.asList("^git.local.branch.*$"))
        .build();
    Properties properties = new Properties();
    GitCommitIdPlugin.runPlugin(cb, properties);
    return properties;
  }
}
