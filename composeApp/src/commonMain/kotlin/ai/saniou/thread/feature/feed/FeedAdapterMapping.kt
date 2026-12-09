package ai.saniou.thread.feature.feed

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.feature.dialect.FeedSort

/**
 * Small adapters shared by the feed's domain adapter and its tests.
 *
 * They live next to the presentation model so the row id's grammar (and the pin encoding) has
 * exactly one definition, and so `DomainFeedDependencies` stays a routing file.
 */

/**
 * Splits the feed row id `"<sourceId>:<topicId>"`.
 *
 * Returns null when the id has no separator, so a malformed row fails loudly instead of writing
 * a bookmark under a made-up topic id. The topic id keeps any further colons because only the
 * first one separates source from topic.
 */
internal fun FeedItem.targetIdentity(): Pair<String, String>? {
    val separator = id.indexOf(':')
    if (separator <= 0 || separator == id.lastIndex) return null
    return id.substring(0, separator) to id.substring(separator + 1)
}

/** One line naming every failed source and its own message. */
internal fun failureSummary(failures: Collection<FeedSourceFailure>): String =
    failures.joinToString("；") { failure -> "${failure.sourceName}: ${failure.message}" }

/** Merge comparator for a sort; only used when the rows actually carry the axis. */
internal fun FeedSort.feedItemComparator(): Comparator<FeedItem> = when (this) {
    FeedSort.LatestActivity -> compareByDescending { it.lastActivityMillis }
    FeedSort.Created -> compareByDescending { it.createdMillis }
    FeedSort.Replies -> compareByDescending { it.replyCount }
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
internal object FeedPinsCodec {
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

    fun encode(preferences: FeedPreferences): String =
        preferences.pinnedCategoryIds.entries
            .filter { it.value.isNotEmpty() }
            .joinToString("\n") { (sourceId, ids) -> "$sourceId\t${ids.joinToString(",")}" }
}
