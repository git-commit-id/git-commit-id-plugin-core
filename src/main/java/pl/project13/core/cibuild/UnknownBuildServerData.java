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

package pl.project13.core.cibuild;

import org.jspecify.annotations.NonNull;
import pl.project13.core.log.LogInterface;

import java.util.Map;
import java.util.Properties;

/**
 * Used when the build does not run on a known build server. Provides neither a build number nor a
 * branch.
 */
public class UnknownBuildServerData extends BuildServerDataProvider {
  /**
   * Creates a new instance.
   *
   * @param log the logger to use
   * @param env the current system environment variables
   */
  public UnknownBuildServerData(@NonNull LogInterface log, @NonNull Map<String, String> env) {
    super(log, env);
  }

  @Override
  void loadBuildNumber(@NonNull Properties properties) {
  }

  @Override
  public String getBuildBranch() {
    return "";
  }
}
