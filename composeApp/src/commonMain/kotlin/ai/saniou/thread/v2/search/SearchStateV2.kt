package ai.saniou.thread.v2.search

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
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
    val channelName: String,
    val timeLabel: String,
    val link: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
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
) {
    val key: String get() = "$sourceId:$id"
}

/** One user hit. */
@Immutable
data class SearchUserV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val name: String,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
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
    val hasMore: Boolean = false,
    val issues: List<SearchSourceIssueV2> = emptyList(),
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val recentSearches: List<String> = emptyList(),
    val suggestions: List<SearchSuggestionV2> = emptyList(),
    val selectedIndex: Int = -1,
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
