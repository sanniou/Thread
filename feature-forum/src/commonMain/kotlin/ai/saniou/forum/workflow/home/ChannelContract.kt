package ai.saniou.forum.workflow.home

import ai.saniou.thread.domain.model.forum.Channel

/**
 * 定义 Channel 功能模块的 UI 事件。
 *
 * 状态模型见 [ChannelUiState]，状态迁移见 [ChannelReducer]。
 */
interface ChannelContract {

    /**
     * UI 事件
     */
    sealed interface Event {
        /**
         * 加载所有板块分类
         */
        object LoadCategories : Event

        /**
         * 切换分类的展开/折叠状态
         * @param groupId 分组 ID
         */
        data class ToggleCategory(val groupId: String) : Event

        /**
         * 选中一个板块
         * @param channel 选中的板块
         */
        data class SelectChannel(val channel: Channel) : Event

        /**
         * 选中主页 (Dashboard)
         */
        object SelectHome : Event

        /**
         * 切换一个板块的收藏状态
         * @param channel 要切换的板块
         */
        data class ToggleFavorite(val channel: Channel) : Event

        /**
         * 提示信息已显示
         */
        object ToastShown : Event

        /**
         * 标记公告为已读
         */
        object MarkNoticeRead : Event

        /**
         * 切换数据源
         * @param sourceId 数据源 ID
         */
        data class SelectSource(val sourceId: String) : Event
        data class ListPositionChanged(val contextKey: String, val index: Int, val offset: Int) : Event

        /** Import shortcut from the empty state: route the shell to Settings. */
        object OpenImport : Event

        /** Cache-health shortcut: route the shell to Operations. */
        object OpenHealth : Event

        /** One-tap sign for favorite channels of the current source (when supported). */
        object SignFavorites : Event
    }
}