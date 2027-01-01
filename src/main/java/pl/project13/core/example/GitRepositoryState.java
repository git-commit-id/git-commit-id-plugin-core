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

package pl.project13.core.example;

import org.jspecify.annotations.NonNull;

import java.util.Set;

/**
 * A spring controlled bean that will be injected
 * with properties about the repository state at build time.
 * This information is supplied by my plugin - <b>git-commit-id-plugin-core</b>
 *
 * @since 1.0
 */
public class GitRepositoryState {
  String branch;                  // =${git.branch}
  String commitId;                // =${git.commit.id}
  String commitIdAbbrev;          // =${git.commit.id.abbrev}
  String commitTreeIdFull;        // =${git.commit.tree.id.full}
  String buildUserName;           // =${git.build.user.name}
  String buildUserEmail;          // =${git.build.user.email}
  String buildTime;               // =${git.build.time}
  String commitUserName;          // =${git.commit.user.name}
  String commitUserEmail;         // =${git.commit.user.email}
  String commitMessageFull;       // =${git.commit.message.full}
  String commitMessageShort;      // =${git.commit.message.short}
  String commitTime;              // =${git.commit.time}
  Set<String> tags;              // =${git.tags}

  String mavenProjectVersion;     // =${maven.project.version}

  /** Creates an instance without any values. */
  public GitRepositoryState() {
  }

  /**
   * Returns the name of the branch (<code>${git.branch}</code>).
   *
   * @return the name of the branch
   */
  public String getBranch() {
    return branch;
  }

  /**
   * Sets the name of the branch (<code>${git.branch}</code>).
   *
   * @param branch the name of the branch
   */
  public void setBranch(String branch) {
    this.branch = branch;
  }

  /**
   * Returns the commit id (<code>${git.commit.id}</code>).
   *
   * @return the commit id
   */
  public String getCommitId() {
    return commitId;
  }

  /**
   * Sets the commit id (<code>${git.commit.id}</code>).
   *
   * @param commitId the commit id
   */
  public void setCommitId(String commitId) {
    this.commitId = commitId;
  }

  /**
   * Sets the abbreviated commit id (<code>${git.commit.id.abbrev}</code>).
   *
   * @param commitIdAbbrev the abbreviated commit id
   */
  public void setCommitIdAbbrev(String commitIdAbbrev) {
    this.commitIdAbbrev = commitIdAbbrev;
  }

  /**
   * Returns the abbreviated commit id (<code>${git.commit.id.abbrev}</code>).
   *
   * @return the abbreviated commit id
   */
  public String getCommitIdAbbrev() {
    return commitIdAbbrev;
  }

  /**
   * Sets the tree id of the commit (<code>${git.commit.tree.id.full}</code>).
   *
   * @param commitTreeIdFull the tree id of the commit
   */
  public void setCommitTreeIdFull(String commitTreeIdFull) {
    this.commitTreeIdFull = commitTreeIdFull;
  }

  /**
   * Returns the tree id of the commit (<code>${git.commit.tree.id.full}</code>).
   *
   * @return the tree id of the commit
   */
  public String getCommitTreeIdFull() {
    return commitTreeIdFull;
  }

  /**
   * Returns the name of the git user who ran the build (<code>${git.build.user.name}</code>).
   *
   * @return the name of the git user who ran the build
   */
  public String getBuildUserName() {
    return buildUserName;
  }

  /**
   * Sets the name of the git user who ran the build (<code>${git.build.user.name}</code>).
   *
   * @param buildUserName the name of the git user who ran the build
   */
  public void setBuildUserName(String buildUserName) {
    this.buildUserName = buildUserName;
  }

  /**
   * Returns the email of the git user who ran the build (<code>${git.build.user.email}</code>).
   *
   * @return the email of the git user who ran the build
   */
  public String getBuildUserEmail() {
    return buildUserEmail;
  }

  /**
   * Sets the email of the git user who ran the build (<code>${git.build.user.email}</code>).
   *
   * @param buildUserEmail the email of the git user who ran the build
   */
  public void setBuildUserEmail(String buildUserEmail) {
    this.buildUserEmail = buildUserEmail;
  }

  /**
   * Returns the name of the author of the commit (<code>${git.commit.user.name}</code>).
   *
   * @return the name of the author of the commit
   */
  public String getCommitUserName() {
    return commitUserName;
  }

  /**
   * Sets the name of the author of the commit (<code>${git.commit.user.name}</code>).
   *
   * @param commitUserName the name of the author of the commit
   */
  public void setCommitUserName(String commitUserName) {
    this.commitUserName = commitUserName;
  }

  /**
   * Returns the email of the author of the commit (<code>${git.commit.user.email}</code>).
   *
   * @return the email of the author of the commit
   */
  public String getCommitUserEmail() {
    return commitUserEmail;
  }

  /**
   * Sets the email of the author of the commit (<code>${git.commit.user.email}</code>).
   *
   * @param commitUserEmail the email of the author of the commit
   */
  public void setCommitUserEmail(String commitUserEmail) {
    this.commitUserEmail = commitUserEmail;
  }

  /**
   * Returns the full commit message (<code>${git.commit.message.full}</code>).
   *
   * @return the full commit message
   */
  public String getCommitMessageFull() {
    return commitMessageFull;
  }

  /**
   * Sets the full commit message (<code>${git.commit.message.full}</code>).
   *
   * @param commitMessageFull the full commit message
   */
  public void setCommitMessageFull(String commitMessageFull) {
    this.commitMessageFull = commitMessageFull;
  }

  /**
   * Returns the subject of the commit message (<code>${git.commit.message.short}</code>).
   *
   * @return the subject of the commit message
   */
  public String getCommitMessageShort() {
    return commitMessageShort;
  }

  /**
   * Sets the subject of the commit message (<code>${git.commit.message.short}</code>).
   *
   * @param commitMessageShort the subject of the commit message
   */
  public void setCommitMessageShort(String commitMessageShort) {
    this.commitMessageShort = commitMessageShort;
  }

  /**
   * Returns the formatted time of the commit (<code>${git.commit.time}</code>).
   *
   * @return the formatted time of the commit
   */
  public String getCommitTime() {
    return commitTime;
  }

  /**
   * Sets the formatted time of the commit (<code>${git.commit.time}</code>).
   *
   * @param commitTime the formatted time of the commit
   */
  public void setCommitTime(String commitTime) {
    this.commitTime = commitTime;
  }

  /**
   * Returns the formatted time of the build (<code>${git.build.time}</code>).
   *
   * @return the formatted time of the build
   */
  public String getBuildTime() {
    return buildTime;
  }

  /**
   * Sets the formatted time of the build (<code>${git.build.time}</code>).
   *
   * @param buildTime the formatted time of the build
   */
  public void setBuildTime(String buildTime) {
    this.buildTime = buildTime;
  }

  /**
   * Returns the version of the Maven project (<code>${maven.project.version}</code>).
   *
   * @return the version of the Maven project
   */
  public String getMavenProjectVersion() {
    return mavenProjectVersion;
  }

  /**
   * Sets the version of the Maven project (<code>${maven.project.version}</code>).
   *
   * @param mavenProjectVersion the version of the Maven project
   */
  public void setMavenProjectVersion(String mavenProjectVersion) {
    this.mavenProjectVersion = mavenProjectVersion;
  }

  /**
   * Returns the tags that contain the commit (<code>${git.tags}</code>).
   *
   * @return the tags that contain the commit
   */
  public Set<String> getTags() {
    return tags;
  }

  /**
   * Sets the tags that contain the commit (<code>${git.tags}</code>).
   *
   * @param tags the tags that contain the commit
   */
  public void setTags(Set<String> tags) {
    this.tags = tags;
  }

  /**
   * If you need it as json but don't have jackson installed etc
   *
   * @return the JSON representation of this resource
   */
  public String toJson() {
    StringBuilder sb = new StringBuilder("{");
    appendProperty(sb, "branch", branch);

    appendProperty(sb, "commitId", commitId);
    appendProperty(sb, "commitIdAbbrev", commitIdAbbrev);
    appendProperty(sb, "commitTime", commitTime);
    appendProperty(sb, "commitUserName", commitUserName);
    appendProperty(sb, "commitUserEmail", commitUserEmail);
    appendProperty(sb, "commitMessageShort", commitMessageShort);
    appendProperty(sb, "commitMessageFull", commitMessageFull);

    appendProperty(sb, "buildTime", buildTime);
    appendProperty(sb, "buildUserName", buildUserName);
    appendProperty(sb, "buildUserEmail", buildUserEmail);

    appendProperty(sb, "tags", String.join(",", tags));

    appendProperty(sb, "mavenProjectVersion", mavenProjectVersion);

    return sb.append("}").toString();
  }

  private void appendProperty(@NonNull StringBuilder sb, String label, String value) {
    sb.append(String.format("\"%s\": \"%s\",", label, value));
  }

}
