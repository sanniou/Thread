package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.block.ContentBlockTarget
import ai.saniou.thread.v2.search.SearchPageV2Data
import ai.saniou.thread.v2.search.SearchPostV2
import ai.saniou.thread.v2.search.SearchTopicV2
import ai.saniou.thread.v2.search.SearchUserV2

/**
 * Applies the reader's block rules to one merged search page.
 *
 * Search is the surface where a hidden row is most obviously wrong to keep: the reader searched
 * for a term, and a hit from a person they blocked (or containing a keyword they muted) is
 * exactly the row they did not want. The rules are the same ones the reader, the feed and the
 * inbox apply — this file only decides which hit kind carries which identity:
 *
 * - a topic hit has a title/excerpt, an author *name* (the search payload has no author id) and
 *   the board name, which is what makes a channel-scoped rule fire;
 * - a post hit has the same text fields plus the topic title it belongs to;
 * - a user hit is only an author, so a user rule matches it and a keyword rule does not.
 *
 * `tokens`, `hasMore` and `issues` are untouched: hiding rows must never drop a continuation or
 * a source-level problem. The removed count is returned so the caller can report it; the Search
 * page's own banner is owned by the search surface and is not written here.
 */
internal suspend fun SearchPageV2Data.withoutBlockedRows(
    filter: DomainContentBlockFilterV2,
): SearchPageV2Data = withoutBlockedRows(filter) { }

/** Same, but hands the number of removed hits to [onHidden]. */
internal suspend fun SearchPageV2Data.withoutBlockedRows(
    filter: DomainContentBlockFilterV2,
    onHidden: (Int) -> Unit,
): SearchPageV2Data {
    filter.refresh()
    val visibleTopics = topics.filter { filter.hiddenReason(it.blockTargetV2()) == null }
    val visiblePosts = posts.filter { filter.hiddenReason(it.blockTargetV2()) == null }
    val visibleUsers = users.filter { filter.hiddenReason(it.blockTargetV2()) == null }
    val hidden = (topics.size - visibleTopics.size) +
        (posts.size - visiblePosts.size) +
        (users.size - visibleUsers.size)
    if (hidden > 0) onHidden(hidden)
    if (hidden == 0) return this
    return copy(
        topics = visibleTopics,
        posts = visiblePosts,
        users = visibleUsers,
    )
}

private fun SearchTopicV2.blockTargetV2(): ContentBlockTarget = ContentBlockTarget(
    text = listOfNotNull(title, excerpt).joinToString("\n"),
    userName = authorName.takeIf { it.isNotBlank() },
    sourceId = sourceId,
    channelId = channelId.takeIf { it.isNotBlank() },
)

private fun SearchPostV2.blockTargetV2(): ContentBlockTarget = ContentBlockTarget(
    text = listOfNotNull(topicTitle, excerpt).joinToString("\n"),
    userName = authorName.takeIf { it.isNotBlank() },
    sourceId = sourceId,
)

private fun SearchUserV2.blockTargetV2(): ContentBlockTarget = ContentBlockTarget(
    // `name` is the display name; a user hit carries no separate handle, so the name is the
    // identity a user rule can match here.
    userName = name.takeIf { it.isNotBlank() },
    sourceId = sourceId,
)
