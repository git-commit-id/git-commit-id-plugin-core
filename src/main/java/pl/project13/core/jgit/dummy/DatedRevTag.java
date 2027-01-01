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

package pl.project13.core.jgit.dummy;

import org.eclipse.jgit.lib.AnyObjectId;
import org.eclipse.jgit.revwalk.RevTag;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** A tag with its date, which allows to sort multiple tags of the same commit. */
public class DatedRevTag {

  /** The id of the tag object, or of the commit for a lightweight tag. */
  public final AnyObjectId id;
  /** The name of the tag. */
  public final String tagName;
  /** The date of the tag, or a date in the distant past if it has none. */
  public final Instant date;

  /**
   * Creates an instance for an annotated tag.
   *
   * @param tag the tag
   */
  public DatedRevTag(RevTag tag) {
    this(tag.getId(), tag.getTagName(), tag.getTaggerIdent() != null
                    ? tag.getTaggerIdent().getWhen().toInstant()
                    : nowMinusYears(1900));
  }

  /**
   * Creates an instance for a lightweight tag, which has no date. It is considered to be older than
   * any annotated tag.
   *
   * @param id the id of the tagged commit
   * @param tagName the name of the tag
   */
  public DatedRevTag(AnyObjectId id, String tagName) {
    this(id, tagName, nowMinusYears(2000));
  }

  /**
   * Creates an instance with a given date.
   *
   * @param id the id of the tag object or commit
   * @param tagName the name of the tag
   * @param date the date of the tag
   */
  public DatedRevTag(AnyObjectId id, String tagName, Instant date) {
    this.id = id;
    this.tagName = tagName;
    this.date = date;
  }

  static Instant nowMinusYears(final int years) {
    // Instant does not support operations using > DAYS
    return Instant.now().minus(years * 365L, ChronoUnit.DAYS);
  }

  @Override
  public String toString() {
    return "DatedRevTag{" +
        "id=" + id.name() +
        ", tagName='" + tagName + '\'' +
        ", date=" + date +
        '}';
  }
}
