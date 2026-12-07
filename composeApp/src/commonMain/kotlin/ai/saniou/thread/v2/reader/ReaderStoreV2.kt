package ai.saniou.thread.v2.reader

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
 * Executes [ReaderEffectV2]s and owns the Reader state.
 *
 * The reducer stays pure. A generation token makes a slow page lose to a newer
 * query/retry, and each page carries the query it was loaded for so the reducer
 * can drop stale results. The source flow is restarted only by an explicit
 * [ReaderEffectV2.ReloadSources]; the scheduler flow is collected once per
 * [start] and every emission becomes [ReaderEventV2.SchedulerStateLoaded].
 */
class ReaderStoreV2(
    private val dependencies: ReaderDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ReaderStateV2 = ReaderStateV2(),
    private val pageSize: Int = ReaderPageSizeV2,
    private val searchDebounceMs: Long = ReaderSearchDebounceMsV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ReaderStateV2> = mutableState.asStateFlow()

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
        dispatch(ReaderEventV2.Start)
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

    fun dispatch(event: ReaderEventV2) {
        val reduction = ReaderReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ReaderEffectV2) {
        when (effect) {
            ReaderEffectV2.ReloadSources -> observeSources()
            is ReaderEffectV2.LoadPage -> loadPage(effect.query, effect.anchor, effect.append)
            is ReaderEffectV2.ApplySearch -> applySearch(effect.text)
            ReaderEffectV2.RefreshAll -> refreshAll()
            is ReaderEffectV2.RefreshSource -> refreshSource(effect.sourceId)
            ReaderEffectV2.RefreshDue -> refreshDueNow()
            is ReaderEffectV2.UpdateSourceRefresh -> updateSourceRefresh(effect)
            is ReaderEffectV2.SaveSource -> saveSource(effect.draft)
            is ReaderEffectV2.DeleteSource -> deleteSource(effect.sourceId)
            is ReaderEffectV2.Export -> export(effect.format)
            is ReaderEffectV2.Import -> import(effect.payload, effect.format)
            is ReaderEffectV2.CopyText -> dependencies.copyText(effect.text).fold(
                onSuccess = { dispatch(ReaderEventV2.TransferCopied) },
                onFailure = { dispatch(ReaderEventV2.TransferCopyFailed(it.message)) },
            )

            is ReaderEffectV2.OpenArticle -> dependencies.openArticle(effect.articleId)

            // The port owns the verdict: 「已复制」/「已分享」 is only claimed after the
            // platform surface accepted the request, with its own message when it did not.
            is ReaderEffectV2.CopyArticleLink ->
                dependencies.copyArticleLink(effect.link).fold(
                    onSuccess = { dispatch(ReaderEventV2.ArticleLinkCopied) },
                    onFailure = { dispatch(ReaderEventV2.ArticleLinkCopyFailed(it.message)) },
                )

            is ReaderEffectV2.ShareArticle ->
                dependencies.shareArticle(effect.title, effect.link).fold(
                    onSuccess = { dispatch(ReaderEventV2.ArticleShared) },
                    onFailure = { dispatch(ReaderEventV2.ArticleShareFailed(it.message)) },
                )
        }
    }

    private fun observeSources() {
        sourcesJob?.cancel()
        sourcesJob = scope.launch {
            dependencies.observeSources()
                .catch { error ->
                    dispatch(
                        ReaderEventV2.SourcesFailed(error.message ?: "读取订阅源失败"),
                    )
                }
                .collect { sources -> dispatch(ReaderEventV2.SourcesLoaded(sources)) }
        }
    }

    private fun observeScheduler() {
        schedulerJob?.cancel()
        schedulerJob = scope.launch {
            dependencies.observeScheduler()
                .catch { dispatch(ReaderEventV2.SchedulerStateLoaded(null)) }
                .collect { scheduler ->
                    dispatch(ReaderEventV2.SchedulerStateLoaded(scheduler))
                }
        }
    }

    private fun applySearch(text: String) {
        searchJob?.cancel()
        searchJob = scope.launch {
            if (searchDebounceMs > 0) delay(searchDebounceMs)
            dispatch(ReaderEventV2.SearchApplied(text))
        }
    }

    private fun loadPage(query: ReaderArticleQueryV2, anchor: PageAnchor, append: Boolean) {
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
                        ReaderEventV2.PageLoaded(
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
                        ReaderEventV2.PageFailed(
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

    private fun loadCounts(query: ReaderArticleQueryV2) {
        countsJob?.cancel()
        countsJob = scope.launch {
            // No generation check: a LoadMore bumps the page generation but the
            // counts for the same query are still the right numbers. The reducer
            // drops them when the query changed in the meantime.
            dependencies.articleCounts(query).onSuccess { counts ->
                dispatch(ReaderEventV2.CountsLoaded(query, counts))
            }
        }
    }

    private fun refreshAll() {
        scope.launch {
            dependencies.refreshAll().fold(
                onSuccess = { dispatch(ReaderEventV2.RefreshAllSettled(it)) },
                onFailure = {
                    dispatch(ReaderEventV2.RefreshAllFailed(it.message ?: "刷新订阅源失败"))
                },
            )
        }
    }

    private fun refreshSource(sourceId: String) {
        scope.launch {
            dependencies.refreshSource(sourceId).fold(
                onSuccess = { dispatch(ReaderEventV2.RefreshSourceSettled(sourceId)) },
                onFailure = {
                    dispatch(
                        ReaderEventV2.RefreshSourceSettled(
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
                onSuccess = { dispatch(ReaderEventV2.RefreshDueSettled(it)) },
                onFailure = {
                    dispatch(ReaderEventV2.RefreshDueFailed(it.message ?: "定时刷新失败"))
                },
            )
        }
    }

    private fun updateSourceRefresh(effect: ReaderEffectV2.UpdateSourceRefresh) {
        scope.launch {
            dependencies.updateSourceRefresh(
                sourceId = effect.sourceId,
                autoRefresh = effect.autoRefresh,
                refreshIntervalMs = effect.intervalMs,
            ).fold(
                onSuccess = { dispatch(ReaderEventV2.SourceRefreshSaved(it)) },
                onFailure = {
                    dispatch(
                        ReaderEventV2.SourceRefreshSaveFailed(
                            sourceId = effect.sourceId,
                            message = it.message ?: "保存自动刷新设置失败",
                        ),
                    )
                },
            )
        }
    }

    private fun saveSource(draft: ReaderSourceDraftV2) {
        scope.launch {
            val result = if (draft.isEdit) {
                dependencies.updateSource(draft)
            } else {
                dependencies.addSource(draft)
            }
            result.fold(
                onSuccess = { source ->
                    dispatch(
                        ReaderEventV2.SourceSaved(
                            source = source,
                            created = !draft.isEdit,
                        ),
                    )
                },
                onFailure = {
                    dispatch(ReaderEventV2.SourceSaveFailed(it.message ?: "保存订阅源失败"))
                },
            )
        }
    }

    private fun deleteSource(sourceId: String) {
        scope.launch {
            dependencies.deleteSource(sourceId).fold(
                onSuccess = { dispatch(ReaderEventV2.SourceDeleted(sourceId)) },
                onFailure = {
                    dispatch(
                        ReaderEventV2.SourceDeleteFailed(
                            sourceId = sourceId,
                            message = it.message ?: "删除失败",
                        ),
                    )
                },
            )
        }
    }

    private fun export(format: ReaderTransferFormatV2) {
        scope.launch {
            dependencies.exportSubscriptions(format).fold(
                onSuccess = { dispatch(ReaderEventV2.ExportSettled(it)) },
                onFailure = {
                    dispatch(ReaderEventV2.TransferFailed(it.message ?: "导出订阅失败"))
                },
            )
        }
    }

    private fun import(payload: String, format: ReaderTransferFormatV2) {
        scope.launch {
            dependencies.importSubscriptions(payload, format).fold(
                onSuccess = { dispatch(ReaderEventV2.ImportSettled(it)) },
                onFailure = {
                    dispatch(ReaderEventV2.TransferFailed(it.message ?: "导入订阅失败"))
                },
            )
        }
    }
}

/** Forty rows keep the first paint cheap on phone while staying a real page. */
const val ReaderPageSizeV2: Int = 40

/** Keystroke debounce before the search query is executed. */
const val ReaderSearchDebounceMsV2: Long = 300
