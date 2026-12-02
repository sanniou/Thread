package ai.saniou.forum.workflow.home

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Owns forum selection and workspace persistence: the selected channel, the expanded group,
 * the list anchor and their restoration on start.
 */
@OptIn(ExperimentalTime::class)
class ChannelWorkspaceStateHolder(
    private val workspace: ChannelWorkspace,
    private val store: ChannelStateStore,
    private val scope: CoroutineScope,
) {

    /** Reads the persisted forum context once and applies it to the UI state. */
    suspend fun restore(): ForumWorkspaceState {
        val forum = workspace.observe().first().forum
        store.dispatch(ChannelAction.WorkspaceRestored(forum))
        return forum
    }

    fun selectChannel(channel: Channel) {
        scope.launch { workspace.saveLastOpenedChannel(channel) }
        store.dispatch(ChannelAction.ChannelSelected(channel))
        val anchor = store.state.value.listAnchor
            ?.takeIf { it.contextKey == "${channel.sourceId}:${channel.id}" }
        persist(
            sourceId = channel.sourceId,
            channelId = channel.id,
            expandedGroupId = channel.groupId,
            listAnchor = anchor,
        )
    }

    fun selectHome() {
        store.dispatch(ChannelAction.HomeSelected)
        persist(channelId = null, listAnchor = null)
    }

    fun toggleCategory(groupId: String) {
        store.dispatch(ChannelAction.ExpandedGroupToggled(groupId))
        persist(expandedGroupId = store.state.value.expandedGroupId)
    }

    fun updateListPosition(contextKey: String, index: Int, offset: Int) {
        val anchor = ListAnchor(contextKey, index, offset)
        store.dispatch(ChannelAction.ListAnchorChanged(anchor))
        persist(listAnchor = anchor)
    }

    /** Persists the workspace after a source switch (channel and anchor of the old source go away). */
    fun onSourceSelected(sourceId: String) {
        persist(sourceId = sourceId, channelId = null, listAnchor = null)
    }

    private fun persist(
        sourceId: String? = store.state.value.currentSourceId.takeIf(String::isNotBlank),
        channelId: String? = store.state.value.currentChannel?.id,
        expandedGroupId: String? = store.state.value.expandedGroupId,
        listAnchor: ListAnchor? = store.state.value.listAnchor,
    ) {
        scope.launch {
            workspace.update { session ->
                session.copy(
                    forumSourceId = sourceId,
                    forum = session.forum.copy(
                        sourceId = sourceId,
                        channelId = channelId,
                        expandedGroupId = expandedGroupId,
                        listAnchor = listAnchor,
                    ),
                    updatedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
                )
            }
        }
    }
}