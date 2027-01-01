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

import java.util.List;
import java.util.Properties;

import org.jspecify.annotations.Nullable;
import pl.project13.core.log.LogInterface;


/** Applies the configured include and exclude rules to the properties. */
public class PropertiesFilterer {

  private LogInterface log;

  /**
   * Creates a new filter.
   *
   * @param log the logger to use
   */
  public PropertiesFilterer(LogInterface log) {
    this.log = log;
  }

  /**
   * Removes all properties that match at least one of the exclusions.
   *
   * @param properties the properties to filter
   * @param exclusions regular expressions for the full property names. Nothing is removed if it is
   *     {@code null} or empty.
   * @param prefixDot only properties that start with this prefix are considered
   */
  public void filterNot(Properties properties, @Nullable List<String> exclusions, String prefixDot) {
    if (exclusions == null || exclusions.isEmpty()) {
      return;
    }

    properties.stringPropertyNames()
            .stream()
            .filter(key -> isOurProperty(key, prefixDot))
            .forEach(key -> {
              if (exclusions.stream()
                      .anyMatch(key::matches)) {
                log.debug(String.format("shouldExclude.apply(%s)", key));
                properties.remove(key);
              }
            });
  }

  /**
   * Removes all properties that match none of the inclusions.
   *
   * @param properties the properties to filter
   * @param inclusions regular expressions for the full property names. Nothing is removed if it is
   *     {@code null} or empty.
   * @param prefixDot only properties that start with this prefix are considered
   */
  public void filter(Properties properties, @Nullable List<String> inclusions, String prefixDot) {
    if (inclusions == null || inclusions.isEmpty()) {
      return;
    }

    properties.stringPropertyNames()
            .stream()
            .filter(key -> isOurProperty(key, prefixDot))
            .forEach(key -> {
              if (inclusions.stream()
                      .noneMatch(key::matches)) {
                log.debug(String.format("!shouldInclude.apply(%s)", key));
                properties.remove(key);
              }
            });
  }

  /**
   * Checks if a property is wanted. The exclusions take precedence over the inclusions.
   *
   * @param keyWithPrefix the full name of the property
   * @param inclusions regular expressions of which at least one has to match, unless it is {@code
   *     null} or empty
   * @param exclusions regular expressions of which none may match, may be {@code null}
   * @return {@code true} if the property is wanted
   */
  public static boolean isIncluded(String keyWithPrefix, @Nullable List<String> inclusions, @Nullable List<String> exclusions) {
    boolean included = true;
    if (inclusions != null && !inclusions.isEmpty()) {
      included &= inclusions.stream()
              .anyMatch(keyWithPrefix::matches);
    }
    if (exclusions != null && !exclusions.isEmpty()) {
      included &= exclusions.stream()
              .noneMatch(keyWithPrefix::matches);
    }

    return included;
  }

  private boolean isOurProperty(String key, String prefixDot) {
    return key.startsWith(prefixDot);
  }
}
