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

public interface GitProvider {
  void init() throws GitCommitIdExecutionException;

  String getBuildAuthorName() throws GitCommitIdExecutionException;

  String getBuildAuthorEmail() throws GitCommitIdExecutionException;

  void prepareGitToExtractMoreDetailedRepoInformation() throws GitCommitIdExecutionException;

  String getBranchName() throws GitCommitIdExecutionException;

  String getGitDescribe() throws GitCommitIdExecutionException;

  String getCommitId() throws GitCommitIdExecutionException;

  String getAbbrevCommitId() throws GitCommitIdExecutionException;

  String getCommitTreeIdFull() throws GitCommitIdExecutionException;

  boolean isDirty() throws GitCommitIdExecutionException;

  String getCommitAuthorName() throws GitCommitIdExecutionException;

  String getCommitAuthorEmail() throws GitCommitIdExecutionException;

  String getCommitAuthorTime() throws GitCommitIdExecutionException;

  /**
   * @return the same point in time as {@link #getCommitAuthorTime()}, in milliseconds since the epoch
   * @throws GitCommitIdExecutionException the time could not be determined
   */
  long getCommitAuthorTimeLong() throws GitCommitIdExecutionException;

  String getCommitCommitterTime() throws GitCommitIdExecutionException;

  /**
   * @return the same point in time as {@link #getCommitCommitterTime()}, in milliseconds since the epoch
   * @throws GitCommitIdExecutionException the time could not be determined
   */
  long getCommitCommitterTimeLong() throws GitCommitIdExecutionException;

  String getCommitMessageFull() throws GitCommitIdExecutionException;

  String getCommitMessageShort() throws GitCommitIdExecutionException;

  String getCommitTime() throws GitCommitIdExecutionException;

  /**
   * @return the same point in time as {@link #getCommitTime()}, in milliseconds since the epoch
   * @throws GitCommitIdExecutionException the time could not be determined
   */
  long getCommitTimeLong() throws GitCommitIdExecutionException;

  String getRemoteOriginUrl() throws GitCommitIdExecutionException;

  String getTags() throws GitCommitIdExecutionException;

  String getTag() throws GitCommitIdExecutionException;

  String getClosestTagName() throws GitCommitIdExecutionException;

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

  String getTotalCommitCount() throws GitCommitIdExecutionException;

  void finalCleanUp() throws GitCommitIdExecutionException;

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
