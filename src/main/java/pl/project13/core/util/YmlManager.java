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
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import pl.project13.core.CannotReadFileException;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/** Reads and writes properties as YAML. */
public class YmlManager {
  /** Creates a new instance. Not needed, since all methods are static. */
  public YmlManager() {
  }

  /**
   * Writes the properties as YAML.
   *
   * @param outputStream the stream to write to, which gets closed
   * @param sortedLocalProperties the properties to write
   * @param sourceCharset the encoding to use
   * @throws IOException the properties could not be written
   */
  protected static void dumpYml(OutputStream outputStream, OrderedProperties sortedLocalProperties, Charset sourceCharset) throws IOException {
    try (Writer outputWriter = new OutputStreamWriter(outputStream, sourceCharset)) {
      DumperOptions dumperOptions = new DumperOptions();
      dumperOptions.setAllowUnicode(true);
      dumperOptions.setAllowReadOnlyProperties(true);
      dumperOptions.setPrettyFlow(true);
      // dumperOptions.setCanonical(true);
      dumperOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.AUTO);

      Yaml yaml = new Yaml(dumperOptions);

      Map<String, Object> dataMap = new HashMap<>();
      for (Map.Entry<String, String> e: sortedLocalProperties.entrySet()) {
        dataMap.put(e.getKey(), e.getValue());
      }
      yaml.dump(dataMap, outputWriter);
    }
  }

  /**
   * Reads the properties from a YAML file.
   *
   * @param xmlFile the file to read
   * @param sourceCharset the encoding of the file
   * @return the properties of the file
   * @throws CannotReadFileException the file could not be read or has a different format
   */
  protected static Properties readYmlProperties(@NonNull File xmlFile, Charset sourceCharset) throws CannotReadFileException {
    Properties retVal = new Properties();

    try (FileInputStream fis = new FileInputStream(xmlFile)) {
      try (InputStreamReader reader = new InputStreamReader(fis, sourceCharset)) {
        LoaderOptions loaderOptions = new LoaderOptions();
        loaderOptions.setAllowDuplicateKeys(false);
        loaderOptions.setAllowRecursiveKeys(false);
        loaderOptions.setProcessComments(false);
        Yaml yaml = new Yaml(loaderOptions);
        Map<String, Object> data = yaml.load(reader);
        for (Map.Entry<String, Object> e : data.entrySet()) {
          retVal.put(e.getKey(), e.getValue());
        }
      }
    } catch (ClassCastException e) {
      // We are likely trying to read a properties that that was not encoded with yml-syntax
      throw new CannotReadFileException(e);
    } catch (IOException e) {
      throw new CannotReadFileException(e);
    }
    return retVal;
  }
}
