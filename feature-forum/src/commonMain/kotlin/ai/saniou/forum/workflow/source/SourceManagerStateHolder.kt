package ai.saniou.forum.workflow.source

import ai.saniou.forum.workflow.source.SourceManagerContract.Event
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Logical snackbar messages; localized by the ViewModel boundary. */
internal sealed interface SourceManagerMessage {
    data object Saved : SourceManagerMessage
    data object Removed : SourceManagerMessage
    data object InvalidBaseUrl : SourceManagerMessage
    data class UnknownError(val detail: String?) : SourceManagerMessage
}

internal sealed interface SourceManagerEffect {
    data class Message(val message: SourceManagerMessage) : SourceManagerEffect
}

private class InvalidSourceUrlException : IllegalArgumentException()

/**
 * The narrow dependency set of the source manager: the catalog calls plus the mutation
 * operations. No service locator, no concrete catalog.
 */
data class SourceManagerDependencies(
    val observeDescriptors: () -> Flow<List<SourceDescriptor>>,
    val upsertDescriptor: suspend (SourceDescriptor) -> Unit,
    val setSourceEnabled: suspend (sourceId: String, enabled: Boolean) -> Unit,
    val removeDescriptor: suspend (sourceId: String) -> Unit,
)

/**
 * Owns source catalog observation, the add/edit sheet and the guarded mutation flow.
 * Plain Kotlin: no DI, Compose, Voyager or hard-coded dispatcher.
 */
class SourceManagerStateHolder(
    private val dependencies: SourceManagerDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SourceManagerUiState())
    val state: StateFlow<SourceManagerUiState> = _state.asStateFlow()

    private val effectChannel = Channel<SourceManagerEffect>(Channel.BUFFERED)
    internal val effects: Flow<SourceManagerEffect> = effectChannel.receiveAsFlow()

    init {
        scope.launch {
            dependencies.observeDescriptors().collect { descriptors ->
                dispatch(SourceManagerAction.DescriptorsLoaded(descriptors))
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.AddDiscourse -> dispatch(SourceManagerAction.AddRequested)
            is Event.Edit -> dispatch(SourceManagerAction.EditRequested(event.descriptor))
            Event.DismissEditor -> dispatch(SourceManagerAction.EditorDismissed)
            is Event.SaveDiscourse -> save(event)
            is Event.SetEnabled -> mutate {
                dependencies.setSourceEnabled(event.sourceId, event.enabled)
            }

            is Event.Remove -> mutate(success = SourceManagerMessage.Removed) {
                dependencies.removeDescriptor(event.sourceId)
            }
        }
    }

    private fun save(event: Event.SaveDiscourse) {
        mutate(success = SourceManagerMessage.Saved) {
            val id = event.id.trim().lowercase()
            val name = event.displayName.trim()
            val url = event.baseUrl.trim().let { if (it.endsWith('/')) it else "$it/" }
            if (!url.startsWith("https://") && !url.startsWith("http://")) {
                throw InvalidSourceUrlException()
            }
            val existing = state.value.editing
            dependencies.upsertDescriptor(
                SourceDescriptor(
                    id = id,
                    type = SourceType.DISCOURSE,
                    displayName = name,
                    baseUrl = url,
                    enabled = existing?.enabled ?: true,
                    options = mapOf("developmentApiKey" to event.developmentApiKey.trim())
                        .filterValues(String::isNotBlank),
                ),
            )
            dispatch(SourceManagerAction.EditorClosed)
        }
    }

    private fun mutate(
        success: SourceManagerMessage? = null,
        action: suspend () -> Unit,
    ) {
        if (state.value.isSaving) return
        dispatch(SourceManagerAction.SavingStarted)
        scope.launch {
            runCatching { action() }
                .onSuccess {
                    success?.let { message ->
                        effectChannel.send(SourceManagerEffect.Message(message))
                    }
                }
                .onFailure { error ->
                    val message = if (error is InvalidSourceUrlException) {
                        SourceManagerMessage.InvalidBaseUrl
                    } else {
                        SourceManagerMessage.UnknownError(error.message)
                    }
                    effectChannel.send(SourceManagerEffect.Message(message))
                }
            dispatch(SourceManagerAction.SavingFinished)
        }
    }

    private fun dispatch(action: SourceManagerAction) {
        _state.update { SourceManagerReducer.reduce(it, action) }
    }
}
