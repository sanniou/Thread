package ai.saniou.thread.v2.search

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [SearchReducerV2]. */
sealed interface SearchEventV2 {
    data class SourcesLoaded(val sources: List<SearchSourceV2>) : SearchEventV2

    data class QueryChanged(val query: String) : SearchEventV2
    data object Submit : SearchEventV2
    data object ClearQuery : SearchEventV2

    data class SelectSource(val sourceId: String?) : SearchEventV2
    data class SelectTab(val tab: SearchTabV2) : SearchEventV2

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
    data class SuggestionClicked(val text: String) : SearchEventV2

    data class MoveSelection(val delta: Int) : SearchEventV2
    data object ClearSelection : SearchEventV2
    data class ActivateRow(val row: SearchRowV2) : SearchEventV2

    data object DismissBanner : SearchEventV2
}

/** One-shot side effects executed by [SearchStoreV2]; the reducer itself stays pure. */
sealed interface SearchEffectV2 {
    data class Load(
        val query: String,
        val sourceId: String?,
        val tokens: Map<String, PageToken>,
        val append: Boolean,
    ) : SearchEffectV2

    data class LoadSuggestions(val sourceId: String?, val query: String) : SearchEffectV2
    data class LoadRecent(val sourceId: String?) : SearchEffectV2
    data class ClearRecent(val sourceId: String?) : SearchEffectV2

    data class OpenThread(val sourceId: String, val topicId: String) : SearchEffectV2
    data class OpenUser(val sourceId: String, val userId: String) : SearchEffectV2
    data class OpenChannel(val sourceId: String, val channelId: String) : SearchEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class SearchReductionV2(
    val state: SearchStateV2,
    val effects: List<SearchEffectV2> = emptyList(),
)

/**
 * Pure Search reducer: submit/draft, tab and source scope, paging with dedupe,
 * per-source issues and keyboard selection. I/O is returned as [SearchEffectV2].
 */
object SearchReducerV2 {

    fun reduce(state: SearchStateV2, event: SearchEventV2): SearchReductionV2 = when (event) {
        is SearchEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is SearchEventV2.QueryChanged -> onQueryChanged(state, event.query)
        SearchEventV2.Submit -> submit(state)
        SearchEventV2.ClearQuery -> onQueryChanged(state, "")
        is SearchEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        is SearchEventV2.SelectTab -> state.copy(
            tab = event.tab,
            selectedIndex = -1,
        ).reduction()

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
        is SearchEventV2.SuggestionClicked -> searchFor(state, event.text)
        is SearchEventV2.MoveSelection -> moveSelection(state, event.delta)
        SearchEventV2.ClearSelection -> state.copy(selectedIndex = -1).reduction()
        is SearchEventV2.ActivateRow -> activate(state, event.row)
        SearchEventV2.DismissBanner -> state.copy(bannerMessage = null).reduction()
    }

    private fun onSourcesLoaded(
        state: SearchStateV2,
        event: SearchEventV2.SourcesLoaded,
    ): SearchReductionV2 {
        val selected = state.selectedSourceId?.takeIf { id -> event.sources.any { it.id == id } }
        val next = state.copy(sources = event.sources, selectedSourceId = selected)
        if (selected == state.selectedSourceId) return next.reduction()
        if (state.submittedQuery.isBlank()) return next.reduction()
        return next.copy(
            phase = SearchPhaseV2.Loading,
            sourceTokens = emptyMap(),
            topics = emptyList(),
            posts = emptyList(),
            users = emptyList(),
            channels = emptyList(),
            tags = emptyList(),
            issues = emptyList(),
            errorMessage = null,
        ).reduction(
            SearchEffectV2.Load(state.submittedQuery, selected, emptyMap(), append = false),
        )
    }

    private fun onQueryChanged(state: SearchStateV2, text: String): SearchReductionV2 {
        val trimmed = text.trim()
        val base = state.copy(
            query = text,
            selectedIndex = -1,
            suggestions = emptyList(),
            errorMessage = null,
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
            SearchEffectV2.Load(query, state.selectedSourceId, emptyMap(), append = false),
        )
    }

    private fun onSelectSource(
        state: SearchStateV2,
        sourceId: String?,
    ): SearchReductionV2 {
        val next = state.copy(selectedSourceId = sourceId, selectedIndex = -1)
        if (state.submittedQuery.isBlank()) return next.reduction()
        return next.copy(
            phase = SearchPhaseV2.Loading,
            sourceTokens = emptyMap(),
            topics = emptyList(),
            posts = emptyList(),
            users = emptyList(),
            channels = emptyList(),
            tags = emptyList(),
            issues = emptyList(),
            errorMessage = null,
            bannerMessage = null,
            suggestions = emptyList(),
        ).reduction(
            SearchEffectV2.Load(state.submittedQuery, sourceId, emptyMap(), append = false),
        )
    }

    private fun onLoadMore(state: SearchStateV2): SearchReductionV2 {
        if (state.submittedQuery.isBlank() ||
            !state.hasMore ||
            state.phase != SearchPhaseV2.Ready
        ) {
            return state.reduction()
        }
        return state.copy(phase = SearchPhaseV2.LoadingMore).reduction(
            SearchEffectV2.Load(
                query = state.submittedQuery,
                sourceId = state.selectedSourceId,
                tokens = state.sourceTokens,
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
        val next = state.copy(
            topics = if (append) state.topics.mergeByKey(event.topics) { it.key } else event.topics,
            posts = if (append) state.posts.mergeByKey(event.posts) { it.key } else event.posts,
            users = if (append) state.users.mergeByKey(event.users) { it.key } else event.users,
            channels = if (append) state.channels.mergeByKey(event.channels) { it.key } else event.channels,
            tags = if (append) state.tags.mergeByKey(event.tags) { it.key } else event.tags,
            issues = event.issues,
            phase = SearchPhaseV2.Ready,
            sourceTokens = event.tokens,
            hasMore = event.hasMore,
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
            val reset = state.copy(
                topics = emptyList(),
                posts = emptyList(),
                users = emptyList(),
                channels = emptyList(),
                tags = emptyList(),
                issues = emptyList(),
                phase = SearchPhaseV2.Loading,
                sourceTokens = emptyMap(),
                hasMore = true,
                errorMessage = null,
                bannerMessage = "搜索分页已过期，正在从第一页重新加载",
                selectedIndex = -1,
            )
            return reset.reduction(
                SearchEffectV2.Load(reset.submittedQuery, reset.selectedSourceId, emptyMap(), append = false),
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

    private fun moveSelection(state: SearchStateV2, delta: Int): SearchReductionV2 {
        val rows = state.visibleRows
        if (rows.isEmpty()) return state.copy(selectedIndex = -1).reduction()
        val current = state.selectedIndex
        val next = if (current !in rows.indices) {
            if (delta >= 0) 0 else rows.lastIndex
        } else {
            (current + delta).coerceIn(0, rows.lastIndex)
        }
        return state.copy(selectedIndex = next).reduction()
    }

    private fun activate(state: SearchStateV2, row: SearchRowV2): SearchReductionV2 = when (row) {
        is SearchRowV2.Topic -> state.reduction(
            SearchEffectV2.OpenThread(row.hit.sourceId, row.hit.id),
        )

        is SearchRowV2.Post -> state.reduction(
            SearchEffectV2.OpenThread(row.hit.sourceId, row.hit.topicId),
        )

        is SearchRowV2.User -> state.reduction(
            SearchEffectV2.OpenUser(row.hit.sourceId, row.hit.id),
        )

        is SearchRowV2.Channel -> state.reduction(
            SearchEffectV2.OpenChannel(row.hit.sourceId, row.hit.id),
        )

        is SearchRowV2.Tag -> searchFor(state, row.hit.tag)
    }

    /** Every explicit search (submit, recent, suggestion, tag) resets paging. */
    private fun searchFor(state: SearchStateV2, term: String): SearchReductionV2 {
        val query = term.trim()
        if (query.isBlank()) return state.reduction()
        val next = state.copy(
            query = query,
            submittedQuery = query,
            phase = SearchPhaseV2.Loading,
            sourceTokens = emptyMap(),
            hasMore = false,
            topics = emptyList(),
            posts = emptyList(),
            users = emptyList(),
            channels = emptyList(),
            tags = emptyList(),
            issues = emptyList(),
            errorMessage = null,
            bannerMessage = null,
            suggestions = emptyList(),
            selectedIndex = -1,
        )
        return next.reduction(
            SearchEffectV2.Load(query, state.selectedSourceId, emptyMap(), append = false),
        )
    }
}

private fun SearchStateV2.reduction(vararg effects: SearchEffectV2): SearchReductionV2 =
    SearchReductionV2(this, effects.toList())

private fun <T> List<T>.mergeByKey(incoming: List<T>, key: (T) -> String): List<T> {
    if (incoming.isEmpty()) return this
    val existing = mapTo(HashSet()) { key(it) }
    val appended = incoming.filter { existing.add(key(it)) }
    return if (appended.isEmpty()) this else this + appended
}
