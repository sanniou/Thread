package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionRequest

interface ActivityCenterContract {
    enum class Filter {
        ATTENTION,
        ALL,
        RUNNING,
        DRAFTS,
        HISTORY;

        fun accepts(item: ActivityItem): Boolean = when (this) {
            ATTENTION -> item.state in setOf(ActivityState.ACTION_REQUIRED, ActivityState.FAILED, ActivityState.READY)
            ALL -> true
            RUNNING -> item.state == ActivityState.RUNNING
            DRAFTS -> item.kind == ActivityKind.DRAFT && item.state != ActivityState.COMPLETED
            HISTORY -> item.state == ActivityState.COMPLETED
        }
    }

    sealed interface Event {
        data class FilterChanged(val value: Filter) : Event
        data class QueryChanged(val value: String) : Event
        data class Execute(val request: ProductActionRequest) : Event
        data object ConfirmDangerAction : Event
        data object DismissDangerAction : Event
        data object ClearCompleted : Event
        data object DismissOutput : Event
        data object MessageShown : Event
    }
}
