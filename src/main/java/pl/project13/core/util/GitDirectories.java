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

import java.io.File;
import java.util.Objects;
import org.jspecify.annotations.NonNull;

/**
 * The directories git uses for a project, as found by
 * {@link GitDirLocator#lookupGitDirectories(File)}.
 *
 * <p>For a regular repository all of them point to the same {@code .git} directory. For a
 * submodule or a linked worktree the {@code .git} is a file that points to the actual git
 * directory. For a linked worktree that git directory only holds the files specific to the
 * worktree (e.g. its {@code HEAD}), while the files shared by all worktrees (e.g. the
 * {@code refs} and the {@code objects}) live in the common git directory.
 */
public final class GitDirectories {
  private final File dotGit;
  private final File gitDir;
  private final File commonDir;

  GitDirectories(@NonNull File dotGit, @NonNull File gitDir, @NonNull File commonDir) {
    this.dotGit = dotGit;
    this.gitDir = gitDir;
    this.commonDir = commonDir;
  }

  /**
   * The {@code .git} that was found: either a directory or, for a submodule or a linked worktree,
   * a file that points to the git directory (e.g. {@code your-project/.git}).
   *
   * @return the {@code .git} directory or file that was found
   */
  @NonNull
  public File getDotGit() {
    return dotGit;
  }

  /**
   * The git directory that holds the {@code HEAD} (what git calls {@code $GIT_DIR}). For a linked
   * worktree this is its administrative directory (e.g. {@code your-repo/.git/worktrees/X}), for
   * a submodule something like {@code your-project/.git/modules/X}.
   *
   * @return the git directory
   */
  @NonNull
  public File getGitDir() {
    return gitDir;
  }

  /**
   * The git directory that is shared by all worktrees of the repository and holds e.g. the
   * {@code refs}, the {@code packed-refs} and the {@code objects} (what git calls
   * {@code $GIT_COMMON_DIR}). Unless the project is checked out in a linked worktree this is the
   * same as {@link #getGitDir()}.
   *
   * @return the common git directory
   */
  @NonNull
  public File getCommonDir() {
    return commonDir;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof GitDirectories)) {
      return false;
    }
    GitDirectories that = (GitDirectories) o;
    return dotGit.equals(that.dotGit)
        && gitDir.equals(that.gitDir)
        && commonDir.equals(that.commonDir);
  }

  @Override
  public int hashCode() {
    return Objects.hash(dotGit, gitDir, commonDir);
  }

  @Override
  public String toString() {
    return "GitDirectories{dotGit=" + dotGit + ", gitDir=" + gitDir
        + ", commonDir=" + commonDir + "}";
  }
}
