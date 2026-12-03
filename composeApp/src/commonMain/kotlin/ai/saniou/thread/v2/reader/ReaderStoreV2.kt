package ai.saniou.thread.v2.reader

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Executes [ReaderEffectV2]s and owns the Reader state.
 *
 * The reducer stays pure. A generation token makes a slow initial read lose to a
 * newer retry/refresh, the source flow is restarted only by an explicit
 * [ReaderEffectV2.ReloadSources], and the store is the only place that talks to
 * the port.
 */
class ReaderStoreV2(
    private val dependencies: ReaderDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ReaderStateV2 = ReaderStateV2(),
    private val pageSize: Int = ReaderPageSizeV2,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ReaderStateV2> = mutableState.asStateFlow()

    private var sourcesJob: Job? = null
    private var loadJob: Job? = null
    private var loadGeneration: Int = 0
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        dispatch(ReaderEventV2.Start)
    }

    fun stop() {
        sourcesJob?.cancel()
        loadJob?.cancel()
        sourcesJob = null
        loadJob = null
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
            is ReaderEffectV2.LoadArticles -> loadArticles(effect.offset, effect.append)
            ReaderEffectV2.RefreshAll -> refreshAll()
            is ReaderEffectV2.RefreshSource -> refreshSource(effect.sourceId)
            is ReaderEffectV2.SaveSource -> saveSource(effect.draft)
            is ReaderEffectV2.DeleteSource -> deleteSource(effect.sourceId)
            is ReaderEffectV2.Export -> export(effect.format)
            is ReaderEffectV2.Import -> import(effect.payload, effect.format)
            is ReaderEffectV2.CopyText -> {
                dependencies.copyText(effect.text)
                dispatch(ReaderEventV2.TransferCopied)
            }

            is ReaderEffectV2.OpenArticle -> dependencies.openArticle(effect.articleId)
            is ReaderEffectV2.CopyArticleLink -> {
                dependencies.copyArticleLink(effect.link)
                dispatch(ReaderEventV2.ArticleLinkCopied)
            }

            is ReaderEffectV2.ShareArticle ->
                dependencies.shareArticle(effect.title, effect.link)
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

    private fun loadArticles(offset: Int, append: Boolean) {
        loadJob?.cancel()
        loadGeneration += 1
        val token = loadGeneration
        loadJob = scope.launch {
            val result = dependencies.recentArticles(pageSize, offset)
            if (token != loadGeneration) return@launch
            result.fold(
                onSuccess = { page ->
                    if (token != loadGeneration) return@launch
                    dispatch(
                        ReaderEventV2.ArticlesLoaded(
                            articles = page.items,
                            offset = offset,
                            hasMore = page.hasMore,
                            append = append,
                        ),
                    )
                },
                onFailure = { error ->
                    if (token != loadGeneration) return@launch
                    dispatch(
                        ReaderEventV2.ArticlesFailed(
                            message = error.message ?: "加载订阅文章失败",
                            append = append,
                        ),
                    )
                },
            )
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

/** One recent-article page. Forty rows keep the first paint cheap on phone. */
const val ReaderPageSizeV2: Int = 40
