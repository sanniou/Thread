package ai.saniou.forum.workflow.source

import ai.saniou.forum.workflow.source.SourceManagerContract.Effect
import ai.saniou.forum.workflow.source.SourceManagerContract.Event
import ai.saniou.thread.domain.usecase.source.ObserveSourceDescriptorsUseCase
import ai.saniou.thread.domain.usecase.source.RemoveSourceDescriptorUseCase
import ai.saniou.thread.domain.usecase.source.SetSourceEnabledUseCase
import ai.saniou.thread.domain.usecase.source.UpsertSourceDescriptorUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_0486e254a8
import thread.feature_forum.generated.resources.s_4c7b4d2d92
import thread.feature_forum.generated.resources.s_d1b88a3484
import thread.feature_forum.generated.resources.s_f63e701a8b

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in [SourceManagerStateHolder]; this
 * class adapts the catalog use cases and resolves logical snackbar messages.
 */
class SourceManagerViewModel(
    observeDescriptors: ObserveSourceDescriptorsUseCase,
    upsertDescriptor: UpsertSourceDescriptorUseCase,
    setSourceEnabled: SetSourceEnabledUseCase,
    removeDescriptor: RemoveSourceDescriptorUseCase,
) : ScreenModel {

    private val holder = SourceManagerStateHolder(
        dependencies = SourceManagerDependencies(
            observeDescriptors = { observeDescriptors() },
            upsertDescriptor = { descriptor -> upsertDescriptor(descriptor) },
            setSourceEnabled = { sourceId, enabled -> setSourceEnabled(sourceId, enabled) },
            removeDescriptor = { sourceId -> removeDescriptor(sourceId) },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<SourceManagerUiState> = holder.state
    val effect: Flow<Effect> = holder.effects.map { it.toContractEffect() }

    fun onEvent(event: Event) = holder.onEvent(event)
}

internal suspend fun SourceManagerEffect.toContractEffect(): Effect = when (this) {
    is SourceManagerEffect.Message -> Effect.Message(
        when (val message = message) {
            SourceManagerMessage.Saved -> getString(Res.string.s_d1b88a3484)
            SourceManagerMessage.Removed -> getString(Res.string.s_0486e254a8)
            SourceManagerMessage.InvalidBaseUrl -> getString(Res.string.s_f63e701a8b)
            is SourceManagerMessage.UnknownError ->
                message.detail ?: getString(Res.string.s_4c7b4d2d92)
        },
    )
}
