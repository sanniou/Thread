package ai.saniou.thread.feature.feed

import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.feature.wiring.displayAuthorText
import ai.saniou.thread.feature.wiring.displayTitle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads one trend page (推荐 / 关注 / 热议) through the source's own `TrendSource`.
 *
 * The tab, its cursor and whether the list ended are all owned by that source: the feed never
 * parses a cursor or turns it into a page number. Rows carry no reply count and no timestamp,
 * which the row grammar renders as absent instead of inventing zeros.
 */
internal suspend fun readTrendPage(
    source: Source,
    tabId: String,
    cursor: PageToken?,
): Result<Page<FeedItem>> {
    val trend = source.trendSource
        ?: return Result.failure(
            UnsupportedOperationException("来源 '${source.name}' 未接入榜单"),
        )
    val tab = trend.getTrendTabs().firstOrNull { it.id == tabId }
        ?: return Result.failure(
            UnsupportedOperationException("来源 '${source.name}' 没有「$tabId」榜单"),
        )
    val params = TrendParams()
    return trend.fetchTrendPage(tab, params, cursor?.value).map { page ->
        val ended = trend.trendDataEnded(tab, params, page.items)
        val next = page.nextCursor?.takeIf { it.isNotBlank() && !ended }
        Page(
            items = page.items.map { it.toFeedItem(source) },
            next = next?.let(::PageToken),
            hasMore = next != null,
        )
    }
}

/**
 * One trend row as a feed row.
 *
 * [TrendItem.channel] is a display name, not an id, so it fills `channelName` only: a
 * channel-scoped block rule must match the id the source sent, and trend payloads do not carry
 * one. `rank`/`hotness` are the source's own labels; neither is recomputed here.
 */
internal fun TrendItem.toFeedItem(source: Source): FeedItem {
    val topic = topicId
    return FeedItem(
        id = "${source.id}:$topic",
        sourceId = source.id,
        sourceName = source.name,
        channelId = "",
        channelName = channel.orEmpty(),
        title = title.displayTitle(source.capabilities),
        excerpt = contentPreview.orEmpty(),
        usesPlaceholderSentinels = source.capabilities.usesPlaceholderSentinels,
        authorName = author.displayAuthorText(source.capabilities),
        // Trend payloads carry no portrait; the source's own declaration decides whether the
        // row may paint one at all (NMB has no avatar field).
        showAuthorAvatar = source.capabilities.supportsAuthorAvatars,
        replyCount = 0,
        replyCountKnown = false,
        hotLabel = hotness?.takeIf { it.isNotBlank() }?.let { value ->
            // Tieba's trend payload puts its agree count here as a bare number.
            if (value.all(Char::isDigit)) "热度 $value" else value
        },
        timeLabel = "",
        link = runCatching { source.topicUrl(topic) }.getOrDefault(""),
        // The trend payloads carry no timestamps; merge order keeps the source's own ranking
        // because every row shares the same value.
        createdMillis = 0,
        lastActivityMillis = 0,
    )
}

/**
 * In-process cache of the last successful page per query fingerprint.
 *
 * A failed refresh keeps the reader on the rows they already had instead of an error pane; the
 * page labels them as stale and offers a retry. It is session-scoped by design: the durable feed
 * cache is the per-channel `TopicListing` table, which the feed does not own (recorded in the audit).
 */
class FeedSessionCache(private val maxEntries: Int = 8) {
    private data class Entry(
        val items: List<FeedItem>,
        val hiddenByFilter: Int,
    )

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry>()

    suspend fun put(fingerprint: String, items: List<FeedItem>, hiddenByFilter: Int) =
        mutex.withLock {
            if (items.isEmpty()) return@withLock
            entries.remove(fingerprint)
            entries[fingerprint] = Entry(items, hiddenByFilter)
            while (entries.size > maxEntries) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }

    suspend fun get(fingerprint: String): Pair<List<FeedItem>, Int>? = mutex.withLock {
        entries[fingerprint]?.let { it.items to it.hiddenByFilter }
    }
}
