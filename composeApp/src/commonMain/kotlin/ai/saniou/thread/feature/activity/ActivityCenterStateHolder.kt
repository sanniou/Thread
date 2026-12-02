package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ProductActionDanger
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.feature.activity.ActivityCenterContract.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** User-facing strings the Activity Center holder needs; resolved by the composition root. */
sealed interface ActivityCenterText {
    data object ActionFailed : ActivityCenterText
    data object CompletedCleared : ActivityCenterText
}

fun interface ActivityCenterTextResolver {
    suspend fun resolve(text: ActivityCenterText): String
}

/**
 * The narrow dependency set of the Activity Center screen. Nothing here is a service locator:
 * every collaborator is passed by the composition root.
 */
data class ActivityCenterDependencies(
    val observeActivityCenter: () -> Flow<ActivityCenterSnapshot>,
    val runningConflictKeys: Flow<Set<String>>,
    val executeProductAction: suspend (ProductActionRequest) -> Result<ProductActionResult>,
    val clearCompletedActivities: suspend () -> Unit,
    val texts: ActivityCenterTextResolver,
)

/**
 * Owns Activity Center orchestration: snapshot/conflict collection, danger confirmation gating
 * and product-action execution feedback.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [ActivityCenterReducer].
 */
class ActivityCenterStateHolder(
    private val dependencies: ActivityCenterDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ActivityCenterUiState())
    val state: StateFlow<ActivityCenterUiState> = _state.asStateFlow()

    init {
        scope.launch {
            dependencies.observeActivityCenter().collect { snapshot ->
                dispatch(ActivityCenterAction.SnapshotLoaded(snapshot))
            }
        }
        scope.launch {
            dependencies.runningConflictKeys.collect { keys ->
                dispatch(ActivityCenterAction.RunningConflictKeysLoaded(keys))
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.FilterChanged ->
                dispatch(ActivityCenterAction.FilterChanged(event.value))

            is Event.QueryChanged ->
                dispatch(ActivityCenterAction.QueryChanged(event.value))

            is Event.Execute -> {
                if (event.request.danger == ProductActionDanger.NORMAL) {
                    execute(event.request)
                } else {
                    dispatch(ActivityCenterAction.ConfirmationRequested(event.request))
                }
            }

            Event.ConfirmDangerAction -> _state.value.pendingDangerAction?.let(::execute)

            Event.DismissDangerAction ->
                dispatch(ActivityCenterAction.ConfirmationDismissed)

            Event.ClearCompleted -> clearCompleted()

            Event.DismissOutput -> dispatch(ActivityCenterAction.OutputDismissed)

            Event.MessageShown -> dispatch(ActivityCenterAction.MessageShown)
        }
    }

    private fun dispatch(action: ActivityCenterAction) {
        _state.update { ActivityCenterReducer.reduce(it, action) }
    }

    private fun clearCompleted() {
        scope.launch {
            dependencies.clearCompletedActivities()
            dispatch(
                ActivityCenterAction.MessageSet(
                    dependencies.texts.resolve(ActivityCenterText.CompletedCleared),
                ),
            )
        }
    }

    private fun execute(request: ProductActionRequest) {
        if (request.conflictKey in _state.value.runningConflictKeys) return
        dispatch(ActivityCenterAction.PendingActionCleared)
        scope.launch {
            dependencies.executeProductAction(request).fold(
                onSuccess = { result ->
                    dispatch(
                        ActivityCenterAction.ActionCompleted(
                            message = result.message,
                            outputTitle = result.output?.let { request.type.name.replace('_', ' ') },
                            outputPayload = result.output,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ActivityCenterAction.ActionFailed(
                            error.message ?: dependencies.texts.resolve(ActivityCenterText.ActionFailed),
                        ),
                    )
                },
            )
        }
    }
}
