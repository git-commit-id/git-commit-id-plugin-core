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

package pl.project13.core.jgit;

import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.errors.IncorrectObjectTypeException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTag;
import org.eclipse.jgit.revwalk.RevWalk;

import org.jspecify.annotations.NonNull;
import pl.project13.core.jgit.dummy.DatedRevTag;

import pl.project13.core.GitDataProvider;
import pl.project13.core.git.GitDescribeConfig;
import pl.project13.core.log.LogInterface;
import pl.project13.core.util.Pair;

/** Helper methods to find tags and commits with JGit. */
public class JGitCommon {

  private final LogInterface log;

  /**
   * Creates a new instance.
   *
   * @param log the logger to use
   */
  public JGitCommon(LogInterface log) {
    this.log = log;
  }

  /**
   * Finds all tags that contain the given commit.
   *
   * @param repo the {@link Repository} to read from
   * @param objectId the id of the commit
   * @return the short names of the tags
   * @throws GitAPIException the tags could not be read
   */
  public Collection<String> getTags(Repository repo, final ObjectId objectId) throws GitAPIException {
    try (Git git = Git.wrap(repo)) {
      try (RevWalk walk = new RevWalk(repo)) {
        Collection<String> tags = getTags(git, objectId, walk);
        walk.dispose();
        return tags;
      }
    }
  }

  private Collection<String> getTags(final Git git, final ObjectId objectId, final RevWalk finalWalk) throws GitAPIException {
    return git.tagList().call()
            .stream()
            .filter(tagRef -> {
              try {
                final RevCommit tagCommit = finalWalk.parseCommit(tagRef.getObjectId());
                final RevCommit objectCommit = finalWalk.parseCommit(objectId);
                if (finalWalk.isMergedInto(objectCommit, tagCommit)) {
                  return true;
                }
              } catch (Exception ignored) {
                log.debug(String.format("Failed while getTags [%s] -- ", tagRef));
              }
              return false;
            })
            .map(tagRef -> trimFullTagName(tagRef.getName()))
            .collect(Collectors.toList());
  }

  /**
   * Finds all tags that directly reference the given object.
   *
   * @param repo the {@link Repository} to read from
   * @param objectId the id of the object
   * @return the short names of the tags
   * @throws GitAPIException the tags could not be read
   */
  public Collection<String> getTag(Repository repo, final ObjectId objectId) throws GitAPIException {
    try (Git git = Git.wrap(repo)) {
      Collection<String> tags = getTagsOnObjectId(git, objectId);
      return tags;
    }
  }

  private Collection<String> getTagsOnObjectId(final Git git, final ObjectId objectId) throws GitAPIException {
    return git.tagList().call()
            .stream()
            .filter(tagRef -> {
              try {
                if (objectId.name().equals(tagRef.getObjectId().name())) {
                  return true;
                }
              } catch (Exception ignored) {
                log.debug(String.format("Failed while getTagOnObjectId [%s] -- ", tagRef));
              }
              return false;
            })
            .map(tagRef -> trimFullTagName(tagRef.getName()))
            .collect(Collectors.toList());
  }

  /**
   * Finds the closest tag that is reachable from the given commit.
   *
   * @param evaluateOnCommit the commit to start from
   * @param repo the {@link Repository} to read from
   * @param gitDescribe defines which tags are considered. Only annotated tags are if it is {@code
   *     null}.
   * @return the short name of the tag
   * @throws IllegalStateException if no matching tag is reachable
   */
  public String getClosestTagName(@NonNull String evaluateOnCommit, @NonNull Repository repo, GitDescribeConfig gitDescribe) {
    // TODO: Why does some tests fail when it gets headCommit from JGitprovider?
    RevCommit headCommit = findEvalCommitObjectId(evaluateOnCommit, repo);
    Pair<RevCommit, String> pair = getClosestRevCommit(repo, headCommit, gitDescribe);
    return pair.second;
  }

  /**
   * Counts the commits between the given commit and the closest tag that is reachable from it.
   *
   * @param evaluateOnCommit the commit to start from
   * @param repo the {@link Repository} to read from
   * @param gitDescribe defines which tags are considered. Only annotated tags are if it is {@code
   *     null}.
   * @return the number of commits
   * @throws IllegalStateException if no matching tag is reachable
   */
  public String getClosestTagCommitCount(@NonNull String evaluateOnCommit, @NonNull Repository repo, GitDescribeConfig gitDescribe) {
    // TODO: Why does some tests fail when it gets headCommit from JGitprovider?
    RevCommit headCommit = findEvalCommitObjectId(evaluateOnCommit, repo);
    Pair<RevCommit, String> pair = getClosestRevCommit(repo, headCommit, gitDescribe);
    RevCommit revCommit = pair.first;
    int distance = distanceBetween(repo, headCommit, revCommit);
    return String.valueOf(distance);
  }

  private Pair<RevCommit, String> getClosestRevCommit(@NonNull Repository repo, RevCommit headCommit, GitDescribeConfig gitDescribe) {
    boolean includeLightweightTags = false;
    String matchPattern = ".*";
    if (gitDescribe != null) {
      includeLightweightTags = gitDescribe.getTags();
      if (!"*".equals(gitDescribe.getMatch())) {
        matchPattern = createMatchPattern(gitDescribe.getMatch());
      }
    }
    Map<ObjectId, List<String>> tagObjectIdToName = findTagObjectIds(repo, includeLightweightTags, matchPattern);
    if (tagObjectIdToName.containsKey(headCommit)) {
      String tagName = tagObjectIdToName.get(headCommit).iterator().next();
      return Pair.of(headCommit, tagName);
    }
    List<RevCommit> commits = findCommitsUntilSomeTag(repo, headCommit, tagObjectIdToName);
    if (commits.isEmpty()) {
      // e.g. in a shallow clone, where the tagged commits are not part of the fetched history
      throw new IllegalStateException(String.format(
          "None of the %d matching tags is reachable from commit [%s]. %s",
          tagObjectIdToName.size(), headCommit.getName(), GitDataProvider.NO_REACHABLE_TAG_HINT));
    }
    RevCommit revCommit = commits.get(0);
    String tagName = tagObjectIdToName.get(revCommit).iterator().next();

    return Pair.of(revCommit, tagName);
  }

  /**
   * Converts a glob pattern for the short name of a tag to a regular expression for its full name.
   *
   * @param pattern the glob pattern, which supports {@code *} and {@code ?}
   * @return the regular expression
   */
  protected String createMatchPattern(String pattern) {
    return "^refs/tags/\\Q" +
            pattern.replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q") +
            "\\E$";
  }

  /**
   * Finds all tagged commits.
   *
   * @param repo the {@link Repository} to read from
   * @param includeLightweightTags whether lightweight tags are considered as well
   * @param matchPattern regular expression the full name of the tag ({@code refs/tags/...}) has to
   *     match
   * @return the ids of the commits with the short names of their tags, newest tag first
   */
  protected Map<ObjectId, List<String>> findTagObjectIds(@NonNull Repository repo, boolean includeLightweightTags, String matchPattern) {
    Map<ObjectId, List<DatedRevTag>> commitIdsToTags = getCommitIdsToTags(repo, includeLightweightTags, matchPattern);
    Map<ObjectId, List<String>> commitIdsToTagNames = transformRevTagsMapToDateSortedTagNames(commitIdsToTags);
    log.debug(String.format("Created map: [%s]", commitIdsToTagNames));

    return commitIdsToTagNames;
  }

  /**
   * Resolves a revision to a commit.
   *
   * @param evaluateOnCommit the revision to resolve, e.g. {@code HEAD}
   * @param repo the {@link Repository} to read from
   * @return the commit
   * @throws RuntimeException if the commit could not be read
   */
  protected RevCommit findEvalCommitObjectId(@NonNull String evaluateOnCommit, @NonNull Repository repo) throws RuntimeException {
    try {
      ObjectId evalCommitId = repo.resolve(evaluateOnCommit);

      try (RevWalk walk = new RevWalk(repo)) {
        RevCommit evalCommit = walk.parseCommit(evalCommitId);
        walk.dispose();

        log.debug(String.format("evalCommit is [%s]", evalCommit.getName()));
        return evalCommit;
      }
    } catch (IOException ex) {
      throw new RuntimeException("Unable to obtain " + evaluateOnCommit + " commit!", ex);
    }
  }

  /**
   * Finds all tagged commits together with the details of their tags.
   *
   * @param repo the {@link Repository} to read from
   * @param includeLightweightTags whether lightweight tags are considered as well
   * @param matchPattern regular expression the full name of the tag ({@code refs/tags/...}) has to
   *     match
   * @return the ids of the commits with their tags, which is empty if the tags could not be read
   */
  protected Map<ObjectId, List<DatedRevTag>> getCommitIdsToTags(@NonNull Repository repo, boolean includeLightweightTags, String matchPattern) {
    Map<ObjectId, List<DatedRevTag>> commitIdsToTags = new HashMap<>();

    try (RevWalk walk = new RevWalk(repo)) {
      walk.markStart(walk.parseCommit(repo.resolve("HEAD")));

      List<Ref> tagRefs = Git.wrap(repo).tagList().call();
      Pattern regex = Pattern.compile(matchPattern);
      log.debug(String.format("Tag refs [%s]", tagRefs));

      for (Ref tagRef : tagRefs) {
        walk.reset();
        String name = tagRef.getName();
        if (!regex.matcher(name).matches()) {
          log.info(String.format("Skipping tagRef with name [%s] as it doesn't match [%s]", name, matchPattern));
          continue;
        }
        ObjectId resolvedCommitId = repo.resolve(name);

        // TODO that's a bit of a hack...
        try {
          final RevTag revTag = walk.parseTag(resolvedCommitId);
          ObjectId taggedCommitId = revTag.getObject().getId();
          log.debug(String.format("Resolved tag [%s] [%s], points at [%s] ", revTag.getTagName(), revTag.getTaggerIdent(), taggedCommitId));

          // sometimes a tag, may point to another tag, so we need to unpack it
          while (isTagId(taggedCommitId)) {
            taggedCommitId = walk.parseTag(taggedCommitId).getObject().getId();
          }

          if (commitIdsToTags.containsKey(taggedCommitId)) {
            commitIdsToTags.get(taggedCommitId).add(new DatedRevTag(revTag));
          } else {
            commitIdsToTags.put(taggedCommitId, new ArrayList<>(Collections.singletonList(new DatedRevTag(revTag))));
          }

        } catch (IncorrectObjectTypeException ex) {
          // it's an lightweight tag! (yeah, really)
          if (includeLightweightTags) {
            // --tags means "include lightweight tags"
            log.debug(String.format("Including lightweight tag [%s]", name));

            DatedRevTag datedRevTag = new DatedRevTag(resolvedCommitId, name);

            if (commitIdsToTags.containsKey(resolvedCommitId)) {
              commitIdsToTags.get(resolvedCommitId).add(datedRevTag);
            } else {
              commitIdsToTags.put(resolvedCommitId, new ArrayList<>(Collections.singletonList(datedRevTag)));
            }
          }
        } catch (Exception ignored) {
          log.info(String.format("Failed while parsing [%s] -- ", tagRef));
        }
      }

      for (Map.Entry<ObjectId, List<DatedRevTag>> entry : commitIdsToTags.entrySet()) {
        log.debug(String.format("key [%s], tags => [%s] ", entry.getKey(), entry.getValue()));
      }
      return commitIdsToTags;
    } catch (Exception e) {
      log.error("Unable to locate tags", e);
    }
    return Collections.emptyMap();
  }

  /** Checks if the given object id resolved to a tag object */
  private boolean isTagId(ObjectId objectId) {
    return objectId.toString().startsWith("tag ");
  }

  /**
   * Reduces the tags of every commit to their short names.
   *
   * @param commitIdsToTags the ids of the commits with their tags
   * @return the ids of the commits with the short names of their tags, newest tag first
   */
  protected HashMap<ObjectId, List<String>> transformRevTagsMapToDateSortedTagNames(Map<ObjectId, List<DatedRevTag>> commitIdsToTags) {
    HashMap<ObjectId, List<String>> commitIdsToTagNames = new HashMap<>();
    for (Map.Entry<ObjectId, List<DatedRevTag>> objectIdListEntry : commitIdsToTags.entrySet()) {
      List<String> tagNames = transformRevTagsMapEntryToDateSortedTagNames(objectIdListEntry);

      commitIdsToTagNames.put(objectIdListEntry.getKey(), tagNames);
    }
    return commitIdsToTagNames;
  }

  private List<String> transformRevTagsMapEntryToDateSortedTagNames(Map.Entry<ObjectId, List<DatedRevTag>> objectIdListEntry) {
    return objectIdListEntry.getValue()
            .stream()
            .sorted(datedRevTagComparator())
            .map(datedRevTag -> trimFullTagName(datedRevTag.tagName))
            .collect(Collectors.toList());
  }

  private Comparator<DatedRevTag> datedRevTagComparator() {
    return (revTag, revTag2) -> revTag2.date.compareTo(revTag.date);
  }

  // Visible for testing
  /**
   * Removes the prefix {@code refs/tags/} from the name of a tag.
   *
   * @param tagName the full name of the tag
   * @return the short name of the tag
   */
  protected String trimFullTagName(@NonNull String tagName) {
    return tagName.replaceFirst("refs/tags/", "");
  }

  /**
   * Walks through the history until the first tagged commit is found.
   *
   * @param repo the {@link Repository} to read from
   * @param head the commit to start from
   * @param tagObjectIdToName the ids of all tagged commits with the names of their tags
   * @return a list that only contains the tagged commit, or an empty list if none is reachable
   */
  public List<RevCommit> findCommitsUntilSomeTag(Repository repo, RevCommit head, @NonNull Map<ObjectId, List<String>> tagObjectIdToName) {
    try (RevWalk revWalk = new RevWalk(repo)) {
      revWalk.markStart(head);

      for (RevCommit commit : revWalk) {
        ObjectId objId = commit.getId();
        if (tagObjectIdToName.size() > 0) {
          List<String> maybeList = tagObjectIdToName.get(objId);
          if (maybeList != null && maybeList.get(0) != null) {
            return Collections.singletonList(commit);
          }
        }
      }

      return Collections.emptyList();
    } catch (Exception e) {
      throw new RuntimeException("Unable to find commits until some tag", e);
    }
  }

  /**
   * Calculates the distance (number of commits) between the given parent and child commits.
   * @param repo the {@link Repository} this command should interact with
   * @param child the child commit (starting point)
   * @param parent the parent commit (end point)
   * @return distance (number of commits) between the given commits
   * @see <a href="https://github.com/mdonoughe/jgit-describe/blob/master/src/org/mdonoughe/JGitDescribeTask.java">mdonoughe/jgit-describe/blob/master/src/org/mdonoughe/JGitDescribeTask.java</a>
   */
  protected int distanceBetween(@NonNull Repository repo, @NonNull RevCommit child, @NonNull RevCommit parent) {
    try (RevWalk revWalk = new RevWalk(repo)) {
      revWalk.markStart(child);

      Set<ObjectId> seena = new HashSet<>();
      Set<ObjectId> seenb = new HashSet<>();
      Queue<RevCommit> q = new ArrayDeque<>();

      q.add(revWalk.parseCommit(child));
      int distance = 0;
      ObjectId parentId = parent.getId();

      while (q.size() > 0) {
        RevCommit commit = q.remove();
        ObjectId commitId = commit.getId();

        if (seena.contains(commitId)) {
          continue;
        }
        seena.add(commitId);

        if (parentId.equals(commitId)) {
          // don't consider commits that are included in this commit
          seeAllParents(revWalk, commit, seenb);
          // remove things we shouldn't have included
          for (ObjectId oid : seenb) {
            if (seena.contains(oid)) {
              distance--;
            }
          }
          seena.addAll(seenb);
          continue;
        }

        for (ObjectId oid : commit.getParents()) {
          if (!seena.contains(oid)) {
            q.add(revWalk.parseCommit(oid));
          }
        }
        distance++;
      }
      return distance;
    } catch (Exception e) {
      throw new RuntimeException(String.format("Unable to calculate distance between [%s] and [%s]", child, parent), e);
    }
  }

  private void seeAllParents(@NonNull RevWalk revWalk, RevCommit child, @NonNull Set<ObjectId> seen) throws IOException {
    Queue<RevCommit> q = new ArrayDeque<>();
    q.add(child);

    while (q.size() > 0) {
      RevCommit commit = q.remove();
      for (ObjectId oid : commit.getParents()) {
        if (seen.contains(oid)) {
          continue;
        }
        seen.add(oid);
        q.add(revWalk.parseCommit(oid));
      }
    }
  }

  /**
   * Checks if there are uncommitted changes. Untracked files are ignored, like {@code git describe}
   * does.
   *
   * @param repo the {@link Repository} to read from
   * @param pathFilter the path to check relative to the root of the repository, or {@code null} for
   *     the entire repository
   * @return {@code true} if there are uncommitted changes
   * @throws GitAPIException the status could not be determined
   */
  public static boolean isRepositoryInDirtyState(Repository repo, String pathFilter) throws GitAPIException {
    try (Git git = Git.wrap(repo)) {
      Status status;
      if (pathFilter != null && !pathFilter.isEmpty()) {
        // When path filter is present, check dirty state only for that path
        status = git.status().addPath(pathFilter).call();
      } else {
        // Fallback to normal behavior - check entire repository
        status = git.status().call();
      }
      // Git describe doesn't mind about untracked files when checking if
      // repo is dirty. JGit does this, so we cannot use the isClean method
      // to get the same behaviour. Instead check dirty state without
      // status.getUntracked().isEmpty()
      return !(status.getAdded().isEmpty()
              && status.getChanged().isEmpty()
              && status.getRemoved().isEmpty()
              && status.getMissing().isEmpty()
              && status.getModified().isEmpty()
              && status.getConflicting().isEmpty());
    }
  }
}
