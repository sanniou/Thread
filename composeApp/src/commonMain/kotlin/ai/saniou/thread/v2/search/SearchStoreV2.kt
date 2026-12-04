package ai.saniou.thread.v2.search

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How long the field must be quiet before remote suggestions are requested. */
private const val SUGGEST_DEBOUNCE_MS = 250L

/**
 * Executes [SearchEffectV2]s and owns Search state.
 *
 * A generation token drops a page that lands after the user changed the query,
 * tab or source scope. Suggestion reads are debounced and cancelled by the next
 * keystroke; a stale suggestion response is ignored by the reducer as well.
 */
class SearchStoreV2(
    private val dependencies: SearchDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SearchStateV2 = SearchStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SearchStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var suggestJob: Job? = null
    private var recentJob: Job? = null
    private var generation: Int = 0
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val sources = runCatching { dependencies.sources() }.getOrDefault(emptyList())
            dispatch(SearchEventV2.SourcesLoaded(sources))
        }
        dispatch(SearchEventV2.RefreshRecent)
        if (mutableState.value.submittedQuery.isNotBlank()) {
            dispatch(SearchEventV2.Retry)
        }
    }

    fun stop() {
        loadJob?.cancel()
        suggestJob?.cancel()
        recentJob?.cancel()
        loadJob = null
        suggestJob = null
        recentJob = null
    }

    fun dispatch(event: SearchEventV2) {
        // Clearing the field returns the page to Idle; an in-flight page for the
        // old query must not repopulate rows behind that idle pane.
        if ((event is SearchEventV2.QueryChanged && event.query.isBlank()) ||
            event == SearchEventV2.ClearQuery
        ) {
            loadJob?.cancel()
            generation += 1
        }
        val reduction = SearchReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SearchEffectV2) {
        when (effect) {
            is SearchEffectV2.Load -> load(effect)
            is SearchEffectV2.LoadSuggestions -> loadSuggestions(effect)
            is SearchEffectV2.LoadRecent -> loadRecent(effect.sourceId)
            is SearchEffectV2.ClearRecent -> clearRecent(effect.sourceId)
            is SearchEffectV2.OpenThread -> dependencies.openThread(effect.sourceId, effect.topicId)
            is SearchEffectV2.OpenUser -> dependencies.openUser(effect.sourceId, effect.userId)
            is SearchEffectV2.OpenChannel -> dependencies.openChannel(effect.sourceId, effect.channelId)
        }
    }

    private fun load(effect: SearchEffectV2.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.search(effect.sourceId, effect.query, effect.tokens)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        SearchEventV2.Loaded(
                            append = effect.append,
                            topics = page.topics,
                            posts = page.posts,
                            users = page.users,
                            channels = page.channels,
                            tags = page.tags,
                            issues = page.issues,
                            tokens = page.tokens,
                            hasMore = page.hasMore,
                        ),
                    )
                    if (!effect.append) loadRecent(mutableState.value.selectedSourceId)
                },
                onFailure = { error ->
                    dispatch(
                        SearchEventV2.LoadFailed(
                            message = error.message ?: "搜索失败",
                            append = effect.append,
                            staleToken = error is ai.saniou.thread.data.paging.StalePageToken ||
                                error is ai.saniou.thread.data.paging.InvalidPageToken,
                        ),
                    )
                },
            )
        }
    }

    private fun loadSuggestions(effect: SearchEffectV2.LoadSuggestions) {
        suggestJob?.cancel()
        val query = effect.query.trim()
        if (query.isBlank()) return
        suggestJob = scope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            if (mutableState.value.query.trim() != query) return@launch
            dependencies.suggest(effect.sourceId, query)
                .onSuccess { dispatch(SearchEventV2.SuggestionsLoaded(query, it)) }
                .onFailure { dispatch(SearchEventV2.SuggestionsFailed(query)) }
        }
    }

    private fun loadRecent(sourceId: String?) {
        recentJob?.cancel()
        recentJob = scope.launch {
            dependencies.recent(sourceId)
                .onSuccess { dispatch(SearchEventV2.RecentLoaded(it)) }
                .onFailure { dispatch(SearchEventV2.RecentFailed(it.message ?: "无法读取最近搜索")) }
        }
    }

    private fun clearRecent(sourceId: String?) {
        scope.launch {
            dependencies.clearRecent(sourceId)
                .onSuccess { dispatch(SearchEventV2.RecentCleared) }
                .onFailure {
                    dispatch(SearchEventV2.ClearRecentFailed("清除最近搜索失败：${it.message ?: "未知错误"}"))
                }
        }
    }
}
