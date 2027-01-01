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

/**
 * Reads information from a git repository. Unless stated otherwise all methods refer to the commit
 * the plugin was configured to evaluate, which is {@code HEAD} by default.
 */
public interface GitProvider {
  /**
   * Prepares the access to the repository. Needs to be called before any other method.
   *
   * @throws GitCommitIdExecutionException the repository could not be opened
   */
  void init() throws GitCommitIdExecutionException;

  /**
   * Obtains the configured git user name ({@code user.name}) of whoever runs the build.
   *
   * @return the name, or an empty string if it is not configured
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getBuildAuthorName() throws GitCommitIdExecutionException;

  /**
   * Obtains the configured git email ({@code user.email}) of whoever runs the build.
   *
   * @return the email, or an empty string if it is not configured
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getBuildAuthorEmail() throws GitCommitIdExecutionException;

  /**
   * Prepares everything that is needed to read the details of the evaluated commit. Needs to be
   * called after {@link #init()} and before any method that provides information about a commit.
   *
   * @throws GitCommitIdExecutionException the evaluated commit could not be found
   */
  void prepareGitToExtractMoreDetailedRepoInformation() throws GitCommitIdExecutionException;

  /**
   * Obtains the name of the current branch, see {@link GitCommitPropertyConstant#BRANCH}.
   *
   * @return the name of the branch, or the commit id for a detached {@code HEAD}
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getBranchName() throws GitCommitIdExecutionException;

  /**
   * Describes the commit with the help of the closest tag, like {@code git describe} does.
   *
   * @return the description, see {@link GitCommitPropertyConstant#COMMIT_DESCRIBE}
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getGitDescribe() throws GitCommitIdExecutionException;

  /**
   * Obtains the full SHA-1 hash of the commit.
   *
   * @return the commit id
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitId() throws GitCommitIdExecutionException;

  /**
   * Obtains the abbreviated hash of the commit.
   *
   * @return the abbreviated commit id
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getAbbrevCommitId() throws GitCommitIdExecutionException;

  /**
   * Obtains the full SHA-1 hash of the tree the commit points to.
   *
   * @return the tree id
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitTreeIdFull() throws GitCommitIdExecutionException;

  /**
   * Checks if the working tree contains uncommitted changes.
   *
   * @return {@code true} if there are uncommitted changes
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  boolean isDirty() throws GitCommitIdExecutionException;

  /**
   * Obtains the name of the author of the commit.
   *
   * @return the name of the author
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitAuthorName() throws GitCommitIdExecutionException;

  /**
   * Obtains the email of the author of the commit.
   *
   * @return the email of the author
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitAuthorEmail() throws GitCommitIdExecutionException;

  /**
   * Obtains the time when the commit was originally created by its author.
   *
   * @return the time in the configured date format and time zone
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitAuthorTime() throws GitCommitIdExecutionException;

  /**
   * Obtains the time when the commit was originally created by its author as a number.
   *
   * @return the same point in time as {@link #getCommitAuthorTime()}, in milliseconds since the epoch
   * @throws GitCommitIdExecutionException the time could not be determined
   */
  long getCommitAuthorTimeLong() throws GitCommitIdExecutionException;

  /**
   * Obtains the time when the commit was last applied, e.g. by an amend or a rebase.
   *
   * @return the time in the configured date format and time zone
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitCommitterTime() throws GitCommitIdExecutionException;

  /**
   * Obtains the time when the commit was last applied as a number.
   *
   * @return the same point in time as {@link #getCommitCommitterTime()}, in milliseconds since the epoch
   * @throws GitCommitIdExecutionException the time could not be determined
   */
  long getCommitCommitterTimeLong() throws GitCommitIdExecutionException;

  /**
   * Obtains the full message of the commit.
   *
   * @return the message
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitMessageFull() throws GitCommitIdExecutionException;

  /**
   * Obtains the subject of the message of the commit.
   *
   * @return the subject
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitMessageShort() throws GitCommitIdExecutionException;

  /**
   * Obtains the time of the commit, which is the same as {@link #getCommitCommitterTime()}.
   *
   * @return the time in the configured date format and time zone
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getCommitTime() throws GitCommitIdExecutionException;

  /**
   * Obtains the time of the commit as a number.
   *
   * @return the same point in time as {@link #getCommitTime()}, in milliseconds since the epoch
   * @throws GitCommitIdExecutionException the time could not be determined
   */
  long getCommitTimeLong() throws GitCommitIdExecutionException;

  /**
   * Obtains the URL of the remote repository. A password that is part of the URL gets removed.
   *
   * @return the URL, or {@code null} if there is no remote
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getRemoteOriginUrl() throws GitCommitIdExecutionException;

  /**
   * Obtains the names of all tags that contain the commit.
   *
   * @return a comma separated list, which is empty if there are no such tags
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getTags() throws GitCommitIdExecutionException;

  /**
   * Obtains the names of all tags that point at the commit.
   *
   * @return a comma separated list, which is empty if there are no such tags
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getTag() throws GitCommitIdExecutionException;

  /**
   * Obtains the name of the closest tag that is reachable from the commit.
   *
   * @return the name of the tag, or an empty string if there is no such tag
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getClosestTagName() throws GitCommitIdExecutionException;

  /**
   * Obtains the number of commits since the closest tag.
   *
   * @return the number of commits, or an empty string if there is no such tag
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getClosestTagCommitCount() throws GitCommitIdExecutionException;

  /**
   * Obtains the full message of the given tag, without the signature of a signed tag.
   *
   * @param tagName the short name of the tag (e.g. {@code v1.0.0})
   * @return the message of an annotated tag, the message of the tagged commit for a lightweight
   *         tag, or an empty string if there is no such tag
   * @throws GitCommitIdExecutionException the message could not be read
   */
  String getTagMessageFull(String tagName) throws GitCommitIdExecutionException;

  /**
   * Obtains the subject (the first paragraph, on a single line) of the message of the given tag.
   *
   * @param tagName the short name of the tag (e.g. {@code v1.0.0})
   * @return the subject of the message that {@link #getTagMessageFull(String)} returns
   * @throws GitCommitIdExecutionException the message could not be read
   */
  String getTagMessageShort(String tagName) throws GitCommitIdExecutionException;

  /**
   * Obtains the number of commits that are reachable from the commit, including itself.
   *
   * @return the number of commits
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  String getTotalCommitCount() throws GitCommitIdExecutionException;

  /**
   * Releases all resources. Needs to be called after the last access to the repository.
   *
   * @throws GitCommitIdExecutionException the resources could not be released
   */
  void finalCleanUp() throws GitCommitIdExecutionException;

  /**
   * Compares the current branch with its upstream branch, which gets updated with a fetch first,
   * unless offline.
   *
   * @return the number of commits the branches differ, or {@link AheadBehind#NO_REMOTE} if there is
   *     no upstream branch
   * @throws GitCommitIdExecutionException the value could not be determined
   */
  AheadBehind getAheadBehind() throws GitCommitIdExecutionException;

  /**
   * Checks if the commit is part of any branch of a remote repository, as far as the remote-tracking
   * branches ({@code refs/remotes}) know. They get updated with a fetch first, unless offline.
   *
   * @return {@code true} if at least one remote-tracking branch contains the commit
   * @throws GitCommitIdExecutionException the remote-tracking branches could not be read
   */
  boolean isCommitPushed() throws GitCommitIdExecutionException;

}
