package ai.saniou.forum.workflow.home

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.Source

/**
 * 用于UI显示的板块分组
 *
 * @param id 分组的唯一ID (来自 Channel.groupId)
 * @param name 分组的名称 (来自 Channel.groupName)
 * @param channels 该分组下的板块列表
 */
data class ChannelCategoryUiState(
    val id: String,
    val name: String,
    val channels: List<Channel>,
)

/**
 * The single immutable state of the Channel screen.
 *
 * @property categoriesState 板块列表状态 (Loading/Success/Error)
 * @property expandedGroupId 当前展开的分组 ID
 * @property currentChannel 当前选中的板块
 * @property favoriteChannelIds 收藏的板块ID集合
 * @property toastMessage 提示信息
 * @property currentSourceId 当前选中的数据源
 */
data class ChannelUiState(
    val categoriesState: UiStateWrapper<List<ChannelCategoryUiState>> = UiStateWrapper.Loading,
    val expandedGroupId: String? = null,
    val currentChannel: Channel? = null,
    val favoriteChannelIds: Set<String> = emptySet(),
    val toastMessage: String? = null,
    val notice: Notice? = null,
    val currentSourceId: String = "",
    val availableSources: List<Source> = emptyList(),
    val isCurrentSourceInitialized: Boolean = true,
    val refreshFailures: List<RefreshTaskState> = emptyList(),
    val listAnchor: ListAnchor? = null,
)