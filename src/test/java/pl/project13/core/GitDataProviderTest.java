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

import org.junit.jupiter.api.Test;
import pl.project13.core.log.LogInterface;

import java.util.Collections;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

public class GitDataProviderTest  {
  @Test
  public void loadShortDescribe() throws GitCommitIdExecutionException {
    assertShortDescribe("1.0.2-12-g19471", "1.0.2-12");
    assertShortDescribe("v1.0.0-0-gde4db35917", "v1.0.0-0");
    assertShortDescribe("1.0.2-12-g19471-DEV", "1.0.2-12-DEV");
    assertShortDescribe("V-1.0.2-12-g19471-DEV", "V-1.0.2-12-DEV");

    assertShortDescribe(null, null);
    assertShortDescribe("12.4.0-1432", "12.4.0-1432");
    assertShortDescribe("12.6.0", "12.6.0");
    assertShortDescribe("", "");
  }

  @Test
  public void shouldNotSearchClosestTagWhenAllClosestTagPropertiesAreExcluded() throws GitCommitIdExecutionException {
    TestGitDataProvider gitDataProvider = loadGitDataWithout("closest\\.tag\\..*");

    verify(gitDataProvider, never()).getClosestTagName();
    verify(gitDataProvider, never()).getClosestTagCommitCount();
    verify(gitDataProvider, never()).getTagMessageFull(any());
    verify(gitDataProvider, never()).getTagMessageShort(any());
  }

  @Test
  public void shouldSearchClosestTagOnlyOnceForTheMessagesWhenTheNameIsExcluded() throws GitCommitIdExecutionException {
    TestGitDataProvider gitDataProvider = loadGitDataWithout("closest\\.tag\\.name");

    // the messages can't be read without knowing the tag
    verify(gitDataProvider, times(1)).getClosestTagName();
    verify(gitDataProvider).getTagMessageFull("v1.0");
    verify(gitDataProvider).getTagMessageShort("v1.0");
  }

  private TestGitDataProvider loadGitDataWithout(String excludedProperties) throws GitCommitIdExecutionException {
    TestGitDataProvider gitDataProvider = spy(TestGitDataProvider.class);
    doReturn("v1.0").when(gitDataProvider).getClosestTagName();
    doReturn(AheadBehind.NO_REMOTE).when(gitDataProvider).getAheadBehind();
    gitDataProvider.setAbbrevLength(7);
    gitDataProvider.setCommitIdGenerationMode(CommitIdGenerationMode.FULL);
    gitDataProvider.setExcludeProperties(Collections.singletonList(excludedProperties));

    gitDataProvider.loadGitData("HEAD", Collections.emptyMap(), new Properties());
    return gitDataProvider;
  }

  private void assertShortDescribe(String commitDescribe, String expectedShortDescribe) throws GitCommitIdExecutionException {
    Properties prop = new Properties();
    if (commitDescribe != null) {
      prop.put(GitCommitPropertyConstant.COMMIT_DESCRIBE, commitDescribe);
    }

    TestGitDataProvider gitDataProvider = spy(TestGitDataProvider.class);
    gitDataProvider.loadShortDescribe(prop);
    assertThat(prop.getProperty(GitCommitPropertyConstant.COMMIT_SHORT_DESCRIBE)).isEqualTo(expectedShortDescribe);
  }

  private abstract static class TestGitDataProvider extends GitDataProvider {
    TestGitDataProvider() {
      super(mock(LogInterface.class));
      setPrefixDot("");
    }
  }
}
