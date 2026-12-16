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

package pl.project13.core.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pl.project13.core.GitCommitIdExecutionException;


public class GitDirLocatorTest {
  @TempDir
  public Path folder;

  @Test
  public void shouldUseTheManuallySpecifiedDirectory() throws Exception {
    // given
    File dotGitDir = folder.toFile();
    try {
      // when
      GitDirLocator locator = new GitDirLocator(dotGitDir, false, true);
      File foundDirectory = locator.lookupGitDirectory(dotGitDir);

      // then
      assertThat(foundDirectory).isNotNull();
      assertThat(foundDirectory.getAbsolutePath()).isEqualTo(dotGitDir.getAbsolutePath());
    } finally {
      if (!dotGitDir.delete()) {
        dotGitDir.deleteOnExit();
      }
    }
  }

  @Test
  public void shouldResolveRelativeSubmodule() throws Exception {
    // given
    folder.resolve("main-project").toFile().mkdirs();
    folder.resolve("main-project")
      .resolve(".git")
      .resolve("modules")
      .resolve("sub-module").toFile().mkdirs();
    folder.resolve("main-project").resolve("sub-module").toFile().mkdirs();

    // and a .git dir in submodule that points to the main's project .git/modules/submodule
    File dotGitDir = folder
        .resolve("main-project")
        .resolve("sub-module")
        .resolve(".git")
        .toFile();
    Files.write(
        dotGitDir.toPath(),
        "gitdir: ../.git/modules/sub-module".getBytes()
    );

    try {
      // when
      GitDirLocator locator = new GitDirLocator(dotGitDir, false, true);
      File foundDirectory = locator.lookupGitDirectory(dotGitDir);

      // then
      assertThat(foundDirectory).isNotNull();
      assertThat(
          foundDirectory.getCanonicalFile()
      ).isEqualTo(
          folder
          .resolve("main-project")
          .resolve(".git")
          .resolve("modules")
          .resolve("sub-module")
          .toFile()
      );
    } finally {
      if (!dotGitDir.delete()) {
        dotGitDir.deleteOnExit();
      }
    }
  }

  @Test
  public void shouldResolveSubmoduleForNativeGit() throws Exception {
    // given
    folder.resolve("main-project")
      .resolve(".git")
      .resolve("modules")
      .resolve("sub-module").toFile().mkdirs();
    folder.resolve("main-project").resolve("sub-module").toFile().mkdirs();

    File dotGitDir = folder
        .resolve("main-project")
        .resolve("sub-module")
        .resolve(".git")
        .toFile();
    Files.write(
        dotGitDir.toPath(),
        "gitdir: ../.git/modules/sub-module".getBytes()
    );

    // when
    GitDirLocator locator = new GitDirLocator(dotGitDir.getParentFile(), true, true);
    File foundDirectory = locator.lookupGitDirectory(dotGitDir);

    // then the native git executable needs to run inside the working tree of the submodule
    assertThat(foundDirectory).isNotNull();
    assertThat(foundDirectory.getCanonicalFile()).isEqualTo(
        folder.resolve("main-project").resolve("sub-module").toFile().getCanonicalFile()
    );
  }

  @Test
  public void testWorktreeResolution() throws Exception {
    // given a worktree of a repository that keeps its git directory in ".git"
    Path gitDir = folder.resolve("main-project").resolve(".git");
    Path administrativeDir = createLinkedWorktree(gitDir, "wt", folder.resolve("wt"), false);

    // then the git directory shared by all worktrees is resolved
    assertThat(GitDirLocator.resolveWorktree(administrativeDir.toFile()).getCanonicalFile())
        .isEqualTo(gitDir.toFile().getCanonicalFile());
  }

  @Test
  public void testWorktreeResolutionForBareRepository() throws Exception {
    // given a worktree of a bare repository, whose git directory is not named ".git"
    Path gitDir = folder.resolve("main-project.git");
    Path administrativeDir = createLinkedWorktree(gitDir, "wt", folder.resolve("wt"), false);

    // then the git directory shared by all worktrees is resolved just the same
    assertThat(GitDirLocator.resolveWorktree(administrativeDir.toFile()).getCanonicalFile())
        .isEqualTo(gitDir.toFile().getCanonicalFile());
  }

  @Test
  public void testWorktreeResolutionIsNoopForOtherDirectories() throws Exception {
    // tests to ensure we do not try to modify things that should not be modified
    String[] noopCases = {
      "",
      "a",
      "a/b",
      ".git/worktrees",
      ".git/worktrees/",
      "a.git/worktrees/b",
      ".git/modules",
      ".git/modules/",
      "a.git/modules/b",
      "a/.git/worktrees/b",
      "/a/.git/worktrees/b",
    };
    for (String path : noopCases) {
      assertThat(GitDirLocator.resolveWorktree(new File(path))).isEqualTo(new File(path));
    }

    // the git directory of a submodule is not the administrative directory of a worktree
    File submoduleGitDir = folder
        .resolve("main-project")
        .resolve(".git")
        .resolve("modules")
        .resolve("sub-module").toFile();
    submoduleGitDir.mkdirs();
    assertThat(GitDirLocator.resolveWorktree(submoduleGitDir)).isEqualTo(submoduleGitDir);

    // and neither is a directory that only holds one of the two files git writes for a worktree
    File incompleteDir = folder.resolve("incomplete").toFile();
    incompleteDir.mkdirs();
    Files.write(new File(incompleteDir, "commondir").toPath(), "../..".getBytes());
    assertThat(GitDirLocator.resolveWorktree(incompleteDir)).isEqualTo(incompleteDir);
  }

  @Test
  public void shouldResolveWorktreeForNativeGit() throws Exception {
    assertWorktreeLookup(folder.resolve("main-project").resolve(".git"), true, false);
  }

  @Test
  public void shouldResolveSubmoduleInLinkedWorktreeForNativeGit() throws Exception {
    // given a submodule checked out inside a linked worktree, whose git directory is kept in
    // `main-project/.git/worktrees/wt/modules/sub-module` and has no "commondir" file
    Path gitDir = folder.resolve("main-project").resolve(".git");
    Path worktree = folder.resolve("wt");
    Path administrativeDir = createLinkedWorktree(gitDir, "wt", worktree, false);

    assertSubmoduleLookup(
        administrativeDir.resolve("modules").resolve("sub-module"),
        worktree.resolve("sub-module"));
  }

  @Test
  public void shouldResolveSubmoduleAtNestedPathForNativeGit() throws Exception {
    // given a submodule whose name contains a slash, like `libs/nested`
    assertSubmoduleLookup(
        folder.resolve("main-project/.git/modules/libs/nested"),
        folder.resolve("main-project/libs/nested"));
  }

  @Test
  public void shouldResolveSubmoduleOfSubmoduleForNativeGit() throws Exception {
    // given a submodule `inner` within the submodule `sub`, which git keeps below the git
    // directory of `sub`
    assertSubmoduleLookup(
        folder.resolve("main-project/.git/modules/sub/modules/inner"),
        folder.resolve("main-project/sub/inner"));
  }

  @Test
  public void shouldResolveSubmoduleWithColonAndSpaceInNameForNativeGit() throws Exception {
    // given a submodule named `odd: name`, whose `.git` file reads
    // `gitdir: ../.git/modules/odd: name`
    assertSubmoduleLookup(
        folder.resolve("main-project/.git/modules/odd: name"),
        folder.resolve("main-project/odd: name"));
  }

  @Test
  public void shouldResolveWorktreeBelowPathWithColonAndSpaceForNativeGit() throws Exception {
    // given a linked worktree whose `.git` file holds an absolute path that contains ": "
    assertWorktreeLookup(folder.resolve("work: 2026").resolve(".git"), true, false);
  }

  @Test
  public void shouldResolveWorktreeBelowPathWithColonAndSpaceForJGit() throws Exception {
    assertWorktreeLookup(folder.resolve("work: 2026").resolve(".git"), false, false);
  }

  @Test
  public void shouldIgnoreTrailingWhitespaceInGitDirFile() throws Exception {
    // given a `.git` file with a CRLF line ending and trailing blanks, which git ignores
    Path submoduleGitDir = folder.resolve("main-project/.git/modules/sub");
    Path submodule = folder.resolve("main-project/sub");
    Files.createDirectories(submoduleGitDir);
    Files.createDirectories(submodule);
    Path dotGitFile = submodule.resolve(".git");
    Files.write(dotGitFile, "gitdir: ../.git/modules/sub  \r\n".getBytes());

    // when
    File foundDirectory =
        new GitDirLocator(submodule.toFile(), true, true).lookupGitDirectory(dotGitFile.toFile());

    // then
    assertThat(foundDirectory).isNotNull();
    assertThat(foundDirectory.getCanonicalFile()).isEqualTo(submodule.toFile().getCanonicalFile());
  }

  @Test
  public void shouldNotAcceptGitDirFileWithoutGitDirPrefix() throws Exception {
    // given a `.git` file that does not start with "gitdir: "
    Path submodule = folder.resolve("main-project/sub");
    Files.createDirectories(folder.resolve("main-project/.git/modules/sub"));
    Files.createDirectories(submodule);
    Path dotGitFile = submodule.resolve(".git");
    Files.write(dotGitFile, "something: ../.git/modules/sub\n".getBytes());

    GitDirLocator locator = new GitDirLocator(submodule.toFile(), true, true);

    // when / then
    assertThatThrownBy(() -> locator.lookupGitDirectory(dotGitFile.toFile()))
        .isInstanceOf(GitCommitIdExecutionException.class);
  }

  @Test
  public void shouldResolveWorktreeOfBareRepositoryForNativeGit() throws Exception {
    assertWorktreeLookup(folder.resolve("main-project.git"), true, false);
  }

  @Test
  public void shouldResolveWorktreeWithRelativePathsForNativeGit() throws Exception {
    // git writes relative paths when the repository has `worktree.useRelativePaths` enabled
    assertWorktreeLookup(folder.resolve("main-project").resolve(".git"), true, true);
  }

  @Test
  public void shouldResolveWorktreeForJGit() throws Exception {
    assertWorktreeLookup(folder.resolve("main-project").resolve(".git"), false, false);
  }

  @Test
  public void shouldLookupGitDirectoriesOfARegularRepository() throws Exception {
    // given a project in a sub directory of a regular repository
    Path dotGit = Files.createDirectories(folder.resolve("main-project").resolve(".git"));
    Path subProject = Files.createDirectories(folder.resolve("main-project").resolve("sub"));

    // when
    GitDirectories directories = new GitDirLocator(subProject.toFile(), false, true)
        .lookupGitDirectories(subProject.resolve(".git").toFile());

    // then all directories are the .git directory of the repository
    assertThat(directories).isNotNull();
    assertThat(directories.getDotGit().getCanonicalFile())
        .isEqualTo(dotGit.toFile().getCanonicalFile());
    assertThat(directories.getGitDir().getCanonicalFile())
        .isEqualTo(dotGit.toFile().getCanonicalFile());
    assertThat(directories.getCommonDir().getCanonicalFile())
        .isEqualTo(dotGit.toFile().getCanonicalFile());
  }

  @Test
  public void shouldLookupGitDirectoriesOfASubmodule() throws Exception {
    // given
    Path submoduleGitDir = Files.createDirectories(folder
        .resolve("main-project").resolve(".git").resolve("modules").resolve("sub-module"));
    Path submodule = Files.createDirectories(folder.resolve("main-project").resolve("sub-module"));
    Path dotGitFile = submodule.resolve(".git");
    Files.write(dotGitFile, "gitdir: ../.git/modules/sub-module".getBytes());

    // when
    GitDirectories directories = new GitDirLocator(submodule.toFile(), false, true)
        .lookupGitDirectories(dotGitFile.toFile());

    // then
    assertThat(directories).isNotNull();
    assertThat(directories.getDotGit().getCanonicalFile())
        .isEqualTo(dotGitFile.toFile().getCanonicalFile());
    assertThat(directories.getGitDir().getCanonicalFile())
        .isEqualTo(submoduleGitDir.toFile().getCanonicalFile());
    assertThat(directories.getCommonDir().getCanonicalFile())
        .isEqualTo(submoduleGitDir.toFile().getCanonicalFile());
  }

  @Test
  public void shouldLookupGitDirectoriesOfALinkedWorktree() throws Exception {
    assertWorktreeDirectoriesLookup(folder.resolve("main-project").resolve(".git"), false);
  }

  @Test
  public void shouldLookupGitDirectoriesOfALinkedWorktreeWithRelativePaths() throws Exception {
    assertWorktreeDirectoriesLookup(folder.resolve("main-project").resolve(".git"), true);
  }

  @Test
  public void shouldLookupGitDirectoriesOfALinkedWorktreeOfABareRepository() throws Exception {
    assertWorktreeDirectoriesLookup(folder.resolve("main-project.git"), false);
  }

  @Test
  public void shouldLookupGitDirectoriesWhenTheManuallyConfiguredDirectoryDoesNotExist()
      throws Exception {
    // given
    Path dotGit = Files.createDirectories(folder.resolve("main-project").resolve(".git"));

    // when
    GitDirectories directories =
        new GitDirLocator(dotGit.getParent().toFile(), false, true)
            .lookupGitDirectories(folder.resolve("does-not-exist").toFile());

    // then the project hierarchy is searched
    assertThat(directories).isNotNull();
    assertThat(directories.getGitDir().getCanonicalFile())
        .isEqualTo(dotGit.toFile().getCanonicalFile());
  }

  @Test
  public void shouldNotFindGitDirectoriesOutsideOfARepository() throws Exception {
    // given a .git file that points nowhere and no repository in the project hierarchy
    Path project = Files.createDirectories(folder.resolve("project"));
    Path dotGitFile = project.resolve(".git");
    Files.write(dotGitFile, "gitdir: ../does-not-exist".getBytes());

    // then
    assertThat(new GitDirLocator(project.toFile(), false, false)
        .lookupGitDirectories(dotGitFile.toFile())).isNull();
    assertThatThrownBy(() -> new GitDirLocator(project.toFile(), false, true)
        .lookupGitDirectories(dotGitFile.toFile()))
        .isInstanceOf(GitCommitIdExecutionException.class);
  }

  private void assertWorktreeDirectoriesLookup(Path gitDir, boolean useRelativePaths)
      throws Exception {
    // given
    Path worktree = folder.resolve("wt");
    Path administrativeDir = createLinkedWorktree(gitDir, "wt", worktree, useRelativePaths);
    File dotGitFile = worktree.resolve(".git").toFile();

    // when
    GitDirectories directories = new GitDirLocator(worktree.toFile(), false, true)
        .lookupGitDirectories(dotGitFile);

    // then the HEAD is taken from the administrative directory of the worktree,
    // everything else from the git directory shared by all worktrees
    assertThat(directories).isNotNull();
    assertThat(directories.getDotGit().getCanonicalFile())
        .isEqualTo(dotGitFile.getCanonicalFile());
    assertThat(directories.getGitDir().getCanonicalFile())
        .isEqualTo(administrativeDir.toFile().getCanonicalFile());
    assertThat(directories.getCommonDir().getCanonicalFile())
        .isEqualTo(gitDir.toFile().getCanonicalFile());
  }

  /**
   * Looks up the git directory for a project that is checked out in a linked worktree and asserts
   * that the native git executable ends up inside the working tree of that worktree, while jgit
   * ends up in the git directory that is shared by all worktrees.
   */
  private void assertWorktreeLookup(Path gitDir, boolean useNativeGit, boolean useRelativePaths)
      throws Exception {
    // given
    Path worktree = folder.resolve("wt");
    createLinkedWorktree(gitDir, "wt", worktree, useRelativePaths);
    File dotGitDir = worktree.resolve(".git").toFile();

    // when
    GitDirLocator locator = new GitDirLocator(worktree.toFile(), useNativeGit, true);
    File foundDirectory = locator.lookupGitDirectory(dotGitDir);

    // then
    File expected = useNativeGit ? worktree.toFile() : gitDir.toFile();
    assertThat(foundDirectory).isNotNull();
    assertThat(foundDirectory.getCanonicalFile()).isEqualTo(expected.getCanonicalFile());
  }

  private void assertSubmoduleLookup(Path submoduleGitDir, Path submodule) throws Exception {
    // given the `.git` file git writes into a submodule, which holds a relative path
    Files.createDirectories(submoduleGitDir);
    Files.createDirectories(submodule);
    Path dotGitFile = submodule.resolve(".git");
    Files.write(dotGitFile, ("gitdir: " + submodule.relativize(submoduleGitDir) + "\n").getBytes());

    // when
    GitDirLocator locator = new GitDirLocator(submodule.toFile(), true, true);
    File foundDirectory = locator.lookupGitDirectory(dotGitFile.toFile());

    // then the native git executable needs to run inside the working tree of the submodule
    assertThat(foundDirectory).isNotNull();
    assertThat(foundDirectory.getCanonicalFile()).isEqualTo(submodule.toFile().getCanonicalFile());
  }

  /**
   * Creates the file structure git creates for a linked worktree: an administrative directory
   * {@code <gitDir>/worktrees/<name>} that holds a "gitdir" file pointing to the ".git" file of
   * the worktree and a "commondir" file pointing back to the git directory that is shared by all
   * worktrees, plus the ".git" file inside the worktree itself.
   *
   * @return the administrative directory of the created worktree
   */
  private Path createLinkedWorktree(Path gitDir, String name, Path worktree, boolean relativePaths)
      throws Exception {
    Path administrativeDir = gitDir.resolve("worktrees").resolve(name);
    Files.createDirectories(administrativeDir);
    Files.createDirectories(worktree);

    Path dotGitFile = worktree.resolve(".git");
    Path linkToAdministrativeDir = relativePaths
        ? worktree.relativize(administrativeDir)
        : administrativeDir;
    Path linkToDotGitFile = relativePaths
        ? administrativeDir.relativize(dotGitFile)
        : dotGitFile;

    Files.write(dotGitFile, ("gitdir: " + linkToAdministrativeDir + "\n").getBytes());
    Files.write(administrativeDir.resolve("gitdir"), (linkToDotGitFile + "\n").getBytes());
    Files.write(administrativeDir.resolve("commondir"), "../..\n".getBytes());
    return administrativeDir;
  }
}
