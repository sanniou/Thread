package ai.saniou.thread.feature.reader

import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.paging.PageAnchor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Executes [ReaderEffect]s and owns the Reader state.
 *
 * The reducer stays pure. A generation token makes a slow page lose to a newer
 * query/retry, and each page carries the query it was loaded for so the reducer
 * can drop stale results. The source flow is restarted only by an explicit
 * [ReaderEffect.ReloadSources]; the scheduler flow is collected once per
 * [start] and every emission becomes [ReaderEvent.SchedulerStateLoaded].
 */
class ReaderStore(
    private val dependencies: ReaderDependencies,
    private val scope: CoroutineScope,
    initialState: ReaderState = ReaderState(),
    private val pageSize: Int = ReaderPageSize,
    private val searchDebounceMs: Long = ReaderSearchDebounceMs,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ReaderState> = mutableState.asStateFlow()

    private var sourcesJob: Job? = null
    private var schedulerJob: Job? = null
    private var loadJob: Job? = null
    private var countsJob: Job? = null
    private var searchJob: Job? = null
    private var loadGeneration: Int = 0
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        observeScheduler()
        dispatch(ReaderEvent.Start)
    }

    fun stop() {
        sourcesJob?.cancel()
        schedulerJob?.cancel()
        loadJob?.cancel()
        countsJob?.cancel()
        searchJob?.cancel()
        sourcesJob = null
        schedulerJob = null
        loadJob = null
        countsJob = null
        searchJob = null
        started = false
    }

    fun dispatch(event: ReaderEvent) {
        val reduction = ReaderReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ReaderEffect) {
        when (effect) {
            ReaderEffect.ReloadSources -> observeSources()
            is ReaderEffect.LoadPage -> loadPage(effect.query, effect.anchor, effect.append)
            is ReaderEffect.ApplySearch -> applySearch(effect.text)
            ReaderEffect.RefreshAll -> refreshAll()
            is ReaderEffect.RefreshSource -> refreshSource(effect.sourceId)
            ReaderEffect.RefreshDue -> refreshDueNow()
            is ReaderEffect.UpdateSourceRefresh -> updateSourceRefresh(effect)
            is ReaderEffect.SaveSource -> saveSource(effect.draft)
            is ReaderEffect.DeleteSource -> deleteSource(effect.sourceId)
            is ReaderEffect.Export -> export(effect.format)
            is ReaderEffect.Import -> import(effect.payload, effect.format)
            is ReaderEffect.CopyText -> dependencies.copyText(effect.text).fold(
                onSuccess = { dispatch(ReaderEvent.TransferCopied) },
                onFailure = { dispatch(ReaderEvent.TransferCopyFailed(it.message)) },
            )

            is ReaderEffect.OpenArticle -> dependencies.openArticle(effect.articleId)

            // The port owns the verdict: 「已复制」/「已分享」 is only claimed after the
            // platform surface accepted the request, with its own message when it did not.
            is ReaderEffect.CopyArticleLink ->
                dependencies.copyArticleLink(effect.link).fold(
                    onSuccess = { dispatch(ReaderEvent.ArticleLinkCopied) },
                    onFailure = { dispatch(ReaderEvent.ArticleLinkCopyFailed(it.message)) },
                )

            is ReaderEffect.ShareArticle ->
                dependencies.shareArticle(effect.title, effect.link).fold(
                    onSuccess = { dispatch(ReaderEvent.ArticleShared) },
                    onFailure = { dispatch(ReaderEvent.ArticleShareFailed(it.message)) },
                )
        }
    }

    private fun observeSources() {
        sourcesJob?.cancel()
        sourcesJob = scope.launch {
            dependencies.observeSources()
                .catch { error ->
                    dispatch(
                        ReaderEvent.SourcesFailed(error.message ?: "读取订阅源失败"),
                    )
                }
                .collect { sources -> dispatch(ReaderEvent.SourcesLoaded(sources)) }
        }
    }

    private fun observeScheduler() {
        schedulerJob?.cancel()
        schedulerJob = scope.launch {
            dependencies.observeScheduler()
                .catch { dispatch(ReaderEvent.SchedulerStateLoaded(null)) }
                .collect { scheduler ->
                    dispatch(ReaderEvent.SchedulerStateLoaded(scheduler))
                }
        }
    }

    private fun applySearch(text: String) {
        searchJob?.cancel()
        searchJob = scope.launch {
            if (searchDebounceMs > 0) delay(searchDebounceMs)
            dispatch(ReaderEvent.SearchApplied(text))
        }
    }

    private fun loadPage(query: ReaderArticleQuery, anchor: PageAnchor, append: Boolean) {
        loadJob?.cancel()
        loadGeneration += 1
        val token = loadGeneration
        loadJob = scope.launch {
            val result = dependencies.articlePage(query, anchor, pageSize)
            if (token != loadGeneration) return@launch
            result.fold(
                onSuccess = { page ->
                    if (token != loadGeneration) return@launch
                    dispatch(
                        ReaderEvent.PageLoaded(
                            query = query,
                            items = page.items,
                            totalCount = page.totalCount,
                            nextToken = page.nextToken,
                            hasMore = page.hasMore,
                            append = append,
                        ),
                    )
                    if (!append) loadCounts(query)
                },
                onFailure = { error ->
                    if (token != loadGeneration) return@launch
                    dispatch(
                        ReaderEvent.PageFailed(
                            query = query,
                            message = error.message ?: "加载订阅文章失败",
                            append = append,
                            staleToken = error is StalePageToken,
                        ),
                    )
                },
            )
        }
    }

    private fun loadCounts(query: ReaderArticleQuery) {
        countsJob?.cancel()
        countsJob = scope.launch {
            // No generation check: a LoadMore bumps the page generation but the
            // counts for the same query are still the right numbers. The reducer
            // drops them when the query changed in the meantime.
            dependencies.articleCounts(query).onSuccess { counts ->
                dispatch(ReaderEvent.CountsLoaded(query, counts))
            }
        }
    }

    private fun refreshAll() {
        scope.launch {
            dependencies.refreshAll().fold(
                onSuccess = { dispatch(ReaderEvent.RefreshAllSettled(it)) },
                onFailure = {
                    dispatch(ReaderEvent.RefreshAllFailed(it.message ?: "刷新订阅源失败"))
                },
            )
        }
    }

    private fun refreshSource(sourceId: String) {
        scope.launch {
            dependencies.refreshSource(sourceId).fold(
                onSuccess = { dispatch(ReaderEvent.RefreshSourceSettled(sourceId)) },
                onFailure = {
                    dispatch(
                        ReaderEvent.RefreshSourceSettled(
                            sourceId = sourceId,
                            message = it.message ?: "刷新失败",
                        ),
                    )
                },
            )
        }
    }

    private fun refreshDueNow() {
        scope.launch {
            dependencies.refreshDueNow().fold(
                onSuccess = { dispatch(ReaderEvent.RefreshDueSettled(it)) },
                onFailure = {
                    dispatch(ReaderEvent.RefreshDueFailed(it.message ?: "定时刷新失败"))
                },
            )
        }
    }

    private fun updateSourceRefresh(effect: ReaderEffect.UpdateSourceRefresh) {
        scope.launch {
            dependencies.updateSourceRefresh(
                sourceId = effect.sourceId,
                autoRefresh = effect.autoRefresh,
                refreshIntervalMs = effect.intervalMs,
            ).fold(
                onSuccess = { dispatch(ReaderEvent.SourceRefreshSaved(it)) },
                onFailure = {
                    dispatch(
                        ReaderEvent.SourceRefreshSaveFailed(
                            sourceId = effect.sourceId,
                            message = it.message ?: "保存自动刷新设置失败",
                        ),
                    )
                },
            )
        }
    }

    private fun saveSource(draft: ReaderSourceDraft) {
        scope.launch {
            val result = if (draft.isEdit) {
                dependencies.updateSource(draft)
            } else {
                dependencies.addSource(draft)
            }
            result.fold(
                onSuccess = { source ->
                    dispatch(
                        ReaderEvent.SourceSaved(
                            source = source,
                            created = !draft.isEdit,
                        ),
                    )
                },
                onFailure = {
                    dispatch(ReaderEvent.SourceSaveFailed(it.message ?: "保存订阅源失败"))
                },
            )
        }
    }

    private fun deleteSource(sourceId: String) {
        scope.launch {
            dependencies.deleteSource(sourceId).fold(
                onSuccess = { dispatch(ReaderEvent.SourceDeleted(sourceId)) },
                onFailure = {
                    dispatch(
                        ReaderEvent.SourceDeleteFailed(
                            sourceId = sourceId,
                            message = it.message ?: "删除失败",
                        ),
                    )
                },
            )
        }
    }

    private fun export(format: ReaderTransferFormat) {
        scope.launch {
            dependencies.exportSubscriptions(format).fold(
                onSuccess = { dispatch(ReaderEvent.ExportSettled(it)) },
                onFailure = {
                    dispatch(ReaderEvent.TransferFailed(it.message ?: "导出订阅失败"))
                },
            )
        }
    }

    private fun import(payload: String, format: ReaderTransferFormat) {
        scope.launch {
            dependencies.importSubscriptions(payload, format).fold(
                onSuccess = { dispatch(ReaderEvent.ImportSettled(it)) },
                onFailure = {
                    dispatch(ReaderEvent.TransferFailed(it.message ?: "导入订阅失败"))
                },
            )
        }
    }
}

/** Forty rows keep the first paint cheap on phone while staying a real page. */
const val ReaderPageSize: Int = 40

/** Keystroke debounce before the search query is executed. */
const val ReaderSearchDebounceMs: Long = 300
