package ai.saniou.forum.workflow.home

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.workspace.ForumWorkspaceState
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshStatus
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.Source
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Everything that can happen to the Channel screen, including async completions. */
sealed interface ChannelAction {
    data class SourcesChanged(
        val sources: List<Source>,
        val restoredSourceId: String?,
        val savedSourceId: String?,
    ) : ChannelAction

    data class SourceSelected(val sourceId: String) : ChannelAction
    data class SourceInitializationChanged(val initialized: Boolean) : ChannelAction
    data object CatalogLoading : ChannelAction

    data class CatalogLoaded(
        val groups: List<ChannelCategoryUiState>,
        val favoriteChannelIds: Set<String>,
        val restoredChannel: Channel?,
    ) : ChannelAction

    data class CatalogFailed(val error: AppError) : ChannelAction
    data class WorkspaceRestored(val forum: ForumWorkspaceState) : ChannelAction
    data class RefreshDiagnosticsChanged(val tasks: Collection<RefreshTaskState>) : ChannelAction
    data class ExpandedGroupToggled(val groupId: String) : ChannelAction
    data class ChannelSelected(val channel: Channel) : ChannelAction
    data object HomeSelected : ChannelAction
    data class ListAnchorChanged(val anchor: ListAnchor) : ChannelAction
    data class NoticeLoaded(val notice: Notice?) : ChannelAction
    data class ToastRaised(val message: String) : ChannelAction
    data object ToastShown : ChannelAction
}

/**
 * Pure, synchronous transitions for the Channel screen.
 *
 * No coroutines, repositories, Compose or logging here: same state + action always produces
 * the same result, so every transition is testable without fakes.
 */
object ChannelReducer {

    const val FAVORITE_GROUP_ID = "-2"
    const val RECENT_GROUP_ID = "-3"
    const val CATALOG_REFRESH_KEY_PREFIX = "forum:"
    const val CATALOG_REFRESH_KEY_SUFFIX = ":catalog"

    fun reduce(state: ChannelUiState, action: ChannelAction): ChannelUiState = when (action) {
        is ChannelAction.SourcesChanged -> reduceSourcesChanged(state, action)
        is ChannelAction.SourceSelected -> state.copy(currentSourceId = action.sourceId)
        is ChannelAction.SourceInitializationChanged -> state.copy(
            isCurrentSourceInitialized = action.initialized,
        )

        ChannelAction.CatalogLoading -> state.copy(categoriesState = UiStateWrapper.Loading)
        is ChannelAction.CatalogLoaded -> reduceCatalogLoaded(state, action)
        is ChannelAction.CatalogFailed -> state.copy(categoriesState = UiStateWrapper.Error(action.error))
        is ChannelAction.WorkspaceRestored -> state.copy(
            expandedGroupId = action.forum.expandedGroupId,
            listAnchor = action.forum.listAnchor,
        )

        is ChannelAction.RefreshDiagnosticsChanged -> state.copy(
            refreshFailures = action.tasks.filter { task ->
                task.status == RefreshStatus.FAILED &&
                    task.key == "$CATALOG_REFRESH_KEY_PREFIX${state.currentSourceId}$CATALOG_REFRESH_KEY_SUFFIX"
            },
        )

        is ChannelAction.ExpandedGroupToggled -> state.copy(
            expandedGroupId = if (state.expandedGroupId == action.groupId) null else action.groupId,
        )

        is ChannelAction.ChannelSelected -> state.copy(
            currentChannel = action.channel,
            expandedGroupId = action.channel.groupId,
        )

        ChannelAction.HomeSelected -> state.copy(currentChannel = null)
        is ChannelAction.ListAnchorChanged -> state.copy(listAnchor = action.anchor)
        is ChannelAction.NoticeLoaded -> state.copy(notice = action.notice)
        is ChannelAction.ToastRaised -> state.copy(toastMessage = action.message)
        ChannelAction.ToastShown -> state.copy(toastMessage = null)
    }

    /**
     * Builds the drawer groups: recent (when present), favorites, then non-blank forum groups
     * in repository order. Pure so grouping/ordering can be asserted without a holder.
     */
    fun buildGroups(
        forums: List<Channel>,
        favorites: List<Channel>,
        recent: List<Channel>,
        labels: ChannelGroupLabels,
    ): List<ChannelCategoryUiState> {
        val favoriteGroup = ChannelCategoryUiState(
            id = FAVORITE_GROUP_ID,
            name = labels.favorites,
            channels = favorites,
        )
        val recentGroup = ChannelCategoryUiState(
            id = RECENT_GROUP_ID,
            name = labels.recent,
            channels = recent,
        )
        val forumGroups = forums
            .groupBy { it.groupName }
            .mapNotNull { (groupName, forumList) ->
                if (groupName.isBlank()) return@mapNotNull null
                ChannelCategoryUiState(
                    id = forumList.first().groupId,
                    name = groupName,
                    channels = forumList,
                )
            }
        return buildList {
            if (recent.isNotEmpty()) add(recentGroup)
            add(favoriteGroup)
            addAll(forumGroups)
        }
    }

    private fun reduceSourcesChanged(
        state: ChannelUiState,
        action: ChannelAction.SourcesChanged,
    ): ChannelUiState {
        if (action.sources.isEmpty()) {
            return state.copy(
                availableSources = emptyList(),
                currentSourceId = "",
                isCurrentSourceInitialized = true,
                categoriesState = UiStateWrapper.Success(emptyList()),
                currentChannel = null,
            )
        }
        val targetId = action.sources.firstOrNull { it.id == state.currentSourceId }?.id
            ?: action.sources.firstOrNull { it.id == action.restoredSourceId }?.id
            ?: action.sources.firstOrNull { it.id == action.savedSourceId }?.id
            ?: action.sources.first().id
        return state.copy(
            availableSources = action.sources,
            currentSourceId = targetId,
        )
    }

    private fun reduceCatalogLoaded(
        state: ChannelUiState,
        action: ChannelAction.CatalogLoaded,
    ): ChannelUiState {
        val isInitialLoad = state.categoriesState !is UiStateWrapper.Success
        return state.copy(
            categoriesState = UiStateWrapper.Success(action.groups),
            favoriteChannelIds = action.favoriteChannelIds,
            expandedGroupId = if (isInitialLoad) {
                action.restoredChannel?.groupId ?: state.expandedGroupId
            } else {
                state.expandedGroupId
            },
            currentChannel = if (isInitialLoad) action.restoredChannel else state.currentChannel,
        )
    }
}

/**
 * Shared state holder used by the Channel sub-holders. It is the only writer of [ChannelUiState]
 * and it never exposes a mutable flow.
 */
class ChannelStateStore(initial: ChannelUiState = ChannelUiState()) {
    private val mutableState = MutableStateFlow(initial)
    val state: StateFlow<ChannelUiState> = mutableState.asStateFlow()

    fun dispatch(action: ChannelAction) {
        mutableState.update { ChannelReducer.reduce(it, action) }
    }
}