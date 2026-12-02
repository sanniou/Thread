package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.operations.ObserveOperationsUseCase
import ai.saniou.thread.feature.operations.OperationsContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.error_action_exec_failed
import thread.composeapp.generated.resources.s_2f0f04da11

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [OperationsStateHolder] so it can
 * be tested without Compose, Voyager or a Main dispatcher.
 */
class OperationsViewModel(
    observeOperations: ObserveOperationsUseCase,
    executeProductAction: ExecuteProductActionUseCase,
) : ScreenModel {

    private val holder = OperationsStateHolder(
        dependencies = OperationsDependencies(
            observeOperations = { observeOperations() },
            runningConflictKeys = executeProductAction.runningConflictKeys,
            executeProductAction = { request -> executeProductAction(request) },
            texts = OperationsTextResolver { text ->
                when (text) {
                    OperationsText.ActionFailed -> getString(Res.string.error_action_exec_failed)
                    OperationsText.DiagnosticExportFailed -> getString(Res.string.s_2f0f04da11)
                }
            },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<OperationsUiState> = holder.state

    fun onEvent(event: Event) = holder.onEvent(event)
}
