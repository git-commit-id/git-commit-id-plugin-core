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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import org.eclipse.jgit.lib.Constants;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import pl.project13.core.GitCommitIdExecutionException;

/**
 * This class encapsulates logic to locate a valid .git directory of the currently used project. If
 * it's not already specified, this logic will try to find it.
 */
public class GitDirLocator {
  final File projectBasedir;
  final boolean useNativeGit;
  final boolean shouldFailOnNoGitDirectory;

  /**
   * Constructor to encapsulates all references required to locate a valid .git directory
   *
   * @param projectBasedir The project basedir that will be used as last resort to search
   *                       the parent project hierarchy until a .git directory is found.
   * @param useNativeGit Boolean that indicates if we use the native git implementation or the
   *                     jGit Implementation. For the native git we usually need to
   *                     use the parent "git"-Folder, as git can not run commands
   *                     in "your-project/.git".
   * @param shouldFailOnNoGitDirectory Boolean that indicates if the process should fail if no
   *                                   git directory can be found.
   */
  public GitDirLocator(
      File projectBasedir,
      boolean useNativeGit,
      boolean shouldFailOnNoGitDirectory) {
    this.projectBasedir = projectBasedir;
    this.useNativeGit = useNativeGit;
    this.shouldFailOnNoGitDirectory = shouldFailOnNoGitDirectory;
  }

  /**
   * Attempts to lookup a valid .git directory of the currently used project.
   *
   * @param manuallyConfiguredDir A user has the ability to configure a git-directory with the
   *     {@code dotGitDirectory} configuration setting. By default it should be simply {@code
   *     ${project.basedir}/.git}
   * @return A valid .git directory, or {@code null} if none could be found under the user specified
   *     location or within the project or it's reactor projects.
   */
  @Nullable
  public File lookupGitDirectory(@NonNull File manuallyConfiguredDir) throws GitCommitIdExecutionException {
    File dotGitDirectory = runSearch(manuallyConfiguredDir, true);
    if (shouldFailOnNoGitDirectory && !directoryExists(dotGitDirectory)) {
      throw new GitCommitIdExecutionException(
        ".git directory is not found! Please specify a valid [dotGitDirectory] in your"
          + " project");
    }
    // dotGitDirectory can be null here, when shouldFailOnNoGitDirectory == true
    if (useNativeGit && dotGitDirectory != null) {
      // Check if the resolved directory structure looks like it is a submodule
      // path like `your-project/.git/modules/remote-module`, or like the administrative
      // directory of a linked worktree like `your-project/.git/worktrees/remote-worktree`.
      // First what we need to find is the unresolvedGitDir.
      File unresolvedGitDir = runSearch(manuallyConfiguredDir, false);
      // Now to be extra sure, check if the unresolved ".git" we have found is actually a file,
      // which is the case for both submodules and linked worktrees.
      if (unresolvedGitDir != null
          && unresolvedGitDir.isFile()
          && (isSubmoduleGitDir(dotGitDirectory)
              || isWorktreeAdministrativeDir(readGitDirFile(unresolvedGitDir)))) {
        // Yes, it's a submodule or a linked worktree, so this becomes a bit more tricky!
        //
        // For a submodule we can not use the resolved dotGitDirectory which looks like
        // `your-project/.git/modules/remote-module`.
        // The main reason seems that some git commands like `git config`
        // consume the relative worktree configuration like
        // `worktree = ../../../remote-module` from that location.
        // When running `git config` in `your-project/.git/modules/remote-module`
        // it would fail with an error since the relative worktree location is
        // only valid from the original location (`your-project/remote-module/.git`).
        //
        // For a linked worktree we can not use the resolved dotGitDirectory either, since
        // that is the git directory shared by all worktrees. It has no working tree of its
        // own -- and when the worktrees are hosted by a bare repository there is no working
        // tree next to it at all -- so git commands run there would fail with
        // `fatal: this operation must be run in a work tree`. It also belongs to no worktree
        // in particular, so any branch or commit reported from there would not be the one of
        // the worktree that is currently being built.
        //
        // Hence instead of using the resolved git dir location we need to use the
        // unresolvedGitDir, but we need to keep in mind that we initially have pointed to
        // a `git`-File like `your-project/remote-module/.git`
        dotGitDirectory = unresolvedGitDir;
      }
      // The directory is likely an actual .dot-dir like `your-project/.git`.
      // In such a directory we can not run any git commands so we need to use the parent.
      dotGitDirectory = dotGitDirectory.getParentFile();
    }
    return dotGitDirectory;
  }

  /**
   * Attempts to lookup all directories git uses for the currently used project.
   * In contrast to {@link #lookupGitDirectory(File)} the result does not depend on
   * {@code useNativeGit} and also contains the git directory that is specific to a linked
   * worktree (which holds the {@code HEAD} of that worktree), see {@link GitDirectories}.
   *
   * @param manuallyConfiguredDir A user has the ability to configure a git-directory with the
   *     {@code dotGitDirectory} configuration setting. By default it should be simply {@code
   *     ${project.basedir}/.git}
   * @return the directories git uses, or {@code null} if no valid git directory could be found
   *     under the user specified location or within the project or it's reactor projects.
   * @throws GitCommitIdExecutionException if no valid git directory could be found and
   *     {@code shouldFailOnNoGitDirectory} is set.
   */
  @Nullable
  public GitDirectories lookupGitDirectories(@NonNull File manuallyConfiguredDir)
      throws GitCommitIdExecutionException {
    GitDirectories gitDirectories = toGitDirectories(runSearch(manuallyConfiguredDir, false));
    if (gitDirectories == null && manuallyConfiguredDir.isFile()) {
      // same as lookupGitDirectory: an invalid manually configured ".git" file falls back to
      // searching the project hierarchy
      gitDirectories = toGitDirectories(findProjectGitDirectory(false));
    }
    if (gitDirectories == null && shouldFailOnNoGitDirectory) {
      throw new GitCommitIdExecutionException(
        ".git directory is not found! Please specify a valid [dotGitDirectory] in your"
          + " project");
    }
    return gitDirectories;
  }

  /**
   * Resolves the directories git uses for the given {@code .git} directory or file.
   *
   * @return the directories or null if the given location does not lead to an existing git
   *     directory.
   */
  @Nullable
  private GitDirectories toGitDirectories(@Nullable File dotGit) {
    if (dotGit == null || !dotGit.exists()) {
      return null;
    }
    File gitDir = dotGit.isFile() ? readGitDirFile(dotGit) : dotGit;
    if (!isExistingDirectory(gitDir)) {
      return null;
    }
    File commonDir = resolveWorktree(gitDir);
    return new GitDirectories(normalize(dotGit), normalize(gitDir), normalize(commonDir));
  }

  private static File normalize(@NonNull File file) {
    return file.getAbsoluteFile().toPath().normalize().toFile();
  }

  private static boolean directoryExists(@Nullable File fileLocation) {
    return fileLocation != null && fileLocation.exists() && fileLocation.isDirectory();
  }

  @Nullable
  private File runSearch(@NonNull File manuallyConfiguredDir, boolean resolveGitReferenceFile) {
    if (manuallyConfiguredDir.exists()) {

      // If manuallyConfiguredDir is a directory then we can use it as the git path.
      if (manuallyConfiguredDir.isDirectory()) {
        return manuallyConfiguredDir;
      }

      if (manuallyConfiguredDir.isFile() && !resolveGitReferenceFile) {
        return manuallyConfiguredDir;
      }
      // If the path exists but is not a directory it might be a git submodule "gitdir" link.
      File gitDirLinkPath = processGitDirFile(manuallyConfiguredDir);

      // If the linkPath was found from the file and it exists then use it.
      if (isExistingDirectory(gitDirLinkPath)) {
        return gitDirLinkPath;
      }

      /*
       * FIXME: I think we should fail here because a manual path was set and it was not found
       * but I'm leaving it falling back to searching for the git path because that is the current
       * behaviour - Unluckypixie.
       */
    }

    return findProjectGitDirectory(resolveGitReferenceFile);
  }

  /**
   * Search up all the parent project hierarchy until a .git directory is found.
   *
   * @return File which represents the location of the .git directory or NULL if none found.
   */
  @Nullable
  private File findProjectGitDirectory(boolean resolveGitReferenceFile) {
    File basedir = this.projectBasedir;
    while (basedir != null) {
      File gitdir = new File(basedir, Constants.DOT_GIT);
      if (gitdir.exists()) {
        if (gitdir.isDirectory()) {
          return gitdir;
        } else if (gitdir.isFile()) {
          if (resolveGitReferenceFile) {
            return processGitDirFile(gitdir);
          } else {
            return gitdir;
          }
        } else {
          return null;
        }
      }
      basedir = basedir.getParentFile();
    }
    return null;
  }

  /**
   * Load a ".git" git submodule or worktree file and read the gitdir path from it.
   *
   * @return File object with path loaded or null
   */
  @Nullable
  private File processGitDirFile(@NonNull File file) {
    File gitDir = readGitDirFile(file);
    if (gitDir == null) {
      return null;
    }
    return resolveWorktree(gitDir);
  }

  /**
   * Load a ".git" git submodule or worktree file and read the gitdir path from it, without
   * resolving that path any further. For a linked worktree the returned location therefore is
   * the administrative directory of that worktree, like {@code a/.git/worktrees/X}.
   *
   * @return File object with path loaded or null
   */
  @Nullable
  private File readGitDirFile(@NonNull File file) {
    try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
      // There should be just one line in the file, e.g.
      // "gitdir: /usr/local/src/parentproject/.git/modules/submodule"
      String line = reader.readLine();
      if (line == null) {
        return null;
      }
      // Separate the key and the value in the string.
      String[] parts = line.split(": ");

      // If we don't have 2 parts or if the key is not gitdir then give up.
      if (parts.length != 2 || !parts[0].equals("gitdir")) {
        return null;
      }

      // All seems ok so return the "gitdir" value read from the file.
      // A relative gitdir value is relative to the directory that contains the ".git" file.
      return resolveAgainst(file.getParentFile(), parts[1]);
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * Attempts to resolve the actual location of the .git folder for a given
   * worktree.
   * For example for a worktree like {@code a/.git/worktrees/X} structure would
   * return {@code a/.git}.
   *
   * <p>The location is not derived from the name of the directories involved, since a repository
   * that hosts worktrees is not required to be named ".git" -- worktrees of a bare repository
   * live in {@code your-repository.git/worktrees/X}. Instead the "commondir" file that git
   * writes inside the administrative directory of every linked worktree is read, which points to
   * the git directory that is shared by all worktrees of the repository.
   *
   * If the conditions for a git worktree like file structure are met simply return the provided
   * argument as is.
   */
  static File resolveWorktree(File fileLocation) {
    if (!isWorktreeAdministrativeDir(fileLocation)) {
      return fileLocation;
    }
    File commonDir = readPathFromFile(fileLocation, "commondir");
    return commonDir != null ? commonDir : fileLocation;
  }

  /**
   * Checks if the given resolved git directory looks like the git directory of a submodule,
   * which is a path like {@code your-project/.git/modules/remote-module}.
   */
  private static boolean isSubmoduleGitDir(@NonNull File dotGitDirectory) {
    File parent = dotGitDirectory.getParentFile();
    if (parent == null) {
      return false;
    }
    File parentParent = parent.getParentFile();
    return parentParent != null
        && parentParent.getName().equals(".git")
        && parent.getName().equals("modules");
  }

  /**
   * Checks if the given location is the administrative directory git maintains for a linked
   * worktree, like {@code a/.git/worktrees/X}. Git writes a "gitdir" file (pointing back to the
   * ".git" file inside that worktree) and a "commondir" file (pointing to the git directory
   * shared by all worktrees) in there. Requiring both files also tells such a directory apart
   * from the git directory of a submodule.
   */
  private static boolean isWorktreeAdministrativeDir(@Nullable File fileLocation) {
    return fileLocation != null
        && new File(fileLocation, "gitdir").isFile()
        && new File(fileLocation, "commondir").isFile();
  }

  /**
   * Reads a file that contains a single path, like the "gitdir" and "commondir" files git writes
   * inside the administrative directory of a linked worktree.
   *
   * @return the path the file points to, resolved against the directory that contains it when it
   *     is relative, or null when the file can not be read.
   */
  @Nullable
  private static File readPathFromFile(@NonNull File directory, @NonNull String filename) {
    File file = new File(directory, filename);
    try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
      String line = reader.readLine();
      if (line == null || line.trim().isEmpty()) {
        return null;
      }
      return resolveAgainst(directory, line.trim());
    } catch (IOException e) {
      return null;
    }
  }

  /**
   * Resolves a path that git has written into one of its metadata files. Git may store those
   * either absolute or relative to the directory that holds the file it was read from.
   */
  private static File resolveAgainst(@Nullable File directory, @NonNull String path) {
    File file = new File(path);
    if (file.isAbsolute() || directory == null) {
      return file;
    }
    return new File(directory, path);
  }

  /**
   * Helper method to validate that the specified {@code File} is an existing directory.
   *
   * @param fileLocation The {@code File} that should be checked if it's actually an existing
   *     directory.
   * @return {@code true} if the specified {@code File} is an existing directory, {@false}
   *     otherwise.
   */
  private static boolean isExistingDirectory(@Nullable File fileLocation) {
    return fileLocation != null && fileLocation.exists() && fileLocation.isDirectory();
  }
}
