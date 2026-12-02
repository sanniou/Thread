package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.feature.inbox.InboxContract.Event
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** User-facing strings the Inbox holder needs; resolved by the composition root. */
sealed interface InboxText {
    data object AllMarkedRead : InboxText
    data class SourceMuted(val sourceId: String) : InboxText
    data class SourceUnmuted(val sourceId: String) : InboxText
    data object ActionFailed : InboxText
}

fun interface InboxTextResolver {
    suspend fun resolve(text: InboxText): String
}

/**
 * The narrow dependency set of the Inbox screen. Nothing here is a service locator:
 * every collaborator is passed by the composition root.
 */
data class InboxDependencies(
    val repository: InboxRepository,
    val links: ContentLinkRepository,
    val texts: InboxTextResolver,
)

/**
 * Owns Inbox orchestration: filter-driven paging and best-effort read/mute/delete mutations.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [InboxReducer].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InboxStateHolder(
    private val dependencies: InboxDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(InboxUiState())
    val state: StateFlow<InboxUiState> = _state.asStateFlow()

    private val _effects = Channel<InboxEffect>(Channel.BUFFERED)
    val effects: Flow<InboxEffect> = _effects.receiveAsFlow()

    /** Drives paging; mirrors the reducer filter so the pager restarts on real changes only. */
    private val filters = MutableStateFlow(InboxFilter())
    private val inboxPagingData = filters
        .flatMapLatest(dependencies.repository::getInbox)
        .cachedIn(scope)

    init {
        dispatch(InboxAction.InboxPagingDataReplaced(inboxPagingData))
        scope.launch {
            dependencies.repository.observeSummary().collect { summary ->
                dispatch(InboxAction.SummaryLoaded(summary))
            }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.QueryChanged -> applyFilter(InboxAction.QueryChanged(event.value))

            is Event.UnreadOnlyChanged ->
                applyFilter(InboxAction.UnreadOnlyChanged(event.value))

            is Event.IncludeMutedChanged ->
                applyFilter(InboxAction.IncludeMutedChanged(event.value))

            is Event.SourceChanged -> applyFilter(InboxAction.SourceChanged(event.sourceId))

            is Event.KindChanged -> applyFilter(InboxAction.KindChanged(event.kind))

            is Event.MarkRead -> launchMutation {
                dependencies.repository.markRead(event.id, event.read)
            }

            Event.MarkAllRead -> launchMutation(
                success = { dependencies.texts.resolve(InboxText.AllMarkedRead) },
            ) {
                dependencies.repository.markAllRead(filters.value)
            }

            is Event.SetSourceMuted -> launchMutation(
                success = {
                    dependencies.texts.resolve(
                        if (event.muted) {
                            InboxText.SourceMuted(event.sourceId)
                        } else {
                            InboxText.SourceUnmuted(event.sourceId)
                        },
                    )
                },
            ) {
                dependencies.repository.setSourceMuted(event.sourceId, event.muted)
            }

            is Event.Delete -> launchMutation {
                dependencies.repository.delete(event.id)
            }

            is Event.OpenReference -> openReference(event.reference)

            Event.MessageShown -> dispatch(InboxAction.MessageShown)
        }
    }

    private fun dispatch(action: InboxAction) {
        _state.update { InboxReducer.reduce(it, action) }
    }

    /** Resolves the reference once and publishes exactly one outcome effect. */
    private fun openReference(reference: ContentReference) {
        scope.launch {
            when (val resolution = dependencies.links.resolveReference(reference)) {
                is LinkResolution.External -> _effects.send(InboxEffect.OpenExternal(resolution.url))
                is LinkResolution.Unsupported -> _effects.send(InboxEffect.Unsupported(resolution.reason))
                is LinkResolution.Internal -> _effects.send(InboxEffect.OpenInternal(resolution.reference))
            }
        }
    }

    /**
     * Reducer owns the filter transition; the paging trigger mirrors the resulting filter so
     * paging and UI can never disagree.
     */
    private fun applyFilter(action: InboxAction) {
        dispatch(action)
        filters.value = _state.value.filter
    }

    private fun launchMutation(
        success: (suspend () -> String)? = null,
        block: suspend () -> Unit,
    ) {
        scope.launch {
            runCatching { block() }.fold(
                onSuccess = {
                    success?.let { message ->
                        dispatch(InboxAction.MessageSet(message()))
                    }
                },
                onFailure = { error ->
                    dispatch(
                        InboxAction.MessageSet(
                            error.message ?: dependencies.texts.resolve(InboxText.ActionFailed),
                        ),
                    )
                },
            )
        }
    }
}
