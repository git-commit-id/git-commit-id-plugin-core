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

import nu.studer.java.util.OrderedProperties;
import org.jspecify.annotations.NonNull;
import pl.project13.core.log.LogInterface;
import pl.project13.core.util.*;

import java.io.*;
import java.nio.charset.Charset;
import java.util.Comparator;
import java.util.Properties;

/** Writes the collected properties to a file. */
public class PropertiesFileGenerator {

  private LogInterface log;
  private BuildFileChangeListener buildFileChangeListener;
  private CommitIdPropertiesOutputFormat propertiesOutputFormat;
  private String prefixDot;
  private String projectName;

  /**
   * Creates a new generator.
   *
   * @param log the logger to use
   * @param buildFileChangeListener gets informed when the file was written, may be {@code null}
   * @param propertiesOutputFormat the format of the file
   * @param prefixDot the prefix of all properties including the trailing dot, e.g. {@code git.}
   * @param projectName the name of the project, which is only used in log and error messages
   */
  public PropertiesFileGenerator(LogInterface log, BuildFileChangeListener buildFileChangeListener, CommitIdPropertiesOutputFormat propertiesOutputFormat, String prefixDot, String projectName) {
    this.log = log;
    this.buildFileChangeListener = buildFileChangeListener;
    this.propertiesOutputFormat = propertiesOutputFormat;
    this.prefixDot = prefixDot;
    this.projectName = projectName;
  }

  /**
   * Writes the properties to a file, unless the existing file is still up-to-date. A different
   * build time alone does not count as a change.
   *
   * @param localProperties the properties to write
   * @param projectDir the directory a relative {@code propsFile} is resolved against
   * @param propsFile the file to write
   * @param sourceCharset the encoding of the file. It is ignored for the format {@link
   *     CommitIdPropertiesOutputFormat#PROPERTIES}, which always uses UTF-8.
   * @param escapeUnicode whether non-ASCII characters are escaped, which is only supported for the
   *     format {@link CommitIdPropertiesOutputFormat#PROPERTIES}
   * @throws GitCommitIdExecutionException the file could not be written
   */
  public void maybeGeneratePropertiesFile(
          @NonNull Properties localProperties,
          File projectDir,
          File propsFile,
          Charset sourceCharset,
          boolean escapeUnicode
  ) throws GitCommitIdExecutionException {
    final File gitPropsFile = craftPropertiesOutputFile(projectDir, propsFile);
    boolean shouldGenerate = true;

    if (gitPropsFile.exists()) {
      final Properties persistedProperties;
      try {
        persistedProperties = GenericFileManager.readProperties(
            log, propertiesOutputFormat, gitPropsFile, sourceCharset, projectName);
        final Properties propertiesCopy = (Properties) localProperties.clone();

        final String buildTimeProperty = prefixDot + GitCommitPropertyConstant.BUILD_TIME;

        propertiesCopy.setProperty(buildTimeProperty, "");
        persistedProperties.setProperty(buildTimeProperty, "");

        // only ignore a different value, the file needs an update when the property was added (e.g. by a plugin update) or removed
        final String buildTimeLongProperty = prefixDot + GitCommitPropertyConstant.BUILD_TIME_LONG;
        if (propertiesCopy.containsKey(buildTimeLongProperty) && persistedProperties.containsKey(buildTimeLongProperty)) {
          propertiesCopy.setProperty(buildTimeLongProperty, "");
          persistedProperties.setProperty(buildTimeLongProperty, "");
        }

        shouldGenerate = !propertiesCopy.equals(persistedProperties);
      } catch (GitCommitIdExecutionException e) {
        log.info(e.getMessage());
        shouldGenerate = true;
      }
    }

    if (shouldGenerate) {
      GenericFileManager.dumpProperties(
          log, propertiesOutputFormat, gitPropsFile, sourceCharset, escapeUnicode, projectName, localProperties);

      if (buildFileChangeListener != null) {
        buildFileChangeListener.changed(gitPropsFile);
      }
    } else {
      log.info(String.format("Properties file [%s] is up-to-date (for module %s)...", gitPropsFile.getAbsolutePath(), projectName));
    }
  }

  /**
   * Creates an empty set of properties that is sorted by key, so that the generated file is
   * reproducible.
   *
   * @return the new properties
   */
  public static OrderedProperties createOrderedProperties() {
    return new OrderedProperties.OrderedPropertiesBuilder()
            .withSuppressDateInComment(true)
            .withOrdering(Comparator.nullsLast(Comparator.naturalOrder()))
            .build();
  }

  /**
   * Determines the location of the generated file. Also used for up-to-date checks in maven plugin.
   *
   * @param projectDir the directory a relative {@code propsFile} is resolved against
   * @param propsFile the configured file
   * @return {@code propsFile} if it is absolute, otherwise its location inside of {@code projectDir}
   */
  public static File craftPropertiesOutputFile(File projectDir, File propsFile) {
    File returnPath;
    if (propsFile.isAbsolute()) {
      returnPath = propsFile;
    } else {
      returnPath = projectDir.toPath().resolve(propsFile.toPath()).toFile();
    }

    return returnPath;
  }
}
