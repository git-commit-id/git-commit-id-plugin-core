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
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;
import java.util.stream.Stream;
import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.api.CloneCommand;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import pl.project13.core.log.LogInterface;

/**
 * Many CI systems (e.g. Azure Pipelines, GitHub Actions or GitLab CI) check out a shallow clone
 * that only holds the most recent commits. Neither jgit nor the native git executable can find the
 * closest tag or count the commits in there, see
 * https://github.com/git-commit-id/git-commit-id-plugin-core/issues/239.
 */
@ExtendWith(JGitFileStoreExtension.class)
public class ShallowCloneTest {
  @TempDir
  public Path folder;

  /** Runs a test with the native git executable as well as with jgit. */
  static Stream<Boolean> useNativeGit() {
    return Stream.of(true, false);
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldWarnAboutTheHistoryDependentPropertiesOfAShallowClone(boolean useNativeGit)
      throws Exception {
    // given a shallow clone of a repository whose HEAD is one commit ahead of the tag `v2.0`
    File workingTree = cloneTestRepository(1);
    LogInterface log = mock(LogInterface.class);

    // when
    Properties properties = runPlugin(workingTree, useNativeGit, log);

    // then the closest tag can not be found, since the tagged commits have not been fetched
    assertThat(properties.getProperty("git.closest.tag.name")).isEmpty();
    // and the user is told why, and what to do about it
    verify(log).warn(argThat(message -> message.contains("shallow clone")
        && message.contains("git.commit.id.describe")
        && message.contains("git.closest.tag.name")
        && message.contains("git.closest.tag.message.full")
        && message.contains("git.closest.tag.message.short")
        && message.contains("git.closest.tag.commit.count")
        && message.contains("git.total.commit.count")
        && message.contains("git fetch --unshallow")));
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldLogWhyNoClosestTagIsFoundInAShallowClone(boolean useNativeGit)
      throws Exception {
    // given a shallow clone, where the tagged commits are not part of the fetched history
    File workingTree = cloneTestRepository(1);
    LogInterface log = mock(LogInterface.class);

    // when
    Properties properties = runPlugin(workingTree, useNativeGit, log);

    // then the closest tag stays empty, but the reason shows up in the debug log
    assertThat(properties.getProperty("git.closest.tag.name")).isEmpty();
    assertThat(properties.getProperty("git.closest.tag.message.full")).isEmpty();
    assertThat(properties.getProperty("git.closest.tag.message.short")).isEmpty();
    assertThat(properties.getProperty("git.closest.tag.commit.count")).isEmpty();
    verify(log, atLeastOnce()).debug(argThat(
        message -> message.startsWith("Could not find the closest tag of")
            && message.contains(GitDataProvider.NO_REACHABLE_TAG_HINT)));
    verify(log, atLeastOnce()).debug(argThat(
        message -> message.startsWith("Could not count the commits since the closest tag of")));
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldNotWarnForAFullClone(boolean useNativeGit) throws Exception {
    // given a clone that holds the full history
    File workingTree = cloneTestRepository(0);
    LogInterface log = mock(LogInterface.class);

    // when
    Properties properties = runPlugin(workingTree, useNativeGit, log);

    // then
    assertThat(properties.getProperty("git.closest.tag.name")).isEqualTo("v2.0");
    assertThat(properties.getProperty("git.closest.tag.commit.count")).isEqualTo("1");
    verify(log, never()).warn(argThat(message -> message.contains("shallow")));
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldOnlyWarnAboutHistoryDependentPropertiesThatAreGenerated(boolean useNativeGit)
      throws Exception {
    // given a shallow clone, where only some of the history dependent properties are generated
    File workingTree = cloneTestRepository(1);
    LogInterface log = mock(LogInterface.class);
    GitCommitIdPlugin.Callback cb = new GitCommitIdTestCallback()
        .setDotGitDirectory(new File(workingTree, ".git"))
        .setUseNativeGit(useNativeGit)
        .setLogInterface(log)
        .setExcludeProperties(Arrays.asList("git.commit.id.describe.*", "git.total.commit.count"))
        .build();

    // when
    GitCommitIdPlugin.runPlugin(cb, new Properties());

    // then
    verify(log).warn(argThat(message -> message.contains("shallow clone")
        && message.contains("git.closest.tag.name")
        && !message.contains("git.commit.id.describe")
        && !message.contains("git.total.commit.count")));
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldNotWarnWhenNoHistoryDependentPropertyIsGenerated(boolean useNativeGit)
      throws Exception {
    // given a shallow clone, where none of the history dependent properties are generated
    File workingTree = cloneTestRepository(1);
    LogInterface log = mock(LogInterface.class);
    GitCommitIdPlugin.Callback cb = new GitCommitIdTestCallback()
        .setDotGitDirectory(new File(workingTree, ".git"))
        .setUseNativeGit(useNativeGit)
        .setLogInterface(log)
        .setIncludeOnlyProperties(Arrays.asList("^git.commit.id.*$"))
        .setExcludeProperties(Arrays.asList("git.commit.id.describe.*"))
        .build();

    // when
    GitCommitIdPlugin.runPlugin(cb, new Properties());

    // then
    verify(log, never()).warn(argThat(message -> message.contains("shallow")));
  }

  /**
   * Clones the test repository that has the tags `v1.0` and `v2.0` on its first two commits and
   * its HEAD on the third commit, including all of its tags.
   *
   * @param depth the number of commits to fetch, or 0 to fetch the full history
   * @return the working tree of the clone
   */
  private File cloneTestRepository(int depth) throws Exception {
    File origin = folder.resolve("origin").resolve(".git").toFile();
    FileUtils.copyDirectory(
        AvailableGitTestRepo.WITH_THREE_COMMITS_AND_TWO_TAGS_CURRENTLY_ON_COMMIT_WITHOUT_TAG
            .getDir().getAbsoluteFile(),
        origin);
    File workingTree = folder.resolve("clone").toFile();
    CloneCommand clone = Git.cloneRepository()
        .setURI(origin.toURI().toString())
        .setDirectory(workingTree)
        .setCloneAllBranches(true);
    if (depth > 0) {
      clone.setDepth(depth);
    }
    try (Git git = clone.call()) {
      // like the checkout of Azure Pipelines, fetch the tags as well
      git.fetch().setRefSpecs("+refs/tags/*:refs/tags/*").call();
    }
    return workingTree;
  }

  private Properties runPlugin(File workingTree, boolean useNativeGit, LogInterface log)
      throws Exception {
    GitCommitIdPlugin.Callback cb = new GitCommitIdTestCallback()
        .setDotGitDirectory(new File(workingTree, ".git"))
        .setUseNativeGit(useNativeGit)
        .setLogInterface(log)
        .build();
    Properties properties = new Properties();
    GitCommitIdPlugin.runPlugin(cb, properties);
    return properties;
  }
}
