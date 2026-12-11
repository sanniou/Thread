package ai.saniou.thread.feature.search

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Result tabs. `All` is the grouped view, the rest are one result family. */
enum class SearchTab(val label: String) {
    All("全部"),
    Topics("主题"),
    Posts("回复"),
    Users("用户"),
    Tags("标签"),
}

/** Load phases. [LoadingMore] never blanks the rows already on screen. */
enum class SearchPhase { Idle, Loading, LoadingMore, Ready }

/** Why one source produced no rows. Unsupported is not the same as a failure. */
enum class SearchSourceIssueKind { Unsupported, Failed }

/**
 * One source-level problem from a grouped search. [Unsupported] means the source
 * has no grouped endpoint (reported as-is, never replaced with a faked list);
 * [Failed] means the endpoint exists but the read failed.
 */
@Immutable
data class SearchSourceIssue(
    val sourceId: String,
    val sourceName: String,
    val kind: SearchSourceIssueKind,
    val message: String,
)

/** A source that can be searched, as the scope chips render it. */
@Immutable
data class SearchSource(
    val id: String,
    val name: String,
    val accent: ThreadSource,
    val supportsSuggestions: Boolean = false,
    /** `SearchCapabilities.local`: hits come from the on-device cache. */
    val localOnly: Boolean = false,
    /** `SearchCapabilities.semantic`: raised only after a real probe answered. */
    val supportsSemantic: Boolean = false,
    /** Sortings the source's endpoint honours; the sort control renders from this. */
    val sorts: List<SearchSort> = listOf(SearchSort.Relevance),
    /** True when any advanced filter axis exists, so the panel entry can be hidden. */
    val hasAdvancedFilters: Boolean = false,
    /** The source declares a post-number jump, so a numeric query may offer one. */
    val canJump: Boolean = false,
    /** Advanced axes this source honours; the panel renders one input per true flag. */
    val supportsAuthorFilter: Boolean = false,
    val supportsCategoryFilter: Boolean = false,
    val supportsTagFilter: Boolean = false,
    val supportsDateRange: Boolean = false,
    val supportsTitleOnly: Boolean = false,
)

/**
 * One media attachment on a result row.
 *
 * [isVideo] renders a badge instead of a still; [thumbnailUrl] falls back to [url] in the
 * row. Sources without media simply leave the list empty and no strip is drawn.
 */
@Immutable
data class SearchMedia(
    val url: String,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
)

/** One topic hit. [sourceName] is resolved by the mapper, never guessed by the page. */
@Immutable
data class SearchTopic(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val excerpt: String,
    /** The source writes 无标题 for a blank field; the row shows the body instead. */
    val usesPlaceholderSentinels: Boolean = false,
    val authorName: String,
    /** False for sources that send no portrait (A岛/NMB); the row keeps the slot, not a disc. */
    val showAuthorAvatar: Boolean = true,
    val replyCount: Long,
    /** Board id (scope identity) and its display name. */
    val channelId: String = "",
    val channelName: String,
    val timeLabel: String,
    val link: String,
    val accent: ThreadSource = ThreadSource.Feed,
    /**
     * The server's highlighted snippet, kept verbatim.
     *
     * Discourse returns `<b>` spans around the match; the row renders this through the
     * shared [ai.saniou.coreui.components.content.ThreadRichBody] grammar instead of a second
     * highlighter. `null` means the payload carried no markup, and [excerpt] is plain.
     */
    val excerptMarkup: String? = null,
    /** Up to three thumbnails, or one video badge; empty when the hit has no media. */
    val media: List<SearchMedia> = emptyList(),
    /** True when the hit came from the on-device cache, so the row can label it 本地缓存. */
    val isLocal: Boolean = false,
) {
    val key: String get() = "$sourceId:$id"
}

/** One post/comment hit. [topicTitle] is null when the server did not return it. */
@Immutable
data class SearchPost(
    val id: String,
    val topicId: String,
    val sourceId: String,
    val sourceName: String,
    val topicTitle: String?,
    val excerpt: String,
    val authorName: String,
    /** False for sources that send no portrait (A岛/NMB); the row keeps the slot, not a disc. */
    val showAuthorAvatar: Boolean = true,
    val timeLabel: String,
    val accent: ThreadSource = ThreadSource.Feed,
    /** Server-highlighted snippet, rendered by the shared markup grammar. */
    val excerptMarkup: String? = null,
    val media: List<SearchMedia> = emptyList(),
    val isLocal: Boolean = false,
) {
    val key: String get() = "$sourceId:$id"
}

/**
 * One user hit.
 *
 * [intro] and [level] are only present when the source reported them (Tieba's `intro`
 * and `fans_num`, Discourse's group memberships); a null field is never rendered as a
 * zero, so an unenriched row does not look like an empty profile.
 */
@Immutable
data class SearchUser(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val accent: ThreadSource = ThreadSource.Feed,
    val intro: String? = null,
    val level: Int? = null,
    val avatarUrl: String? = null,
) {
    val key: String get() = "$sourceId:$id"
}

/** One category/channel hit. */
@Immutable
data class SearchChannel(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val description: String,
    val accent: ThreadSource = ThreadSource.Feed,
) {
    val key: String get() = "$sourceId:$id"
}

/** One tag hit. */
@Immutable
data class SearchTag(
    val tag: String,
    val sourceId: String,
    val sourceName: String,
    val accent: ThreadSource = ThreadSource.Feed,
) {
    val key: String get() = "$sourceId:$tag"
}

/** One remote keyword suggestion. */
@Immutable
data class SearchSuggestion(
    val text: String,
    val sourceId: String,
    val sourceName: String,
    val isForum: Boolean = false,
) {
    val key: String get() = "$sourceId:$text"
}

/**
 * A numeric query, offered as 「跳转到 No.x」.
 *
 * Only produced for a purely numeric draft and only for a source whose declared
 * [ai.saniou.thread.domain.paging.JumpCapability] can address a post number; the jump then
 * reuses the existing thread route instead of a search request.
 */
@Immutable
data class SearchJumpOffer(
    val floor: Long,
    val sourceId: String,
    val sourceName: String,
)

/** A navigable result row. The page renders by type; the reducer opens by type. */
sealed interface SearchRow {
    val key: String

    data class Topic(val hit: SearchTopic) : SearchRow {
        override val key: String get() = "topic:${hit.key}"
    }

    data class Post(val hit: SearchPost) : SearchRow {
        override val key: String get() = "post:${hit.key}"
    }

    data class User(val hit: SearchUser) : SearchRow {
        override val key: String get() = "user:${hit.key}"
    }

    data class Channel(val hit: SearchChannel) : SearchRow {
        override val key: String get() = "channel:${hit.key}"
    }

    data class Tag(val hit: SearchTag) : SearchRow {
        override val key: String get() = "tag:${hit.key}"
    }
}

/**
 * The single immutable state of the Search page.
 *
 * [query] is what the field shows; [submittedQuery] is what produced the rows.
 * They differ while the user is drafting, which is exactly when suggestions are
 * shown. [selectedSourceId] is null for "all sources"; the adapter owns what
 * "all" means (only search-capable sources are queried).
 *
 * Paging is **per tab**: [tabTokens] holds one continuation per tab, so scrolling the
 * Posts tab does not consume the Topics cursor. [sourceTokens] remains the All-tab cursor
 * for backward compatibility with adapters that page the grouped view as one stream.
 */
@Immutable
data class SearchState(
    val sources: List<SearchSource> = emptyList(),
    val selectedSourceId: String? = null,
    val query: String = "",
    val submittedQuery: String = "",
    val tab: SearchTab = SearchTab.All,
    val topics: List<SearchTopic> = emptyList(),
    val posts: List<SearchPost> = emptyList(),
    val users: List<SearchUser> = emptyList(),
    val channels: List<SearchChannel> = emptyList(),
    val tags: List<SearchTag> = emptyList(),
    val phase: SearchPhase = SearchPhase.Idle,
    /** Opaque continuation token per source; empty means the next read starts over. */
    val sourceTokens: Map<String, PageToken> = emptyMap(),
    /** Per-tab continuation, so each tab pages independently. */
    val tabTokens: Map<SearchTab, Map<String, PageToken>> = emptyMap(),
    /** Tabs that still have more rows. */
    val tabsWithMore: Set<SearchTab> = emptySet(),
    val hasMore: Boolean = false,
    val issues: List<SearchSourceIssue> = emptyList(),
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val recentSearches: List<String> = emptyList(),
    val suggestions: List<SearchSuggestion> = emptyList(),
    val selectedIndex: Int = -1,
    /** Chosen ordering; the control only renders when the source declares more than one. */
    val sort: SearchSort = SearchSort.Relevance,
    /** Chosen result mode; `Local` needs a cache-backed repository, `Semantic` a probe. */
    val mode: SearchMode = SearchMode.Remote,
    /** Advanced filters; only declared axes reach the request. */
    val filters: SearchFilters = SearchFilters(),
    /** True while the advanced panel is open. */
    val filtersOpen: Boolean = false,
    /** Tag autocomplete results for the filter panel. */
    val tagSuggestions: List<String> = emptyList(),
    /** A numeric draft the source can jump to, or null. */
    val jumpOffer: SearchJumpOffer? = null,
    /** Topic the page was opened from; a floor jump needs one, so it is null otherwise. */
    val jumpTopicId: String? = null,
    /** Whether a cache-backed repository is wired, so the local mode exists at all. */
    val hasLocalCapability: Boolean = false,
) {
    val selectedSource: SearchSource?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val isDrafting: Boolean
        get() = query.trim() != submittedQuery

    val showsSuggestions: Boolean
        get() = isDrafting && query.isNotBlank() && suggestions.isNotEmpty()

    val resultsEmpty: Boolean
        get() = topics.isEmpty() && posts.isEmpty() && users.isEmpty() &&
            channels.isEmpty() && tags.isEmpty()

    val isInitialLoading: Boolean
        get() = phase == SearchPhase.Loading && resultsEmpty && errorMessage == null

    val isLoadingMore: Boolean
        get() = phase == SearchPhase.LoadingMore

    val failedIssues: List<SearchSourceIssue>
        get() = issues.filter { it.kind == SearchSourceIssueKind.Failed }

    val unsupportedIssues: List<SearchSourceIssue>
        get() = issues.filter { it.kind == SearchSourceIssueKind.Unsupported }

    val totalCount: Int
        get() = topics.size + posts.size + users.size + channels.size + tags.size

    fun count(tab: SearchTab): Int = when (tab) {
        SearchTab.All -> totalCount
        SearchTab.Topics -> topics.size
        SearchTab.Posts -> posts.size
        SearchTab.Users -> users.size
        SearchTab.Tags -> tags.size
    }

    /** Rows for [tab] in visual order; All groups topics → posts → users → channels → tags. */
    fun rows(tab: SearchTab = this.tab): List<SearchRow> = when (tab) {
        SearchTab.All -> buildList {
            topics.forEach { add(SearchRow.Topic(it)) }
            posts.forEach { add(SearchRow.Post(it)) }
            users.forEach { add(SearchRow.User(it)) }
            channels.forEach { add(SearchRow.Channel(it)) }
            tags.forEach { add(SearchRow.Tag(it)) }
        }

        SearchTab.Topics -> topics.map(SearchRow::Topic)
        SearchTab.Posts -> posts.map(SearchRow::Post)
        SearchTab.Users -> users.map(SearchRow::User)
        SearchTab.Tags -> tags.map(SearchRow::Tag)
    }

    val visibleRows: List<SearchRow>
        get() = rows(tab)

    val selectedRow: SearchRow?
        get() = visibleRows.getOrNull(selectedIndex)

    /**
     * Continuation for the current tab; empty on the first page.
     *
     * The All tab's cursor lives in [sourceTokens] (it is the merged fan-out), while the
     * single-family tabs keep their own in [tabTokens]. Sharing one cursor between tabs
     * was the bug this split fixes: the Topics tab used to consume the Posts tab's page.
     */
    val currentTokens: Map<String, PageToken>
        get() = if (tab == SearchTab.All) sourceTokens else tabTokens[tab].orEmpty()

    /** True when the current tab can load another page. */
    val currentHasMore: Boolean
        get() = if (tab == SearchTab.All) hasMore else tab in tabsWithMore

    /**
     * Modes the selected scope can actually serve.
     *
     * A source is asked about the mode it would have to serve: `Local` only exists when a
     * cache-backed repository is wired (the cache is shared, so it is not a per-source
     * promise), `Semantic` only after a real probe answered true, and `Remote` only when
     * the scope holds at least one source that is not cache-only.
     */
    val availableModes: List<SearchMode>
        get() {
            val scope = selectedSource?.let(::listOf) ?: sources
            return SearchMode.entries.filter { mode ->
                when (mode) {
                    SearchMode.Remote -> scope.any { !it.localOnly }
                    SearchMode.Local -> hasLocalCapability || scope.any { it.localOnly }
                    SearchMode.Semantic -> scope.any { it.supportsSemantic }
                }
            }
        }

    /** Sortings offered for the current scope; the control hides itself when size <= 1. */
    val availableSorts: List<SearchSort>
        get() {
            val scope = selectedSource?.let(::listOf) ?: sources
            val declared = scope.flatMap { it.sorts }.distinct()
            return SearchSort.entries.filter { it in declared }
        }

    /** Declared filter axes for the current scope, so the panel draws only real inputs. */
    val supportsAuthorFilter: Boolean
        get() = selectedSource?.supportsAuthorFilter ?: sources.any { it.supportsAuthorFilter }

    val supportsCategoryFilter: Boolean
        get() = selectedSource?.supportsCategoryFilter ?: sources.any { it.supportsCategoryFilter }

    val supportsTagFilter: Boolean
        get() = selectedSource?.supportsTagFilter ?: sources.any { it.supportsTagFilter }

    val supportsDateRange: Boolean
        get() = selectedSource?.supportsDateRange ?: sources.any { it.supportsDateRange }

    val supportsTitleOnly: Boolean
        get() = selectedSource?.supportsTitleOnly ?: sources.any { it.supportsTitleOnly }

    /** True when the advanced panel has anything to offer for the current scope. */
    val showsAdvancedEntry: Boolean
        get() = (selectedSource?.hasAdvancedFilters == true) ||
            (selectedSourceId == null && sources.any { it.hasAdvancedFilters })

    val activeFilterCount: Int
        get() = filters.activeCount

    /** C16 reason for the current pane; null while rows exist or a query is idle. */
    fun emptyReason(): ThreadEmptyReason? = when {
        !resultsEmpty -> null
        isInitialLoading -> null
        submittedQuery.isBlank() -> null
        errorMessage != null || failedIssues.isNotEmpty() -> ThreadEmptyReason.Error
        unsupportedIssues.isNotEmpty() -> ThreadEmptyReason.NoContent
        else -> ThreadEmptyReason.NoContent
    }
}
