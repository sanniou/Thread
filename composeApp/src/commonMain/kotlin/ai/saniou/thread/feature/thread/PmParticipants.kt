package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One recipient of a private-message topic, in presentation form. */
@Immutable
data class PmParticipant(
    val userId: String = "",
    val username: String,
    val name: String? = null,
) {
    init {
        require(username.isNotBlank()) { "Participant needs a username" }
    }

    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: username
}

/**
 * Participants sheet state.
 *
 * [participants] always comes from the source's real `allowed_users` answer;
 * [adding]/[removing] only cover the in-flight call, and a successful mutation
 * triggers a re-read instead of patching the list locally.
 */
@Immutable
data class PmParticipantsState(
    val topicId: String = "",
    val open: Boolean = false,
    val loading: Boolean = false,
    val participants: List<PmParticipant> = emptyList(),
    val error: String? = null,
    val query: String = "",
    val adding: Boolean = false,
    val addError: String? = null,
    val confirmRemove: String? = null,
    val removing: Boolean = false,
    val removeError: String? = null,
    val banner: String? = null,
) {
    val canAdd: Boolean get() = query.isNotBlank() && !adding

    val pendingRemove: PmParticipant?
        get() = confirmRemove?.let { name -> participants.firstOrNull { it.username == name } }
}

sealed interface PmParticipantsEvent {
    data object Open : PmParticipantsEvent
    data object Close : PmParticipantsEvent
    data object Reload : PmParticipantsEvent
    data class ParticipantsLoaded(val participants: List<PmParticipant>) : PmParticipantsEvent
    data class LoadFailed(val message: String) : PmParticipantsEvent

    data class QueryChanged(val value: String) : PmParticipantsEvent
    data object SubmitAdd : PmParticipantsEvent
    data class AddSucceeded(val username: String) : PmParticipantsEvent
    data class AddFailed(val message: String) : PmParticipantsEvent

    data class RequestRemove(val username: String) : PmParticipantsEvent
    data object CancelRemove : PmParticipantsEvent
    data object ConfirmRemove : PmParticipantsEvent
    data class RemoveSucceeded(val username: String) : PmParticipantsEvent
    data class RemoveFailed(val message: String) : PmParticipantsEvent
    data object DismissBanner : PmParticipantsEvent
}

sealed interface PmParticipantsEffect {
    data object Load : PmParticipantsEffect
    data class Add(val username: String) : PmParticipantsEffect
    data class Remove(val username: String) : PmParticipantsEffect
}

/** Pure transitions for the participants sheet. */
object PmParticipantsReducer {
    fun reduce(
        state: PmParticipantsState,
        event: PmParticipantsEvent,
    ): PmParticipantsState = when (event) {
        PmParticipantsEvent.Open -> state.copy(open = true, error = null)
        PmParticipantsEvent.Close -> state.copy(
            open = false,
            confirmRemove = null,
            query = "",
            addError = null,
            removeError = null,
            banner = null,
        )

        PmParticipantsEvent.Reload -> state.copy(
            loading = state.participants.isEmpty(),
            error = null,
        )

        is PmParticipantsEvent.ParticipantsLoaded -> state.copy(
            participants = event.participants.distinctBy { it.username },
            loading = false,
            error = null,
        )

        is PmParticipantsEvent.LoadFailed -> state.copy(
            loading = false,
            error = event.message,
        )

        is PmParticipantsEvent.QueryChanged -> state.copy(query = event.value, addError = null)
        PmParticipantsEvent.SubmitAdd -> if (!state.canAdd) {
            state
        } else {
            state.copy(adding = true, addError = null)
        }

        is PmParticipantsEvent.AddSucceeded -> state.copy(
            adding = false,
            query = "",
            addError = null,
            loading = true,
            banner = "已邀请 @${event.username}",
        )

        is PmParticipantsEvent.AddFailed -> state.copy(
            adding = false,
            addError = event.message,
        )

        is PmParticipantsEvent.RequestRemove -> state.copy(
            confirmRemove = event.username,
            removeError = null,
        )

        PmParticipantsEvent.CancelRemove -> state.copy(confirmRemove = null, removeError = null)
        PmParticipantsEvent.ConfirmRemove -> state.copy(
            removing = state.confirmRemove != null,
            removeError = null,
        )

        is PmParticipantsEvent.RemoveSucceeded -> state.copy(
            removing = false,
            confirmRemove = null,
            loading = true,
            banner = "已移除 @${event.username}",
        )

        is PmParticipantsEvent.RemoveFailed -> state.copy(
            removing = false,
            removeError = event.message,
        )

        PmParticipantsEvent.DismissBanner -> state.copy(banner = null)
    }

    fun effects(
        state: PmParticipantsState,
        event: PmParticipantsEvent,
    ): List<PmParticipantsEffect> = when (event) {
        PmParticipantsEvent.Open -> listOf(PmParticipantsEffect.Load)
        PmParticipantsEvent.Reload -> listOf(PmParticipantsEffect.Load)
        PmParticipantsEvent.SubmitAdd ->
            if (state.query.isNotBlank() && state.adding) {
                listOf(PmParticipantsEffect.Add(state.query.trim()))
            } else {
                emptyList()
            }

        PmParticipantsEvent.ConfirmRemove -> state.confirmRemove?.let {
            listOf(PmParticipantsEffect.Remove(it))
        }.orEmpty()

        is PmParticipantsEvent.AddSucceeded,
        is PmParticipantsEvent.RemoveSucceeded,
        -> listOf(PmParticipantsEffect.Load)

        else -> emptyList()
    }
}

/**
 * Owns one PM topic's participant sheet.
 *
 * Every mutation is followed by a real re-read, so the list always reflects the
 * server's `allowed_users` rather than an optimistic guess.
 */
class PmParticipantsStore(
    private val dependencies: ThreadDependencies,
    private val topicId: String,
    private val scope: CoroutineScope,
    initialState: PmParticipantsState = PmParticipantsState(topicId = topicId),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<PmParticipantsState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var addJob: Job? = null
    private var removeJob: Job? = null

    fun dispatch(event: PmParticipantsEvent) {
        val previous = mutableState.value
        val next = PmParticipantsReducer.reduce(previous, event)
        if (next != previous) mutableState.value = next
        PmParticipantsReducer.effects(next, event).forEach(::execute)
    }

    fun stop() {
        loadJob?.cancel()
        addJob?.cancel()
        removeJob?.cancel()
    }

    private fun execute(effect: PmParticipantsEffect) {
        when (effect) {
            PmParticipantsEffect.Load -> load()
            is PmParticipantsEffect.Add -> add(effect.username)
            is PmParticipantsEffect.Remove -> remove(effect.username)
        }
    }

    private fun load() {
        loadJob?.cancel()
        mutableState.value = mutableState.value.copy(loading = true, error = null)
        loadJob = scope.launch {
            dependencies.pmParticipants(topicId).fold(
                onSuccess = {
                    dispatch(PmParticipantsEvent.ParticipantsLoaded(it))
                },
                onFailure = {
                    dispatch(PmParticipantsEvent.LoadFailed(it.message ?: "读取参与者失败"))
                },
            )
        }
    }

    private fun add(username: String) {
        addJob?.cancel()
        addJob = scope.launch {
            dependencies.addPmParticipant(topicId, username).fold(
                onSuccess = { dispatch(PmParticipantsEvent.AddSucceeded(username)) },
                onFailure = {
                    dispatch(PmParticipantsEvent.AddFailed(it.message ?: "邀请失败"))
                },
            )
        }
    }

    private fun remove(username: String) {
        removeJob?.cancel()
        removeJob = scope.launch {
            dependencies.removePmParticipant(topicId, username).fold(
                onSuccess = { dispatch(PmParticipantsEvent.RemoveSucceeded(username)) },
                onFailure = {
                    dispatch(PmParticipantsEvent.RemoveFailed(it.message ?: "移除失败"))
                },
            )
        }
    }
}
