package ai.saniou.thread.v2.feed

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.v2.dialect.FeedSortV2

/**
 * Small adapters shared by the feed's domain adapter and its tests.
 *
 * They live next to the presentation model so the row id's grammar (and the pin encoding) has
 * exactly one definition, and so `DomainFeedDependenciesV2` stays a routing file.
 */

/**
 * Splits the feed row id `"<sourceId>:<topicId>"`.
 *
 * Returns null when the id has no separator, so a malformed row fails loudly instead of writing
 * a bookmark under a made-up topic id. The topic id keeps any further colons because only the
 * first one separates source from topic.
 */
internal fun FeedItemV2.targetIdentity(): Pair<String, String>? {
    val separator = id.indexOf(':')
    if (separator <= 0 || separator == id.lastIndex) return null
    return id.substring(0, separator) to id.substring(separator + 1)
}

/** One line naming every failed source and its own message. */
internal fun failureSummary(failures: Collection<FeedSourceFailureV2>): String =
    failures.joinToString("；") { failure -> "${failure.sourceName}: ${failure.message}" }

/** Merge comparator for a sort; only used when the rows actually carry the axis. */
internal fun FeedSortV2.feedItemComparator(): Comparator<FeedItemV2> = when (this) {
    FeedSortV2.LatestActivity -> compareByDescending { it.lastActivityMillis }
    FeedSortV2.Created -> compareByDescending { it.createdMillis }
    FeedSortV2.Replies -> compareByDescending { it.replyCount }
}

/** Maps a page's items, keeping the token/limit metadata the adapter returned. */
internal fun <T, R> Page<T>.mapItems(transform: (T) -> R): Page<R> = Page(
    items = items.map(transform),
    next = next,
    previous = previous,
    hasMore = hasMore,
    totalItems = totalItems,
    totalPages = totalPages,
    pageIndex = pageIndex,
)

/**
 * Persisted pin encoding: one line per source, `sourceId<TAB>id1,id2`.
 *
 * A line format (not JSON) matches the channel family's `v2.channel.*` keys and survives a
 * hand-edited store.
 */
internal object FeedPinsCodecV2 {
    fun parse(raw: String?): Map<String, List<String>> = raw.orEmpty().lineSequence()
        .mapNotNull { line ->
            val separator = line.indexOf('\t')
            if (separator <= 0) return@mapNotNull null
            val sourceId = line.substring(0, separator)
            val ids = line.substring(separator + 1)
                .split(',')
                .map(String::trim)
                .filter(String::isNotBlank)
            if (ids.isEmpty()) null else sourceId to ids
        }
        .toMap()

    fun encode(preferences: FeedPreferencesV2): String =
        preferences.pinnedCategoryIds.entries
            .filter { it.value.isNotEmpty() }
            .joinToString("\n") { (sourceId, ids) -> "$sourceId\t${ids.joinToString(",")}" }
}
