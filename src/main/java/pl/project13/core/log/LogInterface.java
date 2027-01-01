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

package pl.project13.core.log;

/** Bridge to the logger of the build tool. */
public interface LogInterface {
  /**
   * Logs details that help to analyze problems.
   *
   * @param msg the message
   */
  void debug(String msg);

  /**
   * Logs general information.
   *
   * @param msg the message
   */
  void info(String msg);

  /**
   * Logs a potential problem.
   *
   * @param msg the message
   */
  void warn(String msg);

  /**
   * Logs an error.
   *
   * @param msg the message
   */
  void error(String msg);

  /**
   * Logs an error together with its cause.
   *
   * @param msg the message
   * @param t the cause of the error
   */
  void error(String msg, Throwable t);
}
