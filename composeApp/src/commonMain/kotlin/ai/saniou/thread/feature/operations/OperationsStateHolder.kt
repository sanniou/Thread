package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.feature.operations.OperationsContract.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** User-facing strings the Operations holder needs; resolved by the composition root. */
sealed interface OperationsText {
    data object ActionFailed : OperationsText
    data object DiagnosticExportFailed : OperationsText
}

fun interface OperationsTextResolver {
    suspend fun resolve(text: OperationsText): String
}

/**
 * The narrow dependency set of the Operations screen. Nothing here is a service locator:
 * every collaborator is passed by the composition root.
 */
data class OperationsDependencies(
    val observeOperations: () -> Flow<OperationsSnapshot>,
    val runningConflictKeys: Flow<Set<String>>,
    val executeProductAction: suspend (ProductActionRequest) -> Result<ProductActionResult>,
    val texts: OperationsTextResolver,
)

/**
 * Owns Operations orchestration: snapshot/conflict collection, retry/diagnostic actions and the
 * gated diagnostic export.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [OperationsReducer].
 */
class OperationsStateHolder(
    private val dependencies: OperationsDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(OperationsUiState())
    val state: StateFlow<OperationsUiState> = _state.asStateFlow()

    init {
        scope.launch {
            dependencies.observeOperations().collect { snapshot ->
                dispatch(OperationsAction.SnapshotLoaded(snapshot))
            }
        }
        scope.launch {
            dependencies.runningConflictKeys.collect { keys ->
                dispatch(OperationsAction.RunningConflictKeysLoaded(keys))
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.FilterChanged -> dispatch(OperationsAction.FilterChanged(event.filter))

            is Event.Retry -> retry(event.source)

            is Event.ClearDiagnostic -> execute(
                ProductActionRequest(
                    ProductActionType.CLEAR_SOURCE_DIAGNOSTIC,
                    sourceId = event.sourceId,
                ),
            )

            Event.ExportDiagnostic -> exportDiagnostic()

            Event.DiagnosticDismissed -> dispatch(OperationsAction.DiagnosticDismissed)

            Event.MessageShown -> dispatch(OperationsAction.MessageShown)
        }
    }

    private fun dispatch(action: OperationsAction) {
        _state.update { OperationsReducer.reduce(it, action) }
    }

    private fun exportDiagnostic() {
        if (_state.value.isExportingDiagnostic) return
        dispatch(OperationsAction.ExportStarted)
        scope.launch {
            dependencies.executeProductAction(ProductActionRequest(ProductActionType.EXPORT_DIAGNOSTIC))
                .onSuccess { result ->
                    dispatch(OperationsAction.ExportSucceeded(result.message, result.output))
                }
                .onFailure { error ->
                    dispatch(
                        OperationsAction.ExportFailed(
                            error.message
                                ?: dependencies.texts.resolve(OperationsText.DiagnosticExportFailed),
                        ),
                    )
                }
            dispatch(OperationsAction.ExportFinished)
        }
    }

    private fun retry(source: SourceHealth) {
        execute(
            ProductActionRequest(
                ProductActionType.REFRESH_SOURCE,
                sourceId = source.id,
                sourceKind = source.kind,
            ),
        )
    }

    private fun execute(request: ProductActionRequest) {
        scope.launch {
            dependencies.executeProductAction(request).fold(
                onSuccess = { result ->
                    dispatch(OperationsAction.MessageSet(result.message))
                },
                onFailure = { error ->
                    dispatch(
                        OperationsAction.MessageSet(
                            error.message ?: dependencies.texts.resolve(OperationsText.ActionFailed),
                        ),
                    )
                },
            )
        }
    }
}
