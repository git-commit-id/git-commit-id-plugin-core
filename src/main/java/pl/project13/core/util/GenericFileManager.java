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

import nu.studer.java.util.OrderedProperties;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import pl.project13.core.CannotReadFileException;
import pl.project13.core.CommitIdPropertiesOutputFormat;
import pl.project13.core.GitCommitIdExecutionException;
import pl.project13.core.PropertiesFileGenerator;
import pl.project13.core.log.LogInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;

/** Reads and writes files with properties in any {@link CommitIdPropertiesOutputFormat}. */
public class GenericFileManager {
  /** Creates a new instance. Not needed, since all methods are static. */
  public GenericFileManager() {
  }

  /**
   * Reads the properties from an UTF-8 encoded file.
   *
   * @param propertiesOutputFormat the format of the file
   * @param gitPropsFile the file to read
   * @return the properties of the file
   * @throws GitCommitIdExecutionException the file could not be read
   */
  public static Properties readPropertiesAsUtf8(
      @NonNull CommitIdPropertiesOutputFormat propertiesOutputFormat,
      @NonNull File gitPropsFile
  ) throws GitCommitIdExecutionException {
    return readProperties(
      propertiesOutputFormat,
      gitPropsFile,
      StandardCharsets.UTF_8
    );
  }

  /**
   * Reads the properties from a file without logging anything.
   *
   * @param propertiesOutputFormat the format of the file
   * @param gitPropsFile the file to read
   * @param sourceCharset the encoding of the file. It is ignored for the format {@link
   *     CommitIdPropertiesOutputFormat#PROPERTIES}, which always uses UTF-8.
   * @return the properties of the file
   * @throws GitCommitIdExecutionException the file could not be read
   */
  public static Properties readProperties(
      @NonNull CommitIdPropertiesOutputFormat propertiesOutputFormat,
      @NonNull File gitPropsFile,
      @NonNull Charset sourceCharset
  ) throws GitCommitIdExecutionException {
    return readProperties(
      null,
      propertiesOutputFormat,
      gitPropsFile,
      sourceCharset,
      null
    );
  }

  /**
   * Reads the properties from a file.
   *
   * @param log the logger to use, or {@code null} to not log anything
   * @param propertiesOutputFormat the format of the file
   * @param gitPropsFile the file to read
   * @param sourceCharset the encoding of the file. It is ignored for the format {@link
   *     CommitIdPropertiesOutputFormat#PROPERTIES}, which always uses UTF-8.
   * @param projectName the name of the project for the messages, may be {@code null}
   * @return the properties of the file
   * @throws GitCommitIdExecutionException the file could not be read
   */
  @NonNull
  public static Properties readProperties(
      @Nullable LogInterface log,
      @NonNull CommitIdPropertiesOutputFormat propertiesOutputFormat,
      @NonNull File gitPropsFile,
      @NonNull Charset sourceCharset,
      @Nullable String projectName
  ) throws GitCommitIdExecutionException {
    final Properties persistedProperties;

    try {
      if (log != null) {
        log.info(String.format("Reading existing %s file [%s] (for project %s)...",
            propertiesOutputFormat.name().toLowerCase(), gitPropsFile.getAbsolutePath(), projectName));
      }
      switch (propertiesOutputFormat) {
        case JSON:
          persistedProperties = JsonManager.readJsonProperties(gitPropsFile, sourceCharset);
          break;
        case PROPERTIES:
          persistedProperties = PropertyManager.readProperties(gitPropsFile);
          break;
        case XML:
          persistedProperties = XmlManager.readXmlProperties(gitPropsFile, sourceCharset);
          break;
        case YML:
          persistedProperties = YmlManager.readYmlProperties(gitPropsFile, sourceCharset);
          break;
        default:
          throw new GitCommitIdExecutionException("Not implemented:" + propertiesOutputFormat);
      }
    } catch (final CannotReadFileException ex) {
      // Read has failed, regenerate file
      throw new GitCommitIdExecutionException(
        String.format("Cannot read file [%s] (for project %s)...", gitPropsFile.getAbsolutePath(), projectName));
    }
    return persistedProperties;
  }

  /**
   * Writes the properties to a file, sorted by key except for the format {@link
   * CommitIdPropertiesOutputFormat#YML}. Missing parent directories are created.
   *
   * @param log the logger to use, or {@code null} to not log anything
   * @param propertiesOutputFormat the format of the file
   * @param gitPropsFile the file to write
   * @param sourceCharset the encoding of the file. It is ignored for the format {@link
   *     CommitIdPropertiesOutputFormat#PROPERTIES}, which always uses UTF-8.
   * @param escapeUnicode whether non-ASCII characters are escaped, which is only supported for the
   *     format {@link CommitIdPropertiesOutputFormat#PROPERTIES}
   * @param projectName the name of the project for the messages, may be {@code null}
   * @param propertiesToDump the properties to write
   * @throws GitCommitIdExecutionException the file could not be written
   */
  public static void dumpProperties(
      @Nullable LogInterface log,
      @NonNull CommitIdPropertiesOutputFormat propertiesOutputFormat,
      @NonNull File gitPropsFile,
      @NonNull Charset sourceCharset,
      boolean escapeUnicode,
      @Nullable String projectName,
      @NonNull Properties propertiesToDump
  ) throws GitCommitIdExecutionException {
    try {
      if (log != null) {
        log.info(String.format("Writing %s file [%s] (for project %s)...",
            propertiesOutputFormat.name().toLowerCase(), gitPropsFile.getAbsolutePath(), projectName));
      }

      Files.createDirectories(gitPropsFile.getParentFile().toPath());
      try (final OutputStream outputStream = new FileOutputStream(gitPropsFile)) {
        OrderedProperties sortedLocalProperties = PropertiesFileGenerator.createOrderedProperties();
        propertiesToDump.forEach((key, value) -> sortedLocalProperties.setProperty((String) key, (String) value));
        switch (propertiesOutputFormat) {
          case JSON:
            JsonManager.dumpJson(outputStream, sortedLocalProperties, sourceCharset);
            break;
          case PROPERTIES:
            // using outputStream directly instead of outputWriter this way the UTF-8 characters appears in unicode escaped form
            PropertyManager.dumpProperties(outputStream, sortedLocalProperties, escapeUnicode);
            break;
          case XML:
            // using outputStream directly instead of outputWriter this way the UTF-8 characters appears in unicode escaped form
            XmlManager.dumpXml(outputStream, sortedLocalProperties, sourceCharset);
            break;
          case YML:
            // using outputStream directly instead of outputWriter this way the UTF-8 characters appears in unicode escaped form
            YmlManager.dumpYml(outputStream, sortedLocalProperties, sourceCharset);
            break;
          default:
            throw new GitCommitIdExecutionException("Not implemented:" + propertiesOutputFormat);
        }
      }
    } catch (final IOException ex) {
      throw new GitCommitIdExecutionException(
        String.format("Failed to write %s file [%s] (for project %s)...",
          propertiesOutputFormat.name().toLowerCase(), gitPropsFile.getAbsolutePath(), projectName));
    }
  }
}
