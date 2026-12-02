package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.usecase.activity.ClearCompletedActivitiesUseCase
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.activity.ObserveActivityCenterUseCase
import ai.saniou.thread.feature.activity.ActivityCenterContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.error_action_exec_failed
import thread.composeapp.generated.resources.s_fcf7924617

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [ActivityCenterStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class ActivityCenterViewModel(
    observeActivityCenter: ObserveActivityCenterUseCase,
    executeProductAction: ExecuteProductActionUseCase,
    clearCompletedActivities: ClearCompletedActivitiesUseCase,
) : ScreenModel {

    private val holder = ActivityCenterStateHolder(
        dependencies = ActivityCenterDependencies(
            observeActivityCenter = { observeActivityCenter() },
            runningConflictKeys = executeProductAction.runningConflictKeys,
            executeProductAction = { request -> executeProductAction(request) },
            clearCompletedActivities = { clearCompletedActivities() },
            texts = ActivityCenterTextResolver { text ->
                when (text) {
                    ActivityCenterText.ActionFailed -> getString(Res.string.error_action_exec_failed)
                    ActivityCenterText.CompletedCleared -> getString(Res.string.s_fcf7924617)
                }
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<ActivityCenterUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)
}
