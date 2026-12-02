package ai.saniou.forum.workflow.topic

/**
 * 定义 Forum 功能模块的 UI 事件与副作用。
 *
 * 状态模型见 [TopicUiState]，状态迁移见 [TopicReducer]。
 */
interface TopicContract {
    /**
     * UI 事件，代表所有用户交互或生命周期事件
     */
    sealed interface Event {
        /**
         * 刷新当前板块
         */
        object Refresh : Event

        /**
         * 滚动到顶部
         */
        object ScrollToTop : Event

        /**
         * 跳转到指定页码
         */
        data class JumpToPage(val page: Int) : Event

        /**
         * 切换板块信息弹窗的显示状态
         */
        data class ToggleInfoDialog(val show: Boolean) : Event

        /**
         * 显示缓存数据 (降级模式)
         */
        object ShowCache : Event

        /** Sign into the current channel (when source supports it). */
        object SignChannel : Event

        /** Load and show forum rules (when source supports it). */
        object LoadForumRules : Event

        data class ToggleRulesDialog(val show: Boolean) : Event

        object ActionMessageShown : Event
    }

    /**
     * UI 副作用，用于处理一次性事件，如导航、Toast 等
     */
    sealed interface Effect {
        /**
         * 滚动到顶部
         */
        object ScrollToTop : Effect
    }
}