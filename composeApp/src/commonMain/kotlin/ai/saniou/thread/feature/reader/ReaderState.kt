package ai.saniou.thread.feature.reader

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * The one immutable state of the Reader surface.
 *
 * The article list is a real database-filtered page window: [query] is the
 * exact source/All-Unread-Bookmarked/search selection the repository executed,
 * [articles] is everything loaded for it so far, and [totalCount] is the row
 * count for the same filter. Source and filter counts are read from the
 * repository, never recomputed from the loaded window.
 *
 * Paging is **forward-only**: [nextToken] is an opaque keyset position and there
 * is no previous token. A backward cursor is not faked.
 */
@Immutable
data class ReaderState(
    val sources: List<ReaderSource> = emptyList(),
    val sourcesLoaded: Boolean = false,
    val sourcesError: String? = null,
    val query: ReaderArticleQuery = ReaderArticleQuery(),
    /** Raw text-field value; may lead [query.search] until the debounce fires. */
    val searchInput: String = "",
    val articles: List<ReaderArticle> = emptyList(),
    /** Roving keyboard cursor for J/K; reducer state, never Compose focus. */
    val focusedArticleId: String? = null,
    val totalCount: Int = 0,
    val counts: ReaderFilterCounts = ReaderFilterCounts(),
    val phase: ReaderPhase = ReaderPhase.Loading,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
    /**
     * Opaque keyset position of the next page; null means the walk ended or the
     * surface was reset. The UI never parses or increments it.
     */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another row exists. */
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val refreshingAll: Boolean = false,
    val refreshingSourceIds: Set<String> = emptySet(),
    /** null until the port reports scheduler state (older hosts do not wire it). */
    val scheduler: ReaderScheduler? = null,
    val schedulerSheetVisible: Boolean = false,
    val schedulerRefreshing: Boolean = false,
    val schedulerError: String? = null,
    val savingRefreshSourceIds: Set<String> = emptySet(),
    val sourceDialog: ReaderSourceDialog? = null,
    val pendingDeleteId: String? = null,
    val deleting: Boolean = false,
    val transfer: ReaderTransfer? = null,
    val transferBusy: Boolean = false,
    val transferMessage: String? = null,
    val transferError: String? = null,
) {
    init {
        require(totalCount >= 0) { "Reader total must not be negative" }
        require(totalCount >= articles.size) {
            "Reader total ($totalCount) must not be smaller than loaded rows (${articles.size})"
        }
    }

    val selectedSourceId: String? get() = query.sourceId

    val filter: ReaderFilter get() = query.filter

    val appliedSearch: String get() = query.search

    val selectedSource: ReaderSource?
        get() = selectedSourceId?.let { id -> sources.firstOrNull { it.id == id } }

    val pendingDeleteSource: ReaderSource?
        get() = pendingDeleteId?.let { id -> sources.firstOrNull { it.id == id } }

    val hasActiveFilters: Boolean get() = query.isFiltered

    val isInitialLoading: Boolean
        get() = phase == ReaderPhase.Loading && articles.isEmpty()

    /** True when the active query has no row in the loaded window. */
    val isEmpty: Boolean
        get() = phase == ReaderPhase.Ready && articles.isEmpty()

    val noSources: Boolean
        get() = sourcesLoaded && sources.isEmpty()

    val emptyReason: ThreadEmptyReasonV2?
        get() = when {
            phase == ReaderPhase.Error -> ThreadEmptyReasonV2.Error
            noSources -> ThreadEmptyReasonV2.NoContent
            isEmpty && hasActiveFilters && counts.all > 0 ->
                ThreadEmptyReasonV2.FilteredEmpty

            isEmpty -> ThreadEmptyReasonV2.NoContent
            else -> null
        }

    fun filterCount(filter: ReaderFilter): Int = counts.forFilter(filter)

    fun articleCountFor(sourceId: String): Int =
        sources.firstOrNull { it.id == sourceId }?.articleCount ?: 0

    fun unreadCountFor(sourceId: String): Int =
        sources.firstOrNull { it.id == sourceId }?.unreadCount ?: 0

    val allArticleCount: Int get() = sources.sumOf { it.articleCount }

    val allUnreadCount: Int get() = sources.sumOf { it.unreadCount }

    fun activityLabel(): String = when {
        sources.isEmpty() -> "0 个订阅源"
        else -> "${sources.size} 个订阅源 · $allArticleCount 篇文章"
    }

    /**
     * Swaps the executed query and drops the previous page window. The caller
     * must also ask the store for the new first page.
     */
    fun withQuery(newQuery: ReaderArticleQuery): ReaderState = copy(
        query = newQuery,
        articles = emptyList(),
        totalCount = 0,
        counts = ReaderFilterCounts(),
        nextToken = null,
        hasMore = false,
        loadingMore = false,
        phase = if (noSources) ReaderPhase.Ready else ReaderPhase.Loading,
        errorMessage = null,
    )
}
