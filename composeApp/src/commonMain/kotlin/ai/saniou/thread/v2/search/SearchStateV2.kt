package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Result tabs. `All` is the grouped view, the rest are one result family. */
enum class SearchTabV2(val label: String) {
    All("全部"),
    Topics("主题"),
    Posts("回复"),
    Users("用户"),
    Tags("标签"),
}

/** Load phases. [LoadingMore] never blanks the rows already on screen. */
enum class SearchPhaseV2 { Idle, Loading, LoadingMore, Ready }

/** Why one source produced no rows. Unsupported is not the same as a failure. */
enum class SearchSourceIssueKindV2 { Unsupported, Failed }

/**
 * One source-level problem from a grouped search. [Unsupported] means the source
 * has no grouped endpoint (reported as-is, never replaced with a faked list);
 * [Failed] means the endpoint exists but the read failed.
 */
@Immutable
data class SearchSourceIssueV2(
    val sourceId: String,
    val sourceName: String,
    val kind: SearchSourceIssueKindV2,
    val message: String,
)

/** A source that can be searched, as the scope chips render it. */
@Immutable
data class SearchSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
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
data class SearchMediaV2(
    val url: String,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
)

/** One topic hit. [sourceName] is resolved by the mapper, never guessed by the page. */
@Immutable
data class SearchTopicV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val excerpt: String,
    val authorName: String,
    val replyCount: Long,
    /** Board id (scope identity) and its display name. */
    val channelId: String = "",
    val channelName: String,
    val timeLabel: String,
    val link: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    /**
     * The server's highlighted snippet, kept verbatim.
     *
     * Discourse returns `<b>` spans around the match; the row renders this through the
     * shared [ai.saniou.coreui.v2.content.ThreadRichBodyV2] grammar instead of a second
     * highlighter. `null` means the payload carried no markup, and [excerpt] is plain.
     */
    val excerptMarkup: String? = null,
    /** Up to three thumbnails, or one video badge; empty when the hit has no media. */
    val media: List<SearchMediaV2> = emptyList(),
    /** True when the hit came from the on-device cache, so the row can label it 本地缓存. */
    val isLocal: Boolean = false,
) {
    val key: String get() = "$sourceId:$id"
}

/** One post/comment hit. [topicTitle] is null when the server did not return it. */
@Immutable
data class SearchPostV2(
    val id: String,
    val topicId: String,
    val sourceId: String,
    val sourceName: String,
    val topicTitle: String?,
    val excerpt: String,
    val authorName: String,
    val timeLabel: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    /** Server-highlighted snippet, rendered by the shared markup grammar. */
    val excerptMarkup: String? = null,
    val media: List<SearchMediaV2> = emptyList(),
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
data class SearchUserV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    val intro: String? = null,
    val level: Int? = null,
    val avatarUrl: String? = null,
) {
    val key: String get() = "$sourceId:$id"
}

/** One category/channel hit. */
@Immutable
data class SearchChannelV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val description: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    val key: String get() = "$sourceId:$id"
}

/** One tag hit. */
@Immutable
data class SearchTagV2(
    val tag: String,
    val sourceId: String,
    val sourceName: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    val key: String get() = "$sourceId:$tag"
}

/** One remote keyword suggestion. */
@Immutable
data class SearchSuggestionV2(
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
data class SearchJumpOfferV2(
    val floor: Long,
    val sourceId: String,
    val sourceName: String,
)

/** A navigable result row. The page renders by type; the reducer opens by type. */
sealed interface SearchRowV2 {
    val key: String

    data class Topic(val hit: SearchTopicV2) : SearchRowV2 {
        override val key: String get() = "topic:${hit.key}"
    }

    data class Post(val hit: SearchPostV2) : SearchRowV2 {
        override val key: String get() = "post:${hit.key}"
    }

    data class User(val hit: SearchUserV2) : SearchRowV2 {
        override val key: String get() = "user:${hit.key}"
    }

    data class Channel(val hit: SearchChannelV2) : SearchRowV2 {
        override val key: String get() = "channel:${hit.key}"
    }

    data class Tag(val hit: SearchTagV2) : SearchRowV2 {
        override val key: String get() = "tag:${hit.key}"
    }
}

/**
 * The single immutable state of the v2 Search page.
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
data class SearchStateV2(
    val sources: List<SearchSourceV2> = emptyList(),
    val selectedSourceId: String? = null,
    val query: String = "",
    val submittedQuery: String = "",
    val tab: SearchTabV2 = SearchTabV2.All,
    val topics: List<SearchTopicV2> = emptyList(),
    val posts: List<SearchPostV2> = emptyList(),
    val users: List<SearchUserV2> = emptyList(),
    val channels: List<SearchChannelV2> = emptyList(),
    val tags: List<SearchTagV2> = emptyList(),
    val phase: SearchPhaseV2 = SearchPhaseV2.Idle,
    /** Opaque continuation token per source; empty means the next read starts over. */
    val sourceTokens: Map<String, PageToken> = emptyMap(),
    /** Per-tab continuation, so each tab pages independently. */
    val tabTokens: Map<SearchTabV2, Map<String, PageToken>> = emptyMap(),
    /** Tabs that still have more rows. */
    val tabsWithMore: Set<SearchTabV2> = emptySet(),
    val hasMore: Boolean = false,
    val issues: List<SearchSourceIssueV2> = emptyList(),
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val recentSearches: List<String> = emptyList(),
    val suggestions: List<SearchSuggestionV2> = emptyList(),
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
    val jumpOffer: SearchJumpOfferV2? = null,
    /** Topic the page was opened from; a floor jump needs one, so it is null otherwise. */
    val jumpTopicId: String? = null,
    /** Whether a cache-backed repository is wired, so the local mode exists at all. */
    val hasLocalCapability: Boolean = false,
) {
    val selectedSource: SearchSourceV2?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val isDrafting: Boolean
        get() = query.trim() != submittedQuery

    val showsSuggestions: Boolean
        get() = isDrafting && query.isNotBlank() && suggestions.isNotEmpty()

    val resultsEmpty: Boolean
        get() = topics.isEmpty() && posts.isEmpty() && users.isEmpty() &&
            channels.isEmpty() && tags.isEmpty()

    val isInitialLoading: Boolean
        get() = phase == SearchPhaseV2.Loading && resultsEmpty && errorMessage == null

    val isLoadingMore: Boolean
        get() = phase == SearchPhaseV2.LoadingMore

    val failedIssues: List<SearchSourceIssueV2>
        get() = issues.filter { it.kind == SearchSourceIssueKindV2.Failed }

    val unsupportedIssues: List<SearchSourceIssueV2>
        get() = issues.filter { it.kind == SearchSourceIssueKindV2.Unsupported }

    val totalCount: Int
        get() = topics.size + posts.size + users.size + channels.size + tags.size

    fun count(tab: SearchTabV2): Int = when (tab) {
        SearchTabV2.All -> totalCount
        SearchTabV2.Topics -> topics.size
        SearchTabV2.Posts -> posts.size
        SearchTabV2.Users -> users.size
        SearchTabV2.Tags -> tags.size
    }

    /** Rows for [tab] in visual order; All groups topics → posts → users → channels → tags. */
    fun rows(tab: SearchTabV2 = this.tab): List<SearchRowV2> = when (tab) {
        SearchTabV2.All -> buildList {
            topics.forEach { add(SearchRowV2.Topic(it)) }
            posts.forEach { add(SearchRowV2.Post(it)) }
            users.forEach { add(SearchRowV2.User(it)) }
            channels.forEach { add(SearchRowV2.Channel(it)) }
            tags.forEach { add(SearchRowV2.Tag(it)) }
        }

        SearchTabV2.Topics -> topics.map(SearchRowV2::Topic)
        SearchTabV2.Posts -> posts.map(SearchRowV2::Post)
        SearchTabV2.Users -> users.map(SearchRowV2::User)
        SearchTabV2.Tags -> tags.map(SearchRowV2::Tag)
    }

    val visibleRows: List<SearchRowV2>
        get() = rows(tab)

    val selectedRow: SearchRowV2?
        get() = visibleRows.getOrNull(selectedIndex)

    /**
     * Continuation for the current tab; empty on the first page.
     *
     * The All tab's cursor lives in [sourceTokens] (it is the merged fan-out), while the
     * single-family tabs keep their own in [tabTokens]. Sharing one cursor between tabs
     * was the bug this split fixes: the Topics tab used to consume the Posts tab's page.
     */
    val currentTokens: Map<String, PageToken>
        get() = if (tab == SearchTabV2.All) sourceTokens else tabTokens[tab].orEmpty()

    /** True when the current tab can load another page. */
    val currentHasMore: Boolean
        get() = if (tab == SearchTabV2.All) hasMore else tab in tabsWithMore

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
    fun emptyReason(): ThreadEmptyReasonV2? = when {
        !resultsEmpty -> null
        isInitialLoading -> null
        submittedQuery.isBlank() -> null
        errorMessage != null || failedIssues.isNotEmpty() -> ThreadEmptyReasonV2.Error
        unsupportedIssues.isNotEmpty() -> ThreadEmptyReasonV2.NoContent
        else -> ThreadEmptyReasonV2.NoContent
    }
}
