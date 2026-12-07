package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [InboxEffectV2]s and owns Inbox state.
 *
 * Every list page is one keyset read anchored on the previous page's token; a
 * generation token makes a slow page lose to a newer filter/refresh, and a token
 * the repository rejects as stale restarts the surface instead of being reused. Mark-read, delete, undo and mute writes
 * are real repository calls that the reducer already applied optimistically, so
 * the store never invents rows and never hides rows client-side.
 */
class InboxStoreV2(
    private val dependencies: InboxDependenciesV2,
    private val scope: CoroutineScope,
    initialState: InboxStateV2 = InboxStateV2(),
    private val pageSize: Int = InboxPageSizeV2,
    /**
     * Shell toast queue.
     *
     * The reducer rolls a row back when a write fails and emits [InboxEffectV2.Notify] with
     * the reason. Without a host that reason would be dropped and the row would jump back
     * with no explanation, so the store routes it here. A null host (tests, previews) stays
     * a no-op instead of crashing.
     */
    private val toastHost: ThreadToastHostState? = null,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<InboxStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var syncJob: Job? = null
    private var noticeJob: Job? = null
    private var generation: Int = 0
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        // The status flow is the only source of "syncing": the page never flips a
        // local flag, so a slow or failed pass is reported as it really happened.
        syncJob = dependencies.sync?.let { sync ->
            scope.launch {
                sync.status.collect { status ->
                    dispatch(InboxEventV2.SyncStatusChanged(status))
                }
            }
        }
        // The notice use case fetches (rate-limited by the repository) and then
        // emits the stored row; an empty or disabled row hides the banner.
        noticeJob = dependencies.notice?.let { notice ->
            scope.launch {
                notice.observe().collect { dispatch(InboxEventV2.NoticeLoaded(it)) }
            }
        }
        dispatch(InboxEventV2.Refresh)
    }

    /**
     * Re-reads the first page and counts for the active filter, keeping the rows
     * on screen. The host calls this when the pane becomes active again so a
     * read state changed elsewhere is picked up.
     */
    fun refresh() {
        if (mutableState.value.phase == InboxLoadPhaseV2.Loading) return
        dispatch(InboxEventV2.Refresh)
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        syncJob?.cancel()
        syncJob = null
        noticeJob?.cancel()
        noticeJob = null
        started = false
    }

    fun dispatch(event: InboxEventV2) {
        val reduction = InboxReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: InboxEffectV2) {
        when (effect) {
            is InboxEffectV2.Load -> load(effect)
            InboxEffectV2.LoadCounts -> scope.launch {
                dependencies.counts().onSuccess { counts ->
                    dispatch(InboxEventV2.CountsLoaded(counts))
                }
            }

            is InboxEffectV2.OpenItem -> dependencies.openItem(effect.item)

            // The port owns the verdict: 「已复制链接」 only after the clipboard took the
            // text, otherwise the platform's own message reaches the toast host.
            is InboxEffectV2.CopyLink -> dependencies.copyText(effect.link).fold(
                onSuccess = { notify("已复制链接") },
                onFailure = { notify(it.message ?: "复制失败") },
            )
            is InboxEffectV2.PersistRead -> scope.launch {
                dependencies.markRead(effect.id, effect.sourceId)
                    .onSuccess { dispatch(InboxEventV2.MarkReadSettled(effect.id)) }
                    .onFailure { error ->
                        val serverFailure = error as? InboxServerReadException
                        if (serverFailure != null) {
                            // The local write already landed; keep the row read and
                            // surface only the server half as retryable.
                            dispatch(InboxEventV2.ServerReadFailed(serverFailure.failures))
                        } else {
                            dispatch(InboxEventV2.MarkReadFailed(effect.id, error.message))
                        }
                    }
            }

            is InboxEffectV2.PersistAllRead -> scope.launch {
                dependencies.markAllRead(effect.filter)
                    .onSuccess {
                        dispatch(InboxEventV2.MarkAllReadSettled)
                        dispatch(InboxEventV2.CountsLoaded(reloadCounts()))
                    }
                    .onFailure { error ->
                        val serverFailure = error as? InboxServerReadException
                        if (serverFailure != null) {
                            dispatch(InboxEventV2.ServerReadFailed(serverFailure.failures))
                            dispatch(InboxEventV2.CountsLoaded(reloadCounts()))
                        } else {
                            dispatch(InboxEventV2.MarkAllReadFailed(error.message))
                        }
                    }
            }

            is InboxEffectV2.RetryServerRead -> scope.launch {
                dependencies.retryServerRead(effect.failure).fold(
                    onSuccess = {
                        dispatch(InboxEventV2.ServerReadRetrySettled(effect.failure))
                    },
                    onFailure = { error ->
                        dispatch(
                            InboxEventV2.ServerReadRetryFailed(
                                effect.failure.copy(
                                    message = error.message ?: "服务器仍未更新",
                                ),
                            ),
                        )
                    },
                )
            }

            is InboxEffectV2.PersistNoticeRead -> scope.launch {
                val port = dependencies.notice
                if (port == null) {
                    dispatch(InboxEventV2.NoticeDismissed(effect.id))
                    return@launch
                }
                port.markRead(effect.id).fold(
                    onSuccess = { dispatch(InboxEventV2.NoticeDismissed(effect.id)) },
                    onFailure = { dispatch(InboxEventV2.NoticeDismissFailed(it.message)) },
                )
            }

            is InboxEffectV2.DeleteRow -> scope.launch {
                dependencies.delete(effect.item.id)
                    .onFailure { dispatch(InboxEventV2.DeleteFailed(effect.item.id, it.message)) }
            }

            is InboxEffectV2.RestoreRow -> scope.launch {
                dependencies.restore(effect.event)
                    .onFailure {
                        dispatch(InboxEventV2.RestoreFailed(effect.event.id, it.message))
                    }
            }

            InboxEffectV2.LoadMutes -> scope.launch {
                dependencies.muteSources().fold(
                    onSuccess = { dispatch(InboxEventV2.MutesLoaded(it)) },
                    onFailure = {
                        dispatch(InboxEventV2.MutesFailed(it.message ?: "读取通知来源失败"))
                    },
                )
            }

            is InboxEffectV2.PersistMute -> scope.launch {
                dependencies.setSourceMuted(effect.sourceId, effect.muted).fold(
                    onSuccess = {
                        dispatch(InboxEventV2.MuteSettled(effect.sourceId, effect.muted))
                    },
                    onFailure = {
                        dispatch(InboxEventV2.MuteFailed(effect.sourceId, it.message))
                    },
                )
            }

            is InboxEffectV2.Notify -> notify(effect.message)

            InboxEffectV2.RunSync -> scope.launch {
                val sync = dependencies.sync ?: return@launch
                sync.syncNow()
            }
        }
    }

    /** A toast the store itself owns (a port verdict); null host stays a no-op. */
    private fun notify(message: String) {
        toastHost?.show(message)
    }

    private fun load(effect: InboxEffectV2.Load) {
        if (!effect.append) {
            loadJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob = scope.launch {
            val result = dependencies.loadPage(effect.filter, effect.anchor, pageSize)
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        InboxEventV2.Loaded(
                            items = page.items,
                            totalCount = page.totalCount,
                            counts = page.counts,
                            nextToken = page.nextToken,
                            hasMore = page.hasMore,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        InboxEventV2.LoadFailed(
                            message = error.message ?: "加载收件箱失败",
                            append = effect.append,
                            staleToken = error is StalePageToken,
                        ),
                    )
                },
            )
        }
    }

    private suspend fun reloadCounts(): ai.saniou.thread.domain.model.inbox.InboxFilterCounts =
        dependencies.counts().getOrElse { mutableState.value.counts }
}

/** Fifty rows per page: enough for a full desktop viewport without over-reading. */
const val InboxPageSizeV2: Int = 50
