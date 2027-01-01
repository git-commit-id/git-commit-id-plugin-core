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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import pl.project13.core.log.DummyLogInterface;
import pl.project13.core.util.GenericFileManager;

/**
 * Covers the {@code git.*.timeLong} properties, see
 * https://github.com/git-commit-id/git-commit-id-plugin-core/issues/60.
 */
@ExtendWith(JGitFileStoreExtension.class)
public class TimeLongPropertiesTest {
  private static final Date BUILD_DATE = new Date(1697817924644L);
  private static final String COMMITTER_TIME =
      String.valueOf(Instant.parse("2014-09-19T15:23:04Z").toEpochMilli());
  private static final String AUTHOR_TIME =
      String.valueOf(Instant.parse("2012-07-04T13:54:01Z").toEpochMilli());

  @TempDir
  public Path folder;

  private File dotGitDirectory;

  @BeforeEach
  public void setUp() throws Exception {
    dotGitDirectory = folder.resolve(".git").toFile();
    FileUtils.copyDirectory(
        AvailableGitTestRepo.COMMITTER_DIFFERENT_FROM_AUTHOR.getDir().getAbsoluteFile(),
        dotGitDirectory);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  public void shouldExposeTimesInMilliseconds(boolean useNativeGit) throws Exception {
    Properties properties = run(callback(useNativeGit)
        // neither the format nor the time zone may have an influence
        .setDateFormat("yyyy")
        .setDateFormatTimeZone("America/Los_Angeles"));

    assertThat(properties)
        .containsEntry("git.build.timeLong", "1697817924644")
        .containsEntry("git.commit.timeLong", COMMITTER_TIME)
        .containsEntry("git.commit.committer.timeLong", COMMITTER_TIME)
        .containsEntry("git.commit.author.timeLong", AUTHOR_TIME)
        // the formatted properties are still available
        .containsEntry("git.build.time", "2023")
        .containsEntry("git.commit.time", "2014")
        .containsEntry("git.commit.committer.time", "2014")
        .containsEntry("git.commit.author.time", "2012");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  public void shouldHonorExcludeProperties(boolean useNativeGit) throws Exception {
    Properties properties = run(callback(useNativeGit)
        .setExcludeProperties(List.of("^git.build.timeLong$", "^git.commit.author.timeLong$")));

    assertThat(properties)
        .containsKeys("git.build.time", "git.commit.author.time", "git.commit.timeLong")
        .doesNotContainKeys("git.build.timeLong", "git.commit.author.timeLong");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  public void shouldHonorIncludeOnlyProperties(boolean useNativeGit) throws Exception {
    Properties properties = run(callback(useNativeGit)
        .setIncludeOnlyProperties(Collections.singletonList("^git.commit.timeLong$")));

    assertThat(properties).containsOnlyKeys("git.commit.timeLong");
  }

  @Test
  public void shouldRunNativeGitOnlyOncePerTimeAndEvaluatedCommit() throws Exception {
    List<String> commands = new ArrayList<>();
    NativeGitProvider provider =
        NativeGitProvider.on(dotGitDirectory, 30_000, new DummyLogInterface());
    NativeGitProvider.ProcessRunner runner = mock(NativeGitProvider.ProcessRunner.class);
    when(runner.run(any(), anyLong(), anyString())).thenAnswer(invocation -> {
      String command = invocation.getArgument(2);
      commands.add(command);
      return command.contains("first") ? "1" : "2";
    });
    provider.setRunner(runner);
    provider
        .setPrefixDot("git.")
        .setAbbrevLength(7)
        .setDateFormat("yyyy")
        .setCommitIdGenerationMode(CommitIdGenerationMode.FULL)
        .setIncludeOnlyProperties(Collections.singletonList("^git.commit.*time(Long)?$"));

    Properties first = new Properties();
    provider.loadGitData("first", Collections.emptyMap(), first);
    assertThat(first).hasSize(6).containsEntry("git.commit.timeLong", "1000");
    assertThat(commands).hasSize(2);

    Properties second = new Properties();
    provider.loadGitData("second", Collections.emptyMap(), second);
    assertThat(second).hasSize(6).containsEntry("git.commit.timeLong", "2000");
    assertThat(commands).hasSize(4);
  }

  @Test
  public void shouldUseTheSameBuildTimeForBothProperties() throws Exception {
    String dateFormat = "yyyy-MM-dd'T'HH:mm:ss.SSSZ";
    long before = System.currentTimeMillis();
    Properties properties = run(callback(false)
        .setDateFormat(dateFormat)
        .setReproducibleBuildOutputTimestamp(null));
    long after = System.currentTimeMillis();

    long buildTime = Long.parseLong(properties.getProperty("git.build.timeLong"));
    assertThat(buildTime).isBetween(before, after);
    assertThat(new SimpleDateFormat(dateFormat).parse(properties.getProperty("git.build.time")))
        .hasTime(buildTime);
  }

  @ParameterizedTest
  @EnumSource(CommitIdPropertiesOutputFormat.class)
  public void shouldOnlyUpdateTheFileWhenMoreThanTheBuildTimeChanged(
      CommitIdPropertiesOutputFormat format) throws Exception {
    File file = folder.resolve("git-properties-file").toFile();
    GitCommitIdTestCallback callback = callback(false)
        .setIncludeOnlyProperties(Collections.singletonList("^git.build.time.*$"))
        .setExcludeProperties(Collections.singletonList("^git.build.timeLong$"))
        .setShouldGenerateGitPropertiesFile(true)
        .setPropertiesOutputFormat(format)
        .setGenerateGitPropertiesFilename(file);
    run(callback);
    assertThat(GenericFileManager.readPropertiesAsUtf8(format, file))
        .containsOnlyKeys("git.build.time");

    // an additional property has to update the file
    run(callback.setExcludeProperties(Collections.emptyList()));
    assertThat(GenericFileManager.readPropertiesAsUtf8(format, file))
        .containsEntry("git.build.timeLong", "1697817924644");

    // a new build time alone does not
    run(callback.setReproducibleBuildOutputTimestamp(new Date(BUILD_DATE.getTime() + 60_000)));
    assertThat(GenericFileManager.readPropertiesAsUtf8(format, file))
        .containsEntry("git.build.timeLong", "1697817924644");

    // a removed property has to update the file again
    run(callback.setExcludeProperties(Collections.singletonList("^git.build.timeLong$")));
    assertThat(GenericFileManager.readPropertiesAsUtf8(format, file))
        .containsOnlyKeys("git.build.time");
  }

  private GitCommitIdTestCallback callback(boolean useNativeGit) {
    return new GitCommitIdTestCallback()
        .setDotGitDirectory(dotGitDirectory)
        .setUseNativeGit(useNativeGit)
        .setReproducibleBuildOutputTimestamp(BUILD_DATE);
  }

  private static Properties run(GitCommitIdTestCallback callback) throws Exception {
    Properties properties = new Properties();
    GitCommitIdPlugin.runPlugin(callback.build(), properties);
    return properties;
  }
}
