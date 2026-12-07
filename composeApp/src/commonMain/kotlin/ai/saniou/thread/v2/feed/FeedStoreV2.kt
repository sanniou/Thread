package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [FeedEffectV2]s and owns the feed state.
 *
 * The reducer stays pure; this holder only performs I/O and guards against a
 * stale page landing after the user changed a filter (generation token).
 */
class FeedStoreV2(
    private val dependencies: FeedDependenciesV2,
    private val scope: CoroutineScope,
    initialState: FeedStateV2 = FeedStateV2(),
    private val toastHost: ThreadToastHostState? = null,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<FeedStateV2> = mutableState.asStateFlow()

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
                .getOrDefault(FeedPreferencesV2.Default)
            val sources = dependencies.sources()
            dispatch(
                FeedEventV2.SourcesLoaded(
                    sources = sources,
                    preferences = preferences,
                    supportsChannelNavigation = dependencies.supportsChannelNavigation,
                ),
            )
        }
    }

    fun dispatch(event: FeedEventV2) {
        val reduction = FeedReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: FeedEffectV2) {
        when (effect) {
            is FeedEffectV2.Load -> load(effect)
            is FeedEffectV2.RetrySources -> retrySources(effect)
            is FeedEffectV2.OpenItem -> dependencies.openItem(effect.item)
            is FeedEffectV2.PersistSaved -> scope.launch {
                dependencies.setSaved(effect.item, effect.saved)
                    .onFailure { dispatch(FeedEventV2.SaveFailed(effect.item.id, it.message)) }
            }

            is FeedEffectV2.PersistRead -> scope.launch {
                dependencies.setRead(effect.item, effect.read)
                    .onFailure { dispatch(FeedEventV2.ReadFailed(effect.item.id, it.message)) }
            }

            is FeedEffectV2.PersistAllRead -> scope.launch {
                dependencies.markAllRead(effect.items).fold(
                    onSuccess = { dispatch(FeedEventV2.MarkAllReadFinished(it)) },
                    onFailure = { error ->
                        dispatch(
                            FeedEventV2.MarkAllReadFailed(
                                error.message ?: "全部标为已读失败",
                            ),
                        )
                    },
                )
            }

            is FeedEffectV2.PersistNotInterested -> scope.launch {
                dependencies.hideNotInterested(effect.item)
                    .onFailure { dispatch(FeedEventV2.NotInterestedFailed(effect.item.id, it.message)) }
            }

            // The port owns the verdict: 「链接已复制」/「已分享」 is only claimed after the
            // platform surface accepted it; the platform's own message is used otherwise.
            is FeedEffectV2.CopyToClipboard -> dependencies.copyToClipboard(effect.text).fold(
                onSuccess = { notify(FeedEffectV2.Notify("链接已复制")) },
                onFailure = { notify(FeedEffectV2.Notify(it.message ?: "复制失败")) },
            )

            is FeedEffectV2.ShareItem -> dependencies.share(effect.title, effect.link).fold(
                onSuccess = { notify(FeedEffectV2.Notify("已分享")) },
                onFailure = {
                    notify(
                        FeedEffectV2.Notify(
                            it.message?.let { message -> "分享失败：$message" } ?: "分享失败",
                        ),
                    )
                },
            )
            is FeedEffectV2.OpenChannel ->
                dependencies.openChannel(effect.sourceId, effect.channelId)
            is FeedEffectV2.Notify -> notify(effect)
            // The reducer records the request in `state.scrollToTopSignal`; the list
            // owns its own LazyListState, so the store has nothing to do here.
            FeedEffectV2.ScrollToTop -> Unit
            is FeedEffectV2.PersistPreferences -> scope.launch {
                dependencies.savePreferences(effect.preferences).onFailure { error ->
                    dispatch(
                        FeedEventV2.PreferencesSaveFailed(
                            attempted = effect.preferences,
                            previous = effect.previous,
                            message = error.message ?: "视图设置未保存",
                        ),
                    )
                }
            }

            FeedEffectV2.LoadBlockRules -> scope.launch {
                val rules = runCatching { dependencies.blockRules() }.getOrDefault(emptyList())
                dispatch(FeedEventV2.BlockRulesLoaded(rules))
            }

            is FeedEffectV2.AddBlockKeyword -> scope.launch {
                applyRules { dependencies.addBlockKeyword(effect.keyword) }
            }

            is FeedEffectV2.RemoveBlockRule -> scope.launch {
                applyRules { dependencies.removeBlockRule(effect.id) }
            }

            is FeedEffectV2.Dismiss -> scope.launch { dismiss(effect) }
        }
    }

    private suspend fun applyRules(write: suspend () -> Result<List<FeedBlockRuleV2>>) {
        write().fold(
            onSuccess = { dispatch(FeedEventV2.BlockRulesUpdated(it, ok = true)) },
            onFailure = {
                dispatch(
                    FeedEventV2.BlockRulesUpdated(mutableState.value.blockRules, ok = false),
                )
            },
        )
    }

    /**
     * Bulk dismiss. The scope is read at execution time, not at dispatch time: the reader can
     * switch category while the confirm sheet is open, and the server set must be the one the
     * sheet names.
     */
    private suspend fun dismiss(effect: FeedEffectV2.Dismiss) {
        val current = mutableState.value
        val sourceId = current.selectedSourceId
        if (sourceId == null) {
            dispatch(FeedEventV2.DismissFailed("先选择一个来源"))
            return
        }
        dependencies.dismiss(sourceId, effect.unreadOnly, current.categoryId).fold(
            onSuccess = { dispatch(FeedEventV2.DismissSucceeded) },
            onFailure = { dispatch(FeedEventV2.DismissFailed(it.message ?: "清除失败")) },
        )
    }

    private fun notify(effect: FeedEffectV2.Notify) {
        val undoId = effect.undoItemId
        toastHost?.show(
            message = effect.message,
            actionLabel = if (undoId != null) "撤销" else null,
            onAction = if (undoId != null) {
                { dispatch(FeedEventV2.UndoNotInterested(undoId)) }
            } else {
                null
            },
        )
    }

    private fun load(effect: FeedEffectV2.Load) {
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
                        FeedEventV2.Loaded(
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
                        FeedEventV2.LoadFailed(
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
    private fun retrySources(effect: FeedEffectV2.RetrySources) {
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
                        FeedEventV2.SourcesRetried(
                            sourceIds = effect.sourceIds,
                            items = page.items,
                            tokens = page.tokens,
                            failures = page.failures,
                            hasMore = page.hasMore,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(FeedEventV2.SourceRetryFailed(error.message ?: "重试失败"))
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
