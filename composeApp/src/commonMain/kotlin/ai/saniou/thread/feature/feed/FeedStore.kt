package ai.saniou.thread.feature.feed

import ai.saniou.coreui.design.primitives.ThreadToastSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [FeedEffect]s and owns the feed state.
 *
 * The reducer stays pure; this holder only performs I/O and guards against a
 * stale page landing after the user changed a filter (generation token).
 */
class FeedStore(
    private val dependencies: FeedDependencies,
    private val scope: CoroutineScope,
    initialState: FeedState = FeedState(),
    private val toastHost: ai.saniou.coreui.design.primitives.ThreadToastSink? = null,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<FeedState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var retryJob: Job? = null
    private var generation: Int = 0

    /**
     * Reads the persisted view preferences *before* the sources, so the first page already
     * renders the reader's row grammar and pinned tabs instead of flipping after a reload.
     */
    fun start() {
        scope.launch {
            val preferences = runCatching { dependencies.preferences() }
                .getOrDefault(FeedPreferences.Default)
            val sources = dependencies.sources()
            dispatch(
                FeedEvent.SourcesLoaded(
                    sources = sources,
                    preferences = preferences,
                    supportsChannelNavigation = dependencies.supportsChannelNavigation,
                ),
            )
        }
    }

    fun dispatch(event: FeedEvent) {
        val reduction = FeedReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: FeedEffect) {
        when (effect) {
            is FeedEffect.Load -> load(effect)
            is FeedEffect.RetrySources -> retrySources(effect)
            is FeedEffect.OpenItem -> dependencies.openItem(effect.item)
            is FeedEffect.PersistSaved -> scope.launch {
                dependencies.setSaved(effect.item, effect.saved)
                    .onFailure { dispatch(FeedEvent.SaveFailed(effect.item.id, it.message)) }
            }

            is FeedEffect.PersistRead -> scope.launch {
                dependencies.setRead(effect.item, effect.read)
                    .onFailure { dispatch(FeedEvent.ReadFailed(effect.item.id, it.message)) }
            }

            is FeedEffect.PersistAllRead -> scope.launch {
                dependencies.markAllRead(effect.items).fold(
                    onSuccess = { dispatch(FeedEvent.MarkAllReadFinished(it)) },
                    onFailure = { error ->
                        dispatch(
                            FeedEvent.MarkAllReadFailed(
                                error.message ?: "全部标为已读失败",
                            ),
                        )
                    },
                )
            }

            is FeedEffect.PersistNotInterested -> scope.launch {
                dependencies.hideNotInterested(effect.item)
                    .onFailure { dispatch(FeedEvent.NotInterestedFailed(effect.item.id, it.message)) }
            }

            // The port owns the verdict: 「链接已复制」/「已分享」 is only claimed after the
            // platform surface accepted it; the platform's own message is used otherwise.
            is FeedEffect.CopyToClipboard -> dependencies.copyToClipboard(effect.text).fold(
                onSuccess = { notify(FeedEffect.Notify("链接已复制")) },
                onFailure = { notify(FeedEffect.Notify(it.message ?: "复制失败")) },
            )

            is FeedEffect.ShareItem -> dependencies.share(effect.title, effect.link).fold(
                onSuccess = { notify(FeedEffect.Notify("已分享")) },
                onFailure = {
                    notify(
                        FeedEffect.Notify(
                            it.message?.let { message -> "分享失败：$message" } ?: "分享失败",
                        ),
                    )
                },
            )
            is FeedEffect.OpenChannel ->
                dependencies.openChannel(effect.sourceId, effect.channelId)
            is FeedEffect.Notify -> notify(effect)
            // The reducer records the request in `state.scrollToTopSignal`; the list
            // owns its own LazyListState, so the store has nothing to do here.
            FeedEffect.ScrollToTop -> Unit
            is FeedEffect.PersistPreferences -> scope.launch {
                dependencies.savePreferences(effect.preferences).onFailure { error ->
                    dispatch(
                        FeedEvent.PreferencesSaveFailed(
                            attempted = effect.preferences,
                            previous = effect.previous,
                            message = error.message ?: "视图设置未保存",
                        ),
                    )
                }
            }

            FeedEffect.LoadBlockRules -> scope.launch {
                val rules = runCatching { dependencies.blockRules() }.getOrDefault(emptyList())
                dispatch(FeedEvent.BlockRulesLoaded(rules))
            }

            is FeedEffect.AddBlockKeyword -> scope.launch {
                applyRules { dependencies.addBlockKeyword(effect.keyword) }
            }

            is FeedEffect.RemoveBlockRule -> scope.launch {
                applyRules { dependencies.removeBlockRule(effect.id) }
            }

            is FeedEffect.Dismiss -> scope.launch { dismiss(effect) }
        }
    }

    private suspend fun applyRules(write: suspend () -> Result<List<FeedBlockRule>>) {
        write().fold(
            onSuccess = { dispatch(FeedEvent.BlockRulesUpdated(it, ok = true)) },
            onFailure = {
                dispatch(
                    FeedEvent.BlockRulesUpdated(mutableState.value.blockRules, ok = false),
                )
            },
        )
    }

    /**
     * Bulk dismiss. The scope is read at execution time, not at dispatch time: the reader can
     * switch category while the confirm sheet is open, and the server set must be the one the
     * sheet names.
     */
    private suspend fun dismiss(effect: FeedEffect.Dismiss) {
        val current = mutableState.value
        val sourceId = current.selectedSourceId
        if (sourceId == null) {
            dispatch(FeedEvent.DismissFailed("先选择一个来源"))
            return
        }
        dependencies.dismiss(sourceId, effect.unreadOnly, current.categoryId).fold(
            onSuccess = { dispatch(FeedEvent.DismissSucceeded) },
            onFailure = { dispatch(FeedEvent.DismissFailed(it.message ?: "清除失败")) },
        )
    }

    private fun notify(effect: FeedEffect.Notify) {
        val undoId = effect.undoItemId
        toastHost?.show(
            message = effect.message,
            actionLabel = if (undoId != null) "撤销" else null,
            onAction = if (undoId != null) {
                { dispatch(FeedEvent.UndoNotInterested(undoId)) }
            } else {
                null
            },
        )
    }

    private fun load(effect: FeedEffect.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            retryJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.load(effect.query, effect.append)
            if (!effect.append && token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        FeedEvent.Loaded(
                            append = effect.append,
                            items = page.items,
                            loadedSourceIds = page.loadedSourceIds,
                            tokens = page.tokens,
                            hasMore = page.hasMore,
                            totalItems = page.totalItems,
                            totalPages = page.totalPages,
                            hiddenByFilter = page.hiddenByFilter,
                            cached = page.cached,
                            staleLabel = page.staleLabel,
                            failures = page.failures,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        FeedEvent.LoadFailed(
                            message = error.message ?: "加载失败",
                            append = effect.append,
                            staleToken = error.isStalePageToken(),
                            offline = pageLooksOffline(error),
                        ),
                    )
                },
            )
        }
    }

    /**
     * Retries only the failed sources and merges their rows into the visible list.
     * A primary reload bumps [generation], so a retry that lands afterwards is
     * dropped instead of mixing two query scopes.
     */
    private fun retrySources(effect: FeedEffect.RetrySources) {
        retryJob?.cancel()
        val token = generation
        retryJob = scope.launch {
            val result = dependencies.load(
                effect.query.copy(sourceIds = effect.sourceIds),
                append = true,
            )
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        FeedEvent.SourcesRetried(
                            sourceIds = effect.sourceIds,
                            items = page.items,
                            tokens = page.tokens,
                            failures = page.failures,
                            hasMore = page.hasMore,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(FeedEvent.SourceRetryFailed(error.message ?: "重试失败"))
                },
            )
        }
    }
}

/** Adapters may signal a cached/offline read with this marker in the message. */
internal fun pageLooksOffline(error: Throwable): Boolean =
    error.message?.contains("offline", ignoreCase = true) == true ||
        error.message?.contains("连通", ignoreCase = true) == true

/** Token codec failures are stale-token signals, not generic load failures. */
internal fun Throwable.isStalePageToken(): Boolean =
    this is ai.saniou.thread.data.paging.StalePageToken ||
        this is ai.saniou.thread.data.paging.InvalidPageToken
