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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.util.FS;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Has to be used by every test that runs JGit inside of a temporary directory.
 *
 * <p>{@link JGitProvider} enables {@code FS.FileStoreAttributes.setBackground(true)}: the first time
 * JGit sees a file store it measures the timestamp resolution by writing {@code .probe-*} files
 * into the repository directory, and if that takes longer than 100ms the measurement continues
 * in a background thread. On a fresh machine (e.g. CI without a cached
 * {@code ~/.config/jgit/config}) those probe files may still be written into the temporary directory
 * while it is deleted after the test, which randomly fails with {@code DirectoryNotEmptyException}.
 *
 * <p>This extension measures the file store of the temp directory synchronously, before any test of
 * the class runs, so JGit only uses the cached result afterwards.
 */
public class JGitFileStoreExtension implements BeforeAllCallback {
  @Override
  public void beforeAll(ExtensionContext context) throws IOException {
    Path probeDir = Files.createTempDirectory("git-commit-id-core-probe");
    try {
      FS.FileStoreAttributes.setBackground(false);
      FS.FileStoreAttributes.get(probeDir);
    } finally {
      FileUtils.deleteDirectory(probeDir.toFile());
    }
  }
}
