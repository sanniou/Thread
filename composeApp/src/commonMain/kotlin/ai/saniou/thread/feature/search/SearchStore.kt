package ai.saniou.thread.feature.search

import ai.saniou.thread.data.paging.InvalidPageToken
import ai.saniou.thread.data.paging.StalePageToken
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
 * Executes [SearchEffect]s and owns Search state.
 *
 * A generation token drops a page that lands after the user changed the query,
 * tab or source scope. Suggestion reads are debounced and cancelled by the next
 * keystroke; a stale suggestion response is ignored by the reducer as well.
 *
 * Per-tab paging is the store's job too: a [SearchEffect.Load] carries the whole
 * [SearchRequest] (tab, sort, mode, filters, tokens), so the adapter never has to guess
 * which tab a cursor belongs to, and the generation counter still drops a page that
 * arrives after a tab switch.
 */
class SearchStore(
    private val dependencies: SearchDependencies,
    private val scope: CoroutineScope,
    initialState: SearchState = SearchState(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SearchState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var suggestJob: Job? = null
    private var tagSuggestJob: Job? = null
    private var recentJob: Job? = null
    private val probeJobs = mutableMapOf<String, Job>()
    private var generation: Int = 0
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val sources = runCatching { dependencies.sources() }.getOrDefault(emptyList())
            dispatch(SearchEvent.SourcesLoaded(sources))
            dispatch(
                SearchEvent.LocalSearchAvailable(
                    runCatching { dependencies.hasLocalSearch() }.getOrDefault(false),
                ),
            )
        }
        dispatch(SearchEvent.RefreshRecent)
        if (mutableState.value.submittedQuery.isNotBlank()) {
            dispatch(SearchEvent.Retry)
        }
    }

    fun stop() {
        loadJob?.cancel()
        suggestJob?.cancel()
        tagSuggestJob?.cancel()
        recentJob?.cancel()
        probeJobs.values.forEach { it.cancel() }
        probeJobs.clear()
        loadJob = null
        suggestJob = null
        tagSuggestJob = null
        recentJob = null
    }

    fun dispatch(event: SearchEvent) {
        // Clearing the field returns the page to Idle; an in-flight page for the
        // old query must not repopulate rows behind that idle pane.
        if ((event is SearchEvent.QueryChanged && event.query.isBlank()) ||
            event == SearchEvent.ClearQuery
        ) {
            loadJob?.cancel()
            generation += 1
        }
        val reduction = SearchReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SearchEffect) {
        when (effect) {
            is SearchEffect.Load -> load(effect)
            is SearchEffect.LoadSuggestions -> loadSuggestions(effect)
            is SearchEffect.LoadTagSuggestions -> loadTagSuggestions(effect)
            is SearchEffect.LoadRecent -> loadRecent(effect.sourceId)
            is SearchEffect.ClearRecent -> clearRecent(effect.sourceId)
            is SearchEffect.RemoveRecent -> removeRecent(effect.sourceId, effect.term)
            is SearchEffect.ProbeSemantic -> probeSemantic(effect.sourceId)
            is SearchEffect.OpenThread -> dependencies.openThread(effect.sourceId, effect.topicId)
            is SearchEffect.OpenUser -> dependencies.openUser(effect.sourceId, effect.userId)
            is SearchEffect.OpenChannel -> dependencies.openChannel(effect.sourceId, effect.channelId)
            is SearchEffect.OpenFloor ->
                dependencies.openFloor(effect.sourceId, effect.topicId, effect.floor)
        }
    }

    private fun load(effect: SearchEffect.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.search(effect.request)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        SearchEvent.Loaded(
                            append = effect.append,
                            topics = page.topics,
                            posts = page.posts,
                            users = page.users,
                            channels = page.channels,
                            tags = page.tags,
                            issues = page.issues,
                            tokens = page.tokens,
                            hasMore = page.hasMore,
                            tab = effect.request.tab,
                        ),
                    )
                    if (!effect.append) {
                        // Only a page that actually ran records history, so a typo that
                        // failed does not push the previous term out of the list.
                        dependencies.recordRecent(
                            mutableState.value.selectedSourceId,
                            effect.request.query,
                        )
                        loadRecent(mutableState.value.selectedSourceId)
                    }
                },
                onFailure = { error ->
                    dispatch(
                        SearchEvent.LoadFailed(
                            message = error.message ?: "搜索失败",
                            append = effect.append,
                            staleToken = error is StalePageToken || error is InvalidPageToken,
                        ),
                    )
                },
            )
        }
    }

    private fun loadSuggestions(effect: SearchEffect.LoadSuggestions) {
        suggestJob?.cancel()
        val query = effect.query.trim()
        if (query.isBlank()) return
        suggestJob = scope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            if (mutableState.value.query.trim() != query) return@launch
            dependencies.suggest(effect.sourceId, query)
                .onSuccess { dispatch(SearchEvent.SuggestionsLoaded(query, it)) }
                .onFailure { dispatch(SearchEvent.SuggestionsFailed(query)) }
        }
    }

    private fun loadTagSuggestions(effect: SearchEffect.LoadTagSuggestions) {
        tagSuggestJob?.cancel()
        val query = effect.query.trim()
        tagSuggestJob = scope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            dependencies.suggestTags(effect.sourceId, query, effect.categorySlug)
                .onSuccess { dispatch(SearchEvent.TagSuggestionsLoaded(query, it)) }
                .onFailure { dispatch(SearchEvent.TagSuggestionsLoaded(query, emptyList())) }
        }
    }

    /**
     * One probe per source, cached by the adapter.
     *
     * A probe never fails the page: a source that answers false simply keeps the semantic
     * mode hidden, which is the honest outcome for a site without the plugin.
     */
    private fun probeSemantic(sourceId: String) {
        if (probeJobs[sourceId]?.isActive == true) return
        probeJobs[sourceId] = scope.launch {
            dependencies.probeSemantic(sourceId)
                .onSuccess { available ->
                    val current = mutableState.value
                    val updated = current.sources.map { source ->
                        if (source.id == sourceId && available) {
                            source.copy(supportsSemantic = true)
                        } else {
                            source
                        }
                    }
                    if (updated != current.sources) {
                        mutableState.value = current.copy(sources = updated)
                    }
                }
        }
    }

    private fun loadRecent(sourceId: String?) {
        recentJob?.cancel()
        recentJob = scope.launch {
            dependencies.recent(sourceId)
                .onSuccess { dispatch(SearchEvent.RecentLoaded(it)) }
                .onFailure { dispatch(SearchEvent.RecentFailed(it.message ?: "无法读取最近搜索")) }
        }
    }

    private fun removeRecent(sourceId: String?, term: String) {
        scope.launch {
            dependencies.removeRecent(sourceId, term)
                .onSuccess { loadRecent(sourceId) }
                .onFailure {
                    dispatch(
                        SearchEvent.ClearRecentFailed(
                            "删除最近搜索失败：${it.message ?: "未知错误"}",
                        ),
                    )
                    loadRecent(sourceId)
                }
        }
    }

    private fun clearRecent(sourceId: String?) {
        scope.launch {
            dependencies.clearRecent(sourceId)
                .onSuccess { dispatch(SearchEvent.RecentCleared) }
                .onFailure {
                    dispatch(SearchEvent.ClearRecentFailed("清除最近搜索失败：${it.message ?: "未知错误"}"))
                }
        }
    }
}
