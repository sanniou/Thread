package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [SearchReducer]. */
sealed interface SearchEvent {
    data class SourcesLoaded(val sources: List<SearchSource>) : SearchEvent

    /** The cache repository answered; 本地缓存 becomes a selectable mode. */
    data class LocalSearchAvailable(val available: Boolean) : SearchEvent

    data class QueryChanged(val query: String) : SearchEvent
    data object Submit : SearchEvent
    data object ClearQuery : SearchEvent

    data class SelectSource(val sourceId: String?) : SearchEvent
    data class SelectTab(val tab: SearchTab) : SearchEvent

    /** Chooses an ordering; ignored when the scope does not declare it. */
    data class SelectSort(val sort: SearchSort) : SearchEvent

    /** Chooses a result mode; ignored when the scope cannot serve it. */
    data class SelectMode(val mode: SearchMode) : SearchEvent

    data object ToggleFilters : SearchEvent
    data class FiltersChanged(val filters: SearchFilters) : SearchEvent
    data object ClearFilters : SearchEvent
    data class TagQueryChanged(val query: String) : SearchEvent
    data class TagSuggestionsLoaded(val query: String, val tags: List<String>) : SearchEvent

    data object LoadMore : SearchEvent
    data object Retry : SearchEvent

    data class Loaded(
        val append: Boolean = false,
        val topics: List<SearchTopic> = emptyList(),
        val posts: List<SearchPost> = emptyList(),
        val users: List<SearchUser> = emptyList(),
        val channels: List<SearchChannel> = emptyList(),
        val tags: List<SearchTag> = emptyList(),
        val issues: List<SearchSourceIssue> = emptyList(),
        val tokens: Map<String, PageToken> = emptyMap(),
        val hasMore: Boolean = false,
        /** Tab this page belongs to; null means the tab did not change while loading. */
        val tab: SearchTab? = null,
    ) : SearchEvent

    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : SearchEvent

    data class SuggestionsLoaded(
        val query: String,
        val suggestions: List<SearchSuggestion>,
    ) : SearchEvent

    data class SuggestionsFailed(val query: String) : SearchEvent
    data object DismissSuggestions : SearchEvent

    data class RecentLoaded(val terms: List<String>) : SearchEvent
    data class RecentFailed(val message: String) : SearchEvent
    data object RefreshRecent : SearchEvent
    data object ClearRecent : SearchEvent
    data object RecentCleared : SearchEvent
    data class ClearRecentFailed(val message: String) : SearchEvent

    data class RecentClicked(val term: String) : SearchEvent

    /** Deletes exactly one term from the local history. */
    data class RemoveRecent(val term: String) : SearchEvent
    data class SuggestionClicked(val text: String) : SearchEvent

    data class MoveSelection(val delta: Int) : SearchEvent
    data object ClearSelection : SearchEvent
    data class ActivateRow(val row: SearchRow) : SearchEvent

    /** The 「跳转到 No.x」 offer was accepted; opens the thread at that floor. */
    data object ActivateJump : SearchEvent

    data object DismissBanner : SearchEvent
}

/** One-shot side effects executed by [SearchStore]; the reducer itself stays pure. */
sealed interface SearchEffect {
    data class Load(
        val request: SearchRequest,
        val append: Boolean,
    ) : SearchEffect

    data class LoadSuggestions(val sourceId: String?, val query: String) : SearchEffect
    data class LoadTagSuggestions(
        val sourceId: String?,
        val query: String,
        /** Category the panel is scoping to, forwarded so the suggestion list matches. */
        val categorySlug: String? = null,
    ) : SearchEffect
    data class LoadRecent(val sourceId: String?) : SearchEffect
    data class ClearRecent(val sourceId: String?) : SearchEffect
    data class RemoveRecent(val sourceId: String?, val term: String) : SearchEffect
    data class ProbeSemantic(val sourceId: String) : SearchEffect

    data class OpenThread(val sourceId: String, val topicId: String) : SearchEffect
    data class OpenUser(val sourceId: String, val userId: String) : SearchEffect
    data class OpenChannel(val sourceId: String, val channelId: String) : SearchEffect
    data class OpenFloor(val sourceId: String, val topicId: String, val floor: Long) : SearchEffect
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class SearchReduction(
    val state: SearchState,
    val effects: List<SearchEffect> = emptyList(),
)

/**
 * Pure Search reducer: submit/draft, tab and source scope, sort/mode/filters, per-tab
 * paging with dedupe, per-source issues and keyboard selection. I/O is returned as
 * [SearchEffect].
 *
 * Two invariants the tests pin:
 * - a query change never discards rows that still match the submitted query, and
 * - a tab switch keeps every tab's cursor, so returning to a tab resumes where it was.
 */
object SearchReducer {

    fun reduce(state: SearchState, event: SearchEvent): SearchReduction = when (event) {
        is SearchEvent.SourcesLoaded -> onSourcesLoaded(state, event)
        is SearchEvent.LocalSearchAvailable ->
            state.copy(hasLocalCapability = event.available).reduction()
        is SearchEvent.QueryChanged -> onQueryChanged(state, event.query)
        SearchEvent.Submit -> submit(state)
        SearchEvent.ClearQuery -> onQueryChanged(state, "")
        is SearchEvent.SelectSource -> onSelectSource(state, event.sourceId)
        is SearchEvent.SelectTab -> onSelectTab(state, event.tab)
        is SearchEvent.SelectSort -> SearchControlsReducer.onSelectSort(state, event.sort)
        is SearchEvent.SelectMode -> SearchControlsReducer.onSelectMode(state, event.mode)
        SearchEvent.ToggleFilters -> state.copy(filtersOpen = !state.filtersOpen).reduction()
        is SearchEvent.FiltersChanged -> SearchControlsReducer.onFiltersChanged(state, event.filters)
        SearchEvent.ClearFilters -> SearchControlsReducer.onFiltersChanged(state, SearchFilters())
        is SearchEvent.TagQueryChanged -> SearchControlsReducer.onTagQueryChanged(state, event.query)
        is SearchEvent.TagSuggestionsLoaded ->
            SearchControlsReducer.onTagSuggestionsLoaded(state, event.tags)
        SearchEvent.LoadMore -> onLoadMore(state)
        SearchEvent.Retry -> retry(state)
        is SearchEvent.Loaded -> onLoaded(state, event)
        is SearchEvent.LoadFailed -> onLoadFailed(state, event)
        is SearchEvent.SuggestionsLoaded -> onSuggestionsLoaded(state, event)
        is SearchEvent.SuggestionsFailed -> state.copy(
            suggestions = if (event.query.trim() == state.query.trim()) emptyList() else state.suggestions,
        ).reduction()

        SearchEvent.DismissSuggestions -> state.copy(suggestions = emptyList()).reduction()
        is SearchEvent.RecentLoaded -> state.copy(recentSearches = event.terms).reduction()
        is SearchEvent.RecentFailed -> state.copy(
            bannerMessage = "无法读取最近搜索：${event.message}",
        ).reduction()

        SearchEvent.RefreshRecent -> state.reduction(
            SearchEffect.LoadRecent(state.selectedSourceId),
        )

        SearchEvent.ClearRecent -> state.reduction(
            SearchEffect.ClearRecent(state.selectedSourceId),
        )

        SearchEvent.RecentCleared -> state.copy(recentSearches = emptyList()).reduction()
        is SearchEvent.ClearRecentFailed -> state.copy(
            bannerMessage = event.message,
        ).reduction()

        is SearchEvent.RecentClicked -> searchFor(state, event.term)
        is SearchEvent.RemoveRecent -> onRemoveRecent(state, event.term)
        is SearchEvent.SuggestionClicked -> searchFor(state, event.text)
        is SearchEvent.MoveSelection -> SearchSelectionReducer.moveSelection(state, event.delta)
        SearchEvent.ClearSelection -> state.copy(selectedIndex = -1).reduction()
        is SearchEvent.ActivateRow -> SearchSelectionReducer.activate(state, event.row)
        SearchEvent.ActivateJump -> SearchControlsReducer.onActivateJump(state)
        SearchEvent.DismissBanner -> state.copy(bannerMessage = null).reduction()
    }

    private fun onSourcesLoaded(
        state: SearchState,
        event: SearchEvent.SourcesLoaded,
    ): SearchReduction {
        val selected = state.selectedSourceId?.takeIf { id -> event.sources.any { it.id == id } }
        val next = state.copy(sources = event.sources, selectedSourceId = selected)
        // A newly discovered semantic source must be probed before the mode can be offered.
        val probes = event.sources
            .filter { !it.localOnly && !it.supportsSemantic }
            .map { SearchEffect.ProbeSemantic(it.id) }
        if (selected == state.selectedSourceId) return next.reduction(*probes.toTypedArray())
        if (state.submittedQuery.isBlank()) return next.reduction(*probes.toTypedArray())
        return next.copy(
            phase = SearchPhase.Loading,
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
            SearchEffect.Load(SearchControlsReducer.firstPageRequest(next), append = false),
        )
    }

    /**
     * Deletes one history term.
     *
     * The row disappears at once and the store reloads the list afterwards, so a failed
     * delete is corrected by the reload instead of silently kept.
     */
    private fun onRemoveRecent(state: SearchState, term: String): SearchReduction =
        state.copy(recentSearches = state.recentSearches - term).reduction(
            SearchEffect.RemoveRecent(state.selectedSourceId, term),
        )

    private fun onQueryChanged(state: SearchState, text: String): SearchReduction {
        val trimmed = text.trim()
        val base = state.copy(
            query = text,
            selectedIndex = -1,
            suggestions = emptyList(),
            errorMessage = null,
            jumpOffer = SearchControlsReducer.jumpOfferFor(state, trimmed),
        )
        if (trimmed.isBlank()) {
            return base.copy(
                submittedQuery = "",
                phase = SearchPhase.Idle,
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
            SearchEffect.LoadSuggestions(state.selectedSourceId, trimmed),
        )
    }

    private fun submit(state: SearchState): SearchReduction {
        val query = state.query.trim()
        if (query.isBlank()) return state.reduction()
        return searchFor(state, query)
    }

    private fun retry(state: SearchState): SearchReduction {
        val query = state.submittedQuery
        if (query.isBlank()) return state.reduction()
        return state.copy(
            phase = SearchPhase.Loading,
            errorMessage = null,
            bannerMessage = null,
            issues = emptyList(),
            selectedIndex = -1,
        ).reduction(
            SearchEffect.Load(SearchControlsReducer.firstPageRequest(state), append = false),
        )
    }

    private fun onSelectSource(
        state: SearchState,
        sourceId: String?,
    ): SearchReduction {
        val next = state.copy(selectedSourceId = sourceId, selectedIndex = -1)
        if (state.submittedQuery.isBlank()) return next.reduction()
        val reloading = SearchControlsReducer.resetFor(next).copy(phase = SearchPhase.Loading)
        return reloading.reduction(
            SearchEffect.Load(SearchControlsReducer.firstPageRequest(reloading), append = false),
        )
    }

    private fun onSelectTab(state: SearchState, tab: SearchTab): SearchReduction {
        if (tab == state.tab) return state.reduction()
        val switched = state.copy(tab = tab, selectedIndex = -1)
        // A tab with its own cursor resumes from it; a tab never visited starts over.
        if (state.submittedQuery.isBlank() || switched.currentTokens.isNotEmpty()) {
            return switched.reduction()
        }
        if (switched.currentHasMore.not() && state.count(tab) > 0) return switched.reduction()
        return switched.copy(phase = SearchPhase.Loading).reduction(
            SearchEffect.Load(SearchControlsReducer.firstPageRequest(switched), append = false),
        )
    }

    private fun onLoadMore(state: SearchState): SearchReduction {
        if (state.submittedQuery.isBlank() ||
            !state.currentHasMore ||
            state.phase != SearchPhase.Ready
        ) {
            return state.reduction()
        }
        return state.copy(phase = SearchPhase.LoadingMore).reduction(
            SearchEffect.Load(
                request = SearchRequest(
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
        state: SearchState,
        event: SearchEvent.Loaded,
    ): SearchReduction {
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
            phase = SearchPhase.Ready,
            sourceTokens = if (state.tab == SearchTab.All) tokens else state.sourceTokens,
            tabTokens = if (state.tab == SearchTab.All) {
                state.tabTokens
            } else {
                state.tabTokens + (state.tab to tokens)
            },
            tabsWithMore = if (event.hasMore) {
                state.tabsWithMore + state.tab
            } else {
                state.tabsWithMore - state.tab
            },
            hasMore = if (state.tab == SearchTab.All) event.hasMore else state.hasMore,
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
        state: SearchState,
        event: SearchEvent.LoadFailed,
    ): SearchReduction {
        if (event.append && event.staleToken) {
            val reset = SearchControlsReducer.resetFor(state).copy(
                phase = SearchPhase.Loading,
                bannerMessage = "搜索分页已过期，正在从第一页重新加载",
                selectedIndex = -1,
            )
            return reset.reduction(
                SearchEffect.Load(SearchControlsReducer.firstPageRequest(reset), append = false),
            )
        }
        if (event.append) {
            return state.copy(
                phase = SearchPhase.Ready,
                bannerMessage = "加载更多失败：${event.message}",
            ).reduction()
        }
        return if (state.resultsEmpty) {
            state.copy(
                phase = SearchPhase.Ready,
                errorMessage = event.message,
            ).reduction()
        } else {
            state.copy(
                phase = SearchPhase.Ready,
                bannerMessage = event.message,
            ).reduction()
        }
    }

    private fun onSuggestionsLoaded(
        state: SearchState,
        event: SearchEvent.SuggestionsLoaded,
    ): SearchReduction {
        val trimmed = event.query.trim()
        if (trimmed != state.query.trim() || trimmed == state.submittedQuery) {
            return state.reduction()
        }
        return state.copy(suggestions = event.suggestions).reduction()
    }

    /** Every explicit search (submit, recent, suggestion, tag) resets paging. */
    internal fun searchFor(
        state: SearchState,
        term: String,
        tab: SearchTab = state.tab,
    ): SearchReduction {
        val query = term.trim()
        if (query.isBlank()) return state.reduction()
        val next = SearchControlsReducer.resetFor(
            state.copy(
                query = query,
                submittedQuery = query,
                tab = tab,
                suggestions = emptyList(),
                jumpOffer = SearchControlsReducer.jumpOfferFor(state, query),
            ),
        ).copy(phase = SearchPhase.Loading)
        return next.reduction(
            SearchEffect.Load(SearchControlsReducer.firstPageRequest(next), append = false),
        )
    }

}

internal fun SearchState.reduction(vararg effects: SearchEffect): SearchReduction =
    SearchReduction(this, effects.toList())

private fun <T> List<T>.mergeByKey(incoming: List<T>, key: (T) -> String): List<T> {
    if (incoming.isEmpty()) return this
    val existing = mapTo(HashSet()) { key(it) }
    val appended = incoming.filter { existing.add(key(it)) }
    return if (appended.isEmpty()) this else this + appended
}
