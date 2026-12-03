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
    private var generation: Int = 0

    fun start() {
        scope.launch {
            val sources = dependencies.sources()
            dispatch(FeedEventV2.SourcesLoaded(sources))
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
            is FeedEffectV2.OpenItem -> dependencies.openItem(effect.item)
            is FeedEffectV2.PersistSaved -> scope.launch {
                dependencies.setSaved(effect.item.id, effect.saved)
                    .onFailure { dispatch(FeedEventV2.SaveFailed(effect.item.id, it.message)) }
            }

            is FeedEffectV2.PersistRead -> scope.launch {
                dependencies.setRead(effect.item.id, effect.read)
            }

            is FeedEffectV2.PersistNotInterested -> scope.launch {
                dependencies.hideNotInterested(effect.item)
                    .onFailure { dispatch(FeedEventV2.NotInterestedFailed(effect.item.id, it.message)) }
            }

            is FeedEffectV2.CopyToClipboard -> dependencies.copyToClipboard(effect.text)
            is FeedEffectV2.ShareItem -> dependencies.share(effect.title, effect.link)
            is FeedEffectV2.Notify -> notify(effect)
            FeedEffectV2.ScrollToTop -> Unit
        }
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
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.load(effect.query)
            if (!effect.append && token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        FeedEventV2.Loaded(
                            page = effect.query.page,
                            items = page.items,
                            loadedSourceIds = page.loadedSourceIds,
                            hasMore = page.hasMore,
                            hiddenByFilter = page.hiddenByFilter,
                            cached = page.cached,
                            staleLabel = page.staleLabel,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        FeedEventV2.LoadFailed(
                            message = error.message ?: "加载失败",
                            page = effect.query.page,
                            offline = pageLooksOffline(error),
                        ),
                    )
                },
            )
        }
    }
}

/** Adapters may signal a cached/offline read with this marker in the message. */
internal fun pageLooksOffline(error: Throwable): Boolean =
    error.message?.contains("offline", ignoreCase = true) == true ||
        error.message?.contains("连通", ignoreCase = true) == true
