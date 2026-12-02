package ai.saniou.forum.workflow.reference

import ai.saniou.thread.domain.usecase.post.GetReferenceUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_03e6f0a74a

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [ReferenceStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class ReferenceViewModel(
    getReferenceUseCase: GetReferenceUseCase,
) : ScreenModel {

    private val holder = ReferenceStateHolder(
        dependencies = ReferenceDependencies(
            getReference = getReferenceUseCase,
            failureMessage = { detail -> getString(Res.string.s_03e6f0a74a, detail.orEmpty()) },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<ReferenceUiState> = holder.state

    /** Legacy name still consumed by the topic detail screen; identical to [state]. */
    val uiState: StateFlow<ReferenceUiState> = holder.state

    fun onEvent(event: ReferenceContract.Event) = holder.onEvent(event)
}
