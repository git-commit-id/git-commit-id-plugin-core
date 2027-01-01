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

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Properties;
import java.util.stream.Stream;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import pl.project13.core.git.GitDescribeConfig;

/**
 * Covers {@code git.closest.tag.message.full} and {@code git.closest.tag.message.short}, see
 * https://github.com/git-commit-id/git-commit-id-plugin-core/issues/109.
 */
@ExtendWith(JGitFileStoreExtension.class)
public class ClosestTagMessageTest {
  private static final PersonIdent IDENT = new PersonIdent("Test", "test@example.com");

  @TempDir
  public Path folder;

  private Git git;

  /** Runs a test with the native git executable as well as with jgit. */
  static Stream<Boolean> useNativeGit() {
    return Stream.of(true, false);
  }

  static Stream<Arguments> useNativeGitWithSignatureType() {
    return useNativeGit().flatMap(useNativeGit ->
        Stream.of("PGP SIGNATURE", "SSH SIGNATURE", "SIGNED MESSAGE")
            .map(signatureType -> Arguments.of(useNativeGit, signatureType)));
  }

  @BeforeEach
  public void setUp() throws Exception {
    git = Git.init().setDirectory(folder.toFile()).call();
    // jgit fails to parse gpg.format=ssh from the global git config, even when not signing
    git.getRepository().getConfig().setString("gpg", null, "format", "openpgp");
  }

  @AfterEach
  public void tearDown() {
    git.close();
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldUseMessageOfAnnotatedTag(boolean useNativeGit) throws Exception {
    // given an annotated tag whose subject spans two lines, one commit behind HEAD
    commit("tagged commit");
    tag("v1.0", "Release 1.0\nwith ümlauts\n\n- first change\n\n- second change\n");
    commit("commit after the tag");

    // when
    Properties properties = runPlugin(useNativeGit, new GitDescribeConfig());

    // then
    assertThat(properties.getProperty("git.closest.tag.name")).isEqualTo("v1.0");
    assertMessages(properties,
        "Release 1.0\nwith ümlauts\n\n- first change\n\n- second change",
        "Release 1.0 with ümlauts");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldUseCommitMessageForLightweightTag(boolean useNativeGit) throws Exception {
    // given a lightweight tag, which has no message on its own
    commit("tagged commit\n\nbody of the tagged commit");
    git.tag().setName("lightweight").setAnnotated(false).call();
    commit("commit after the tag");
    GitDescribeConfig gitDescribe = new GitDescribeConfig();
    gitDescribe.setTags(true);

    // when
    Properties properties = runPlugin(useNativeGit, gitDescribe);

    // then the message of the tagged commit is used, and not the one of HEAD
    assertThat(properties.getProperty("git.closest.tag.name")).isEqualTo("lightweight");
    assertMessages(properties, "tagged commit\n\nbody of the tagged commit", "tagged commit");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldUseMessageOfTheTagSelectedByGitDescribe(boolean useNativeGit)
      throws Exception {
    // given
    commit("first commit");
    tag("release/1.0", "the release");
    commit("second commit");
    tag("nightly", "a nightly build");
    GitDescribeConfig gitDescribe = new GitDescribeConfig();
    gitDescribe.setMatch("release/*");

    // when
    Properties properties = runPlugin(useNativeGit, gitDescribe);

    // then
    assertThat(properties.getProperty("git.closest.tag.name")).isEqualTo("release/1.0");
    assertMessages(properties, "the release", "the release");
  }

  @ParameterizedTest
  @MethodSource("useNativeGitWithSignatureType")
  public void shouldNotIncludeSignatureOfSignedTag(boolean useNativeGit, String signatureType)
      throws Exception {
    // given
    RevCommit commit = commit("tagged commit");
    insertSignedTag(commit, "v1.0", "signed release\n\nbody of the tag\n", signatureType);

    // when
    Properties properties = runPlugin(useNativeGit, new GitDescribeConfig());

    // then
    assertThat(properties.getProperty("git.closest.tag.name")).isEqualTo("v1.0");
    assertMessages(properties, "signed release\n\nbody of the tag", "signed release");
  }

  @ParameterizedTest
  @MethodSource("useNativeGitWithSignatureType")
  public void shouldNotIncludeSignatureRightAfterTheSubject(
      boolean useNativeGit, String signatureType) throws Exception {
    // given a tag as created by `git tag -s -m "signed release"`, without an empty line in between
    RevCommit commit = commit("tagged commit");
    insertSignedTag(commit, "v1.0", "signed release\n", signatureType);

    // when
    Properties properties = runPlugin(useNativeGit, new GitDescribeConfig());

    // then
    assertMessages(properties, "signed release", "signed release");
  }

  @ParameterizedTest
  @MethodSource("useNativeGit")
  public void shouldBeEmptyWithoutAnyTag(boolean useNativeGit) throws Exception {
    // given
    commit("a commit without any tag");

    // when
    Properties properties = runPlugin(useNativeGit, new GitDescribeConfig());

    // then
    assertMessages(properties, "", "");
  }

  private RevCommit commit(String message) throws Exception {
    return git.commit().setMessage(message).setAllowEmpty(true).setSign(false)
        .setAuthor(IDENT).setCommitter(IDENT).call();
  }

  private void tag(String name, String message) throws Exception {
    git.tag().setName(name).setMessage(message).setAnnotated(true).setSigned(false)
        .setTagger(IDENT).call();
  }

  /** Writes the tag object by hand, since signing it for real would require a key. */
  private void insertSignedTag(
      RevCommit commit, String name, String message, String signatureType) throws Exception {
    String tag = "object " + commit.getName() + "\n"
        + "type commit\n"
        + "tag " + name + "\n"
        + "tagger " + IDENT.toExternalString() + "\n\n"
        + message
        + "-----BEGIN " + signatureType + "-----\n\nZHVtbXk=\n"
        + "-----END " + signatureType + "-----\n";
    Repository repository = git.getRepository();
    try (ObjectInserter inserter = repository.newObjectInserter()) {
      ObjectId tagId =
          inserter.insert(Constants.OBJ_TAG, tag.getBytes(StandardCharsets.UTF_8));
      inserter.flush();
      RefUpdate refUpdate = repository.updateRef(Constants.R_TAGS + name);
      refUpdate.setNewObjectId(tagId);
      assertThat(refUpdate.update()).isEqualTo(RefUpdate.Result.NEW);
    }
  }

  private Properties runPlugin(boolean useNativeGit, GitDescribeConfig gitDescribe)
      throws Exception {
    GitCommitIdPlugin.Callback cb = new GitCommitIdTestCallback()
        .setDotGitDirectory(new File(folder.toFile(), ".git"))
        .setUseNativeGit(useNativeGit)
        .setGitDescribeConfig(gitDescribe)
        .build();
    Properties properties = new Properties();
    GitCommitIdPlugin.runPlugin(cb, properties);
    return properties;
  }

  private void assertMessages(Properties properties, String full, String shortMessage) {
    assertThat(properties.getProperty("git.closest.tag.message.full")).isEqualTo(full);
    assertThat(properties.getProperty("git.closest.tag.message.short")).isEqualTo(shortMessage);
  }
}
