package ai.saniou.forum.workflow.home

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Narrow dependency set of the notice/actions holder. */
data class ChannelActionsDependencies(
    val notice: ChannelNotice,
    val favorites: ChannelFavoriteActions,
    val workspace: ChannelWorkspace,
    val text: ChannelText,
    /** Injected so workspace timestamps are deterministic in tests. */
    val clock: () -> Long,
)

/**
 * Owns one-shot user actions and the notice banner: favorite toggle, sign-in, notice read
 * acknowledgement and toast messages.
 */
class ChannelActionsStateHolder(
    private val dependencies: ChannelActionsDependencies,
    private val store: ChannelStateStore,
    private val scope: CoroutineScope,
) {
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            dependencies.notice.observe().collect { notice ->
                store.dispatch(ChannelAction.NoticeLoaded(notice))
            }
        }
    }

    fun toggleFavorite(channel: Channel) {
        scope.launch {
            val isCurrentlyFavorite = store.state.value.favoriteChannelIds.contains(channel.id)
            dependencies.favorites.toggleFavorite(store.state.value.currentSourceId, channel)
            val message = if (isCurrentlyFavorite) {
                dependencies.text.favoriteRemoved(channel.name)
            } else {
                dependencies.text.favoriteAdded(channel.name)
            }
            store.dispatch(ChannelAction.ToastRaised(message))
        }
    }

    fun markNoticeRead() {
        scope.launch {
            store.state.value.notice?.id?.let { noticeId ->
                dependencies.notice.markRead(noticeId)
            }
        }
    }

    fun signFavorites() {
        val sourceId = store.state.value.currentSourceId
        if (sourceId.isBlank()) return
        scope.launch {
            val message = runCatching {
                dependencies.favorites.signFavorites(sourceId)
            }.getOrElse { error ->
                dependencies.text.signFailed(error.message ?: error.toString())
            }
            store.dispatch(ChannelAction.ToastRaised(message))
        }
    }

    fun toastShown() {
        store.dispatch(ChannelAction.ToastShown)
    }

    /** Routes the shell to Settings without touching the forum selection. */
    fun openImport() = openWorkspaceDestination(WorkspaceDestination.SETTINGS)

    /** Routes the shell to Operations (cache health) without touching the forum selection. */
    fun openHealth() = openWorkspaceDestination(WorkspaceDestination.OPERATIONS)

    private fun openWorkspaceDestination(destination: WorkspaceDestination) {
        scope.launch {
            dependencies.workspace.update { current ->
                current.copy(
                    destination = destination,
                    lastContent = null,
                    updatedAtEpochMillis = dependencies.clock(),
                )
            }
        }
    }
}