package ai.saniou.thread.v2.search

import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [SearchReducerV2]. */
sealed interface SearchEventV2 {
    data class SourcesLoaded(val sources: List<SearchSourceV2>) : SearchEventV2

    /** The cache repository answered; 本地缓存 becomes a selectable mode. */
    data class LocalSearchAvailable(val available: Boolean) : SearchEventV2

    data class QueryChanged(val query: String) : SearchEventV2
    data object Submit : SearchEventV2
    data object ClearQuery : SearchEventV2

    data class SelectSource(val sourceId: String?) : SearchEventV2
    data class SelectTab(val tab: SearchTabV2) : SearchEventV2

    /** Chooses an ordering; ignored when the scope does not declare it. */
    data class SelectSort(val sort: SearchSort) : SearchEventV2

    /** Chooses a result mode; ignored when the scope cannot serve it. */
    data class SelectMode(val mode: SearchMode) : SearchEventV2

    data object ToggleFilters : SearchEventV2
    data class FiltersChanged(val filters: SearchFilters) : SearchEventV2
    data object ClearFilters : SearchEventV2
    data class TagQueryChanged(val query: String) : SearchEventV2
    data class TagSuggestionsLoaded(val query: String, val tags: List<String>) : SearchEventV2

    data object LoadMore : SearchEventV2
    data object Retry : SearchEventV2

    data class Loaded(
        val append: Boolean = false,
        val topics: List<SearchTopicV2> = emptyList(),
        val posts: List<SearchPostV2> = emptyList(),
        val users: List<SearchUserV2> = emptyList(),
        val channels: List<SearchChannelV2> = emptyList(),
        val tags: List<SearchTagV2> = emptyList(),
        val issues: List<SearchSourceIssueV2> = emptyList(),
        val tokens: Map<String, PageToken> = emptyMap(),
        val hasMore: Boolean = false,
        /** Tab this page belongs to; null means the tab did not change while loading. */
        val tab: SearchTabV2? = null,
    ) : SearchEventV2

    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : SearchEventV2

    data class SuggestionsLoaded(
        val query: String,
        val suggestions: List<SearchSuggestionV2>,
    ) : SearchEventV2

    data class SuggestionsFailed(val query: String) : SearchEventV2
    data object DismissSuggestions : SearchEventV2

    data class RecentLoaded(val terms: List<String>) : SearchEventV2
    data class RecentFailed(val message: String) : SearchEventV2
    data object RefreshRecent : SearchEventV2
    data object ClearRecent : SearchEventV2
    data object RecentCleared : SearchEventV2
    data class ClearRecentFailed(val message: String) : SearchEventV2

    data class RecentClicked(val term: String) : SearchEventV2

    /** Deletes exactly one term from the local history. */
    data class RemoveRecent(val term: String) : SearchEventV2
    data class SuggestionClicked(val text: String) : SearchEventV2

    data class MoveSelection(val delta: Int) : SearchEventV2
    data object ClearSelection : SearchEventV2
    data class ActivateRow(val row: SearchRowV2) : SearchEventV2

    /** The 「跳转到 No.x」 offer was accepted; opens the thread at that floor. */
    data object ActivateJump : SearchEventV2

    data object DismissBanner : SearchEventV2
}

/** One-shot side effects executed by [SearchStoreV2]; the reducer itself stays pure. */
sealed interface SearchEffectV2 {
    data class Load(
        val request: SearchRequestV2,
        val append: Boolean,
    ) : SearchEffectV2

    data class LoadSuggestions(val sourceId: String?, val query: String) : SearchEffectV2
    data class LoadTagSuggestions(
        val sourceId: String?,
        val query: String,
        /** Category the panel is scoping to, forwarded so the suggestion list matches. */
        val categorySlug: String? = null,
    ) : SearchEffectV2
    data class LoadRecent(val sourceId: String?) : SearchEffectV2
    data class ClearRecent(val sourceId: String?) : SearchEffectV2
    data class RemoveRecent(val sourceId: String?, val term: String) : SearchEffectV2
    data class ProbeSemantic(val sourceId: String) : SearchEffectV2

    data class OpenThread(val sourceId: String, val topicId: String) : SearchEffectV2
    data class OpenUser(val sourceId: String, val userId: String) : SearchEffectV2
    data class OpenChannel(val sourceId: String, val channelId: String) : SearchEffectV2
    data class OpenFloor(val sourceId: String, val topicId: String, val floor: Long) : SearchEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class SearchReductionV2(
    val state: SearchStateV2,
    val effects: List<SearchEffectV2> = emptyList(),
)

/**
 * Pure Search reducer: submit/draft, tab and source scope, sort/mode/filters, per-tab
 * paging with dedupe, per-source issues and keyboard selection. I/O is returned as
 * [SearchEffectV2].
 *
 * Two invariants the tests pin:
 * - a query change never discards rows that still match the submitted query, and
 * - a tab switch keeps every tab's cursor, so returning to a tab resumes where it was.
 */
object SearchReducerV2 {

    fun reduce(state: SearchStateV2, event: SearchEventV2): SearchReductionV2 = when (event) {
        is SearchEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is SearchEventV2.LocalSearchAvailable ->
            state.copy(hasLocalCapability = event.available).reduction()
        is SearchEventV2.QueryChanged -> onQueryChanged(state, event.query)
        SearchEventV2.Submit -> submit(state)
        SearchEventV2.ClearQuery -> onQueryChanged(state, "")
        is SearchEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        is SearchEventV2.SelectTab -> onSelectTab(state, event.tab)
        is SearchEventV2.SelectSort -> SearchControlsReducerV2.onSelectSort(state, event.sort)
        is SearchEventV2.SelectMode -> SearchControlsReducerV2.onSelectMode(state, event.mode)
        SearchEventV2.ToggleFilters -> state.copy(filtersOpen = !state.filtersOpen).reduction()
        is SearchEventV2.FiltersChanged -> SearchControlsReducerV2.onFiltersChanged(state, event.filters)
        SearchEventV2.ClearFilters -> SearchControlsReducerV2.onFiltersChanged(state, SearchFilters())
        is SearchEventV2.TagQueryChanged -> SearchControlsReducerV2.onTagQueryChanged(state, event.query)
        is SearchEventV2.TagSuggestionsLoaded ->
            SearchControlsReducerV2.onTagSuggestionsLoaded(state, event.tags)
        SearchEventV2.LoadMore -> onLoadMore(state)
        SearchEventV2.Retry -> retry(state)
        is SearchEventV2.Loaded -> onLoaded(state, event)
        is SearchEventV2.LoadFailed -> onLoadFailed(state, event)
        is SearchEventV2.SuggestionsLoaded -> onSuggestionsLoaded(state, event)
        is SearchEventV2.SuggestionsFailed -> state.copy(
            suggestions = if (event.query.trim() == state.query.trim()) emptyList() else state.suggestions,
        ).reduction()

        SearchEventV2.DismissSuggestions -> state.copy(suggestions = emptyList()).reduction()
        is SearchEventV2.RecentLoaded -> state.copy(recentSearches = event.terms).reduction()
        is SearchEventV2.RecentFailed -> state.copy(
            bannerMessage = "无法读取最近搜索：${event.message}",
        ).reduction()

        SearchEventV2.RefreshRecent -> state.reduction(
            SearchEffectV2.LoadRecent(state.selectedSourceId),
        )

        SearchEventV2.ClearRecent -> state.reduction(
            SearchEffectV2.ClearRecent(state.selectedSourceId),
        )

        SearchEventV2.RecentCleared -> state.copy(recentSearches = emptyList()).reduction()
        is SearchEventV2.ClearRecentFailed -> state.copy(
            bannerMessage = event.message,
        ).reduction()

        is SearchEventV2.RecentClicked -> searchFor(state, event.term)
        is SearchEventV2.RemoveRecent -> onRemoveRecent(state, event.term)
        is SearchEventV2.SuggestionClicked -> searchFor(state, event.text)
        is SearchEventV2.MoveSelection -> SearchSelectionReducerV2.moveSelection(state, event.delta)
        SearchEventV2.ClearSelection -> state.copy(selectedIndex = -1).reduction()
        is SearchEventV2.ActivateRow -> SearchSelectionReducerV2.activate(state, event.row)
        SearchEventV2.ActivateJump -> SearchControlsReducerV2.onActivateJump(state)
        SearchEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
    }

    private fun onSourcesLoaded(
        state: SearchStateV2,
        event: SearchEventV2.SourcesLoaded,
    ): SearchReductionV2 {
        val selected = state.selectedSourceId?.takeIf { id -> event.sources.any { it.id == id } }
        val next = state.copy(sources = event.sources, selectedSourceId = selected)
        // A newly discovered semantic source must be probed before the mode can be offered.
        val probes = event.sources
            .filter { !it.localOnly && !it.supportsSemantic }
            .map { SearchEffectV2.ProbeSemantic(it.id) }
        if (selected == state.selectedSourceId) return next.reduction(*probes.toTypedArray())
        if (state.submittedQuery.isBlank()) return next.reduction(*probes.toTypedArray())
        return next.copy(
            phase = SearchPhaseV2.Loading,
            sourceTokens = emptyMap(),
            tabTokens = emptyMap(),
            topics = emptyList(),
            posts = emptyList(),
            users = emptyList(),
            channels = emptyList(),
            tags = emptyList(),
            issues = emptyList(),
            errorMessage = null,
        ).reduction(
            *probes.toTypedArray(),
            SearchEffectV2.Load(SearchControlsReducerV2.firstPageRequest(next), append = false),
        )
    }

    /**
     * Deletes one history term.
     *
     * The row disappears at once and the store reloads the list afterwards, so a failed
     * delete is corrected by the reload instead of silently kept.
     */
    private fun onRemoveRecent(state: SearchStateV2, term: String): SearchReductionV2 =
        state.copy(recentSearches = state.recentSearches - term).reduction(
            SearchEffectV2.RemoveRecent(state.selectedSourceId, term),
        )

    private fun onQueryChanged(state: SearchStateV2, text: String): SearchReductionV2 {
        val trimmed = text.trim()
        val base = state.copy(
            query = text,
            selectedIndex = -1,
            suggestions = emptyList(),
            errorMessage = null,
            jumpOffer = SearchControlsReducerV2.jumpOfferFor(state, trimmed),
        )
        if (trimmed.isBlank()) {
            return base.copy(
                submittedQuery = "",
                phase = SearchPhaseV2.Idle,
                topics = emptyList(),
                posts = emptyList(),
                users = emptyList(),
                channels = emptyList(),
                tags = emptyList(),
                issues = emptyList(),
                sourceTokens = emptyMap(),
                tabTokens = emptyMap(),
                tabsWithMore = emptySet(),
                hasMore = false,
                bannerMessage = null,
            ).reduction()
        }
        if (trimmed == state.submittedQuery) return base.reduction()
        return base.reduction(
            SearchEffectV2.LoadSuggestions(state.selectedSourceId, trimmed),
        )
    }

    private fun submit(state: SearchStateV2): SearchReductionV2 {
        val query = state.query.trim()
        if (query.isBlank()) return state.reduction()
        return searchFor(state, query)
    }

    private fun retry(state: SearchStateV2): SearchReductionV2 {
        val query = state.submittedQuery
        if (query.isBlank()) return state.reduction()
        return state.copy(
            phase = SearchPhaseV2.Loading,
            errorMessage = null,
            bannerMessage = null,
            issues = emptyList(),
            selectedIndex = -1,
        ).reduction(
            SearchEffectV2.Load(SearchControlsReducerV2.firstPageRequest(state), append = false),
        )
    }

    private fun onSelectSource(
        state: SearchStateV2,
        sourceId: String?,
    ): SearchReductionV2 {
        val next = state.copy(selectedSourceId = sourceId, selectedIndex = -1)
        if (state.submittedQuery.isBlank()) return next.reduction()
        val reloading = SearchControlsReducerV2.resetFor(next).copy(phase = SearchPhaseV2.Loading)
        return reloading.reduction(
            SearchEffectV2.Load(SearchControlsReducerV2.firstPageRequest(reloading), append = false),
        )
    }

    private fun onSelectTab(state: SearchStateV2, tab: SearchTabV2): SearchReductionV2 {
        if (tab == state.tab) return state.reduction()
        val switched = state.copy(tab = tab, selectedIndex = -1)
        // A tab with its own cursor resumes from it; a tab never visited starts over.
        if (state.submittedQuery.isBlank() || switched.currentTokens.isNotEmpty()) {
            return switched.reduction()
        }
        if (switched.currentHasMore.not() && state.count(tab) > 0) return switched.reduction()
        return switched.copy(phase = SearchPhaseV2.Loading).reduction(
            SearchEffectV2.Load(SearchControlsReducerV2.firstPageRequest(switched), append = false),
        )
    }

    private fun onLoadMore(state: SearchStateV2): SearchReductionV2 {
        if (state.submittedQuery.isBlank() ||
            !state.currentHasMore ||
            state.phase != SearchPhaseV2.Ready
        ) {
            return state.reduction()
        }
        return state.copy(phase = SearchPhaseV2.LoadingMore).reduction(
            SearchEffectV2.Load(
                request = SearchRequestV2(
                    sourceId = state.selectedSourceId,
                    query = state.submittedQuery,
                    tab = state.tab,
                    sort = state.sort,
                    mode = state.mode,
                    filters = state.filters,
                    tokens = state.currentTokens,
                ),
                append = true,
            ),
        )
    }

    private fun onLoaded(
        state: SearchStateV2,
        event: SearchEventV2.Loaded,
    ): SearchReductionV2 {
        val append = event.append
        // Paging merges section lists, so an index alone can point at a different row
        // after new topics arrive. Preserve the selected row by key, then re-index.
        val selectedKey = if (append) state.selectedRow?.key else null
        // A continuation replaces the tab's cursor with what this page returned: a source
        // that answered without a next page is exhausted and must drop out, otherwise the
        // footer would keep offering 加载更多 forever.
        val tokens = event.tokens
        val next = state.copy(
            topics = if (append) state.topics.mergeByKey(event.topics) { it.key } else event.topics,
            posts = if (append) state.posts.mergeByKey(event.posts) { it.key } else event.posts,
            users = if (append) state.users.mergeByKey(event.users) { it.key } else event.users,
            channels = if (append) state.channels.mergeByKey(event.channels) { it.key } else event.channels,
            tags = if (append) state.tags.mergeByKey(event.tags) { it.key } else event.tags,
            issues = event.issues,
            phase = SearchPhaseV2.Ready,
            sourceTokens = if (state.tab == SearchTabV2.All) tokens else state.sourceTokens,
            tabTokens = if (state.tab == SearchTabV2.All) {
                state.tabTokens
            } else {
                state.tabTokens + (state.tab to tokens)
            },
            tabsWithMore = if (event.hasMore) {
                state.tabsWithMore + state.tab
            } else {
                state.tabsWithMore - state.tab
            },
            hasMore = if (state.tab == SearchTabV2.All) event.hasMore else state.hasMore,
            errorMessage = null,
            bannerMessage = null,
        )
        val restored = if (selectedKey == null) {
            -1
        } else {
            next.visibleRows.indexOfFirst { it.key == selectedKey }
        }
        return next.copy(selectedIndex = restored).reduction()
    }

    private fun onLoadFailed(
        state: SearchStateV2,
        event: SearchEventV2.LoadFailed,
    ): SearchReductionV2 {
        if (event.append && event.staleToken) {
            val reset = SearchControlsReducerV2.resetFor(state).copy(
                phase = SearchPhaseV2.Loading,
                bannerMessage = "搜索分页已过期，正在从第一页重新加载",
                selectedIndex = -1,
            )
            return reset.reduction(
                SearchEffectV2.Load(SearchControlsReducerV2.firstPageRequest(reset), append = false),
            )
        }
        if (event.append) {
            return state.copy(
                phase = SearchPhaseV2.Ready,
                bannerMessage = "加载更多失败：${event.message}",
            ).reduction()
        }
        return if (state.resultsEmpty) {
            state.copy(
                phase = SearchPhaseV2.Ready,
                errorMessage = event.message,
            ).reduction()
        } else {
            state.copy(
                phase = SearchPhaseV2.Ready,
                bannerMessage = event.message,
            ).reduction()
        }
    }

    private fun onSuggestionsLoaded(
        state: SearchStateV2,
        event: SearchEventV2.SuggestionsLoaded,
    ): SearchReductionV2 {
        val trimmed = event.query.trim()
        if (trimmed != state.query.trim() || trimmed == state.submittedQuery) {
            return state.reduction()
        }
        return state.copy(suggestions = event.suggestions).reduction()
    }

    /** Every explicit search (submit, recent, suggestion, tag) resets paging. */
    internal fun searchFor(
        state: SearchStateV2,
        term: String,
        tab: SearchTabV2 = state.tab,
    ): SearchReductionV2 {
        val query = term.trim()
        if (query.isBlank()) return state.reduction()
        val next = SearchControlsReducerV2.resetFor(
            state.copy(
                query = query,
                submittedQuery = query,
                tab = tab,
                suggestions = emptyList(),
                jumpOffer = SearchControlsReducerV2.jumpOfferFor(state, query),
            ),
        ).copy(phase = SearchPhaseV2.Loading)
        return next.reduction(
            SearchEffectV2.Load(SearchControlsReducerV2.firstPageRequest(next), append = false),
        )
    }

}

internal fun SearchStateV2.reduction(vararg effects: SearchEffectV2): SearchReductionV2 =
    SearchReductionV2(this, effects.toList())

private fun <T> List<T>.mergeByKey(incoming: List<T>, key: (T) -> String): List<T> {
    if (incoming.isEmpty()) return this
    val existing = mapTo(HashSet()) { key(it) }
    val appended = incoming.filter { existing.add(key(it)) }
    return if (appended.isEmpty()) this else this + appended
}
