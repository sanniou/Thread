package ai.saniou.forum.workflow.trend

import ai.saniou.thread.domain.model.TrendItem

/**
 * 趋势页面的 UI 事件与副作用定义。
 *
 * 状态模型见 [TrendUiState]，状态迁移见 [TrendReducer]。
 */
interface TrendContract {
    /** Compatibility alias: the screen state is [TrendUiState]. */
    typealias State = TrendUiState

    /**
     * UI 事件
     */
    sealed interface Event {
        object Refresh : Event
        data class OnTrendItemClick(val item: TrendItem) : Event
        data class SelectSource(val sourceId: String) : Event
        data class SelectTab(val tabId: String) : Event
        data class SelectDate(val dayOffset: Int) : Event
        /** 推荐流「不感兴趣」 */
        data class NotInterested(val item: TrendItem) : Event
    }

    /**
     * 副作用
     */
    sealed interface Effect {
        data class ShowSnackbar(val message: String) : Effect
        data class NavigateToThread(val topicId: String, val sourceId: String) : Effect

        /** Trend item is a topic aggregation entry, not a thread. */
        data class NavigateToTopicHub(
            val topicId: String,
            val topicName: String,
            val sourceId: String,
        ) : Effect
    }
}
