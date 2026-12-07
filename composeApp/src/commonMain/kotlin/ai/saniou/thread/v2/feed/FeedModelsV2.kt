package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.TrendTab
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import androidx.compose.runtime.Immutable

/** One feed source as the filter bar sees it. Capabilities are never re-derived in a page. */
@Immutable
data class FeedSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
    val unreadCount: Int? = null,
    /**
     * Trend scopes this source really declares (推荐 / 关注 / 热议).
     *
     * The tab ids and their cursors are owned by the source's `TrendSource`; the feed only
     * offers the three scopes that produce ordinary topic rows. A tab that is a topic-hub list
     * (Tieba 话题) is not a feed, so it is filtered out in [feedTrendTabV2].
     */
    val trendTabs: List<FeedTrendTabV2> = emptyList(),
    /** The source's category catalog, for the pinned category tabs. */
    val categories: List<FeedCategoryOptionV2> = emptyList(),
    /** The source registers the bulk dismiss connector (`FeedConnector.dismissNewTopics`). */
    val supportsDismiss: Boolean = false,
)

/**
 * One flat feed row.
 *
 * [timeLabel] is pre-formatted by the mapper so the page renders no clocks and
 * tests are deterministic.
 */
@Immutable
data class FeedItemV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    /** Board id; what a channel-scoped block rule names. */
    val channelId: String = "",
    val channelName: String,
    val title: String,
    val excerpt: String = "",
    val authorName: String = "",
    val replyCount: Long = 0,
    /**
     * `false` when the read did not carry a reply count.
     *
     * Trend rows (推荐/热议/关注) are topic summaries without a count; printing “0 回复” would
     * invent one. The row hides the count instead and shows [hotLabel] when the source sent it.
     */
    val replyCountKnown: Boolean = true,
    /** Source-provided heat label (Tieba `agreeCount` as “热度”); never computed locally. */
    val hotLabel: String? = null,
    val timeLabel: String = "",
    val unread: Boolean = false,
    val visited: Boolean = false,
    val saved: Boolean = false,
    val tags: List<String> = emptyList(),
    val pinned: Boolean = false,
    val link: String = "",
    /** Epoch millis used only to merge independent source pages; never rendered. */
    val createdMillis: Long = 0,
    /** Last activity epoch millis used only to merge independent source pages. */
    val lastActivityMillis: Long = createdMillis,
)

/** The request a page maps to one connector read. */
@Immutable
data class FeedQueryV2(
    val sourceId: String? = null,
    val filter: FeedFilterKindV2 = FeedFilterKindV2.Latest,
    val sort: FeedSortV2 = FeedSortV2.LatestActivity,
    val keyword: String? = null,
    /** Opaque per-source continuation tokens; empty restarts at each source's first page. */
    val tokens: Map<String, PageToken> = emptyMap(),
    /** Restrict the read to these sources; empty means every source in scope. */
    val sourceIds: Set<String> = emptySet(),
    /** `top` period (`daily`, `weekly`, `monthly`, `quarterly`, `yearly`, `all`). */
    val period: String? = null,
    /** Tags are forwarded only when the source declares tag support. */
    val tags: List<String> = emptyList(),
    /** Require every tag instead of any tag (`match_all_tags`). */
    val matchAllTags: Boolean = false,
    /** New-topic subset (`topics` / `replies`); only meaningful for the `new` filter. */
    val subset: FeedSubsetV2? = null,
    /** Category scope is forwarded only when the source declares category support. */
    val categoryId: String? = null,
    /**
     * Category slug for path-based category feeds (`/c/{slug}/{id}/l/{filter}.json`).
     * Resolved from the cached `Channel.slug`; a numeric-only read falls back to the
     * category default view and loses the read filter.
     */
    val categorySlug: String? = null,
    /**
     * Trend scope tab id (Tieba 推荐/关注/热议). When set the read goes through the source's
     * `TrendSource` instead of the feed connector, and the filter/sort axes do not apply.
     */
    val trendTabId: String? = null,
)

/** Load phases; [Loading] with cached rows is rendered as a top progress line, not a pane swap. */
enum class FeedLoadPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

enum class FeedRowActionV2 {
    Open,
    Save,
    MarkRead,
    MarkUnread,
    NotInterested,
    CopyLink,
    Share,
    Select,
}

/** Row grammar: the compact list the feed shipped with, or the reference's card layout. */
enum class FeedViewModeV2(val label: String) {
    Compact("紧凑"),
    Card("卡片"),
}

/** Discourse `subset` for the `new` read: topics only or new replies only. */
enum class FeedSubsetV2(val label: String, val wire: String) {
    Topics("只看主题", "topics"),
    Replies("只看回复", "replies"),
}

/** The three trend scopes that produce ordinary topic rows. */
enum class FeedTrendRoleV2(val label: String) {
    Recommend("推荐"),
    Following("关注"),
    Hot("热议"),
}

/** One trend tab the feed may scope to; [id] is the source's own tab id. */
@Immutable
data class FeedTrendTabV2(val id: String, val role: FeedTrendRoleV2) {
    val label: String get() = role.label
}

/** One category the pinned-tab strip may show. */
@Immutable
data class FeedCategoryOptionV2(
    val id: String,
    val name: String,
    val slug: String? = null,
)

/** A block rule as the feed's “hidden by filter” manager lists it. */
@Immutable
data class FeedBlockRuleV2(val id: Long, val label: String)

/**
 * Persisted view preferences.
 *
 * `null` store (tests, previews) keeps them session-only; production persists the same
 * values under `v2.feed.*` keys.
 */
@Immutable
data class FeedPreferencesV2(
    val viewMode: FeedViewModeV2 = FeedViewModeV2.Compact,
    /** Minimum column width for the multi-column grid (reference default 445 dp). */
    val columnWidthDp: Int = DEFAULT_COLUMN_WIDTH_DP,
    /** Opt-in multi-column grid; a single-column list stays the default like the reference. */
    val multiColumn: Boolean = false,
    /** Pinned category ids per source id, in tab order. */
    val pinnedCategoryIds: Map<String, List<String>> = emptyMap(),
) {
    companion object {
        const val DEFAULT_COLUMN_WIDTH_DP: Int = 445
        const val MIN_COLUMN_WIDTH_DP: Int = 300
        const val MAX_COLUMN_WIDTH_DP: Int = 800
        const val COLUMN_WIDTH_STEP_DP: Int = 10
        val Default: FeedPreferencesV2 = FeedPreferencesV2()
    }
}

/** An optimistically hidden row plus its original index, so undo restores position. */
@Immutable
data class HiddenFeedItemV2(val index: Int, val item: FeedItemV2)

/**
 * Column count for a width, exactly the reference's rule:
 * `crossAxisCount = (width / columnWidth).toInt() + 1` (`forum_page.dart:271-275`).
 *
 * A phone width yields one column, so the grid is never a narrow two-column list.
 */
fun feedColumnsV2(widthDp: Int, columnWidthDp: Int = FeedPreferencesV2.DEFAULT_COLUMN_WIDTH_DP): Int {
    val safeWidth = widthDp.coerceAtLeast(1)
    val safeColumn = columnWidthDp.coerceAtLeast(FeedPreferencesV2.MIN_COLUMN_WIDTH_DP)
    return (safeWidth / safeColumn + 1).coerceIn(1, MAX_FEED_COLUMNS)
}

/** Ceiling that keeps the desktop feed readable (the reference has no ceiling, only a width). */
const val MAX_FEED_COLUMNS: Int = 4

/**
 * Role of a trend tab, or `null` when the tab is not a feed.
 *
 * The role is a **suffix** of the source-owned tab id (`*_recommend`, `*_concern`, `*_hot`), so
 * a new source gets the right chip by naming its tab, and Tieba 话题 (a hub list, not a topic
 * feed) is excluded instead of rendering rows that cannot be opened as threads.
 */
fun feedTrendTabV2(tab: TrendTab): FeedTrendTabV2? {
    val id = tab.id.lowercase()
    val role = when {
        id.endsWith("_recommend") -> FeedTrendRoleV2.Recommend
        id.endsWith("_concern") || id.endsWith("_following") -> FeedTrendRoleV2.Following
        id.endsWith("_hot") -> FeedTrendRoleV2.Hot
        tab.name == "推荐" -> FeedTrendRoleV2.Recommend
        tab.name == "关注" -> FeedTrendRoleV2.Following
        tab.name == "热议" -> FeedTrendRoleV2.Hot
        else -> return null
    }
    return FeedTrendTabV2(id = tab.id, role = role)
}

/** Chip label for a domain filter; the one place the product vocabulary names them. */
fun feedFilterLabelV2(filter: FeedFilter): String = when (filter) {
    FeedFilter.LATEST -> "最新"
    FeedFilter.NEW -> "新"
    FeedFilter.UNREAD -> "未读"
    FeedFilter.UNSEEN -> "未见"
    FeedFilter.HOT -> "热门"
    FeedFilter.TOP -> "排行"
}

/** `top` periods the period control offers, in the order Discourse documents them. */
val feedPeriodsV2: List<Pair<String, String>> = listOf(
    "daily" to "日",
    "weekly" to "周",
    "monthly" to "月",
    "quarterly" to "季",
    "yearly" to "年",
    "all" to "全部",
)
