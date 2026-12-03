package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One recipient of a private-message topic, in presentation form. */
@Immutable
data class PmParticipantV2(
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
data class PmParticipantsStateV2(
    val topicId: String = "",
    val open: Boolean = false,
    val loading: Boolean = false,
    val participants: List<PmParticipantV2> = emptyList(),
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

    val pendingRemove: PmParticipantV2?
        get() = confirmRemove?.let { name -> participants.firstOrNull { it.username == name } }
}

sealed interface PmParticipantsEventV2 {
    data object Open : PmParticipantsEventV2
    data object Close : PmParticipantsEventV2
    data object Reload : PmParticipantsEventV2
    data class ParticipantsLoaded(val participants: List<PmParticipantV2>) : PmParticipantsEventV2
    data class LoadFailed(val message: String) : PmParticipantsEventV2

    data class QueryChanged(val value: String) : PmParticipantsEventV2
    data object SubmitAdd : PmParticipantsEventV2
    data class AddSucceeded(val username: String) : PmParticipantsEventV2
    data class AddFailed(val message: String) : PmParticipantsEventV2

    data class RequestRemove(val username: String) : PmParticipantsEventV2
    data object CancelRemove : PmParticipantsEventV2
    data object ConfirmRemove : PmParticipantsEventV2
    data class RemoveSucceeded(val username: String) : PmParticipantsEventV2
    data class RemoveFailed(val message: String) : PmParticipantsEventV2
    data object DismissBanner : PmParticipantsEventV2
}

sealed interface PmParticipantsEffectV2 {
    data object Load : PmParticipantsEffectV2
    data class Add(val username: String) : PmParticipantsEffectV2
    data class Remove(val username: String) : PmParticipantsEffectV2
}

/** Pure transitions for the participants sheet. */
object PmParticipantsReducerV2 {
    fun reduce(
        state: PmParticipantsStateV2,
        event: PmParticipantsEventV2,
    ): PmParticipantsStateV2 = when (event) {
        PmParticipantsEventV2.Open -> state.copy(open = true, error = null)
        PmParticipantsEventV2.Close -> state.copy(
            open = false,
            confirmRemove = null,
            query = "",
            addError = null,
            removeError = null,
            banner = null,
        )

        PmParticipantsEventV2.Reload -> state.copy(
            loading = state.participants.isEmpty(),
            error = null,
        )

        is PmParticipantsEventV2.ParticipantsLoaded -> state.copy(
            participants = event.participants.distinctBy { it.username },
            loading = false,
            error = null,
        )

        is PmParticipantsEventV2.LoadFailed -> state.copy(
            loading = false,
            error = event.message,
        )

        is PmParticipantsEventV2.QueryChanged -> state.copy(query = event.value, addError = null)
        PmParticipantsEventV2.SubmitAdd -> if (!state.canAdd) {
            state
        } else {
            state.copy(adding = true, addError = null)
        }

        is PmParticipantsEventV2.AddSucceeded -> state.copy(
            adding = false,
            query = "",
            addError = null,
            loading = true,
            banner = "已邀请 @${event.username}",
        )

        is PmParticipantsEventV2.AddFailed -> state.copy(
            adding = false,
            addError = event.message,
        )

        is PmParticipantsEventV2.RequestRemove -> state.copy(
            confirmRemove = event.username,
            removeError = null,
        )

        PmParticipantsEventV2.CancelRemove -> state.copy(confirmRemove = null, removeError = null)
        PmParticipantsEventV2.ConfirmRemove -> state.copy(
            removing = state.confirmRemove != null,
            removeError = null,
        )

        is PmParticipantsEventV2.RemoveSucceeded -> state.copy(
            removing = false,
            confirmRemove = null,
            loading = true,
            banner = "已移除 @${event.username}",
        )

        is PmParticipantsEventV2.RemoveFailed -> state.copy(
            removing = false,
            removeError = event.message,
        )

        PmParticipantsEventV2.DismissBanner -> state.copy(banner = null)
    }

    fun effects(
        state: PmParticipantsStateV2,
        event: PmParticipantsEventV2,
    ): List<PmParticipantsEffectV2> = when (event) {
        PmParticipantsEventV2.Open -> listOf(PmParticipantsEffectV2.Load)
        PmParticipantsEventV2.Reload -> listOf(PmParticipantsEffectV2.Load)
        PmParticipantsEventV2.SubmitAdd ->
            if (state.query.isNotBlank() && state.adding) {
                listOf(PmParticipantsEffectV2.Add(state.query.trim()))
            } else {
                emptyList()
            }

        PmParticipantsEventV2.ConfirmRemove -> state.confirmRemove?.let {
            listOf(PmParticipantsEffectV2.Remove(it))
        }.orEmpty()

        is PmParticipantsEventV2.AddSucceeded,
        is PmParticipantsEventV2.RemoveSucceeded,
        -> listOf(PmParticipantsEffectV2.Load)

        else -> emptyList()
    }
}

/**
 * Owns one PM topic's participant sheet.
 *
 * Every mutation is followed by a real re-read, so the list always reflects the
 * server's `allowed_users` rather than an optimistic guess.
 */
class PmParticipantsStoreV2(
    private val dependencies: ThreadDependenciesV2,
    private val topicId: String,
    private val scope: CoroutineScope,
    initialState: PmParticipantsStateV2 = PmParticipantsStateV2(topicId = topicId),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<PmParticipantsStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var addJob: Job? = null
    private var removeJob: Job? = null

    fun dispatch(event: PmParticipantsEventV2) {
        val previous = mutableState.value
        val next = PmParticipantsReducerV2.reduce(previous, event)
        if (next != previous) mutableState.value = next
        PmParticipantsReducerV2.effects(next, event).forEach(::execute)
    }

    fun stop() {
        loadJob?.cancel()
        addJob?.cancel()
        removeJob?.cancel()
    }

    private fun execute(effect: PmParticipantsEffectV2) {
        when (effect) {
            PmParticipantsEffectV2.Load -> load()
            is PmParticipantsEffectV2.Add -> add(effect.username)
            is PmParticipantsEffectV2.Remove -> remove(effect.username)
        }
    }

    private fun load() {
        loadJob?.cancel()
        mutableState.value = mutableState.value.copy(loading = true, error = null)
        loadJob = scope.launch {
            dependencies.pmParticipants(topicId).fold(
                onSuccess = {
                    dispatch(PmParticipantsEventV2.ParticipantsLoaded(it))
                },
                onFailure = {
                    dispatch(PmParticipantsEventV2.LoadFailed(it.message ?: "读取参与者失败"))
                },
            )
        }
    }

    private fun add(username: String) {
        addJob?.cancel()
        addJob = scope.launch {
            dependencies.addPmParticipant(topicId, username).fold(
                onSuccess = { dispatch(PmParticipantsEventV2.AddSucceeded(username)) },
                onFailure = {
                    dispatch(PmParticipantsEventV2.AddFailed(it.message ?: "邀请失败"))
                },
            )
        }
    }

    private fun remove(username: String) {
        removeJob?.cancel()
        removeJob = scope.launch {
            dependencies.removePmParticipant(topicId, username).fold(
                onSuccess = { dispatch(PmParticipantsEventV2.RemoveSucceeded(username)) },
                onFailure = {
                    dispatch(PmParticipantsEventV2.RemoveFailed(it.message ?: "移除失败"))
                },
            )
        }
    }
}
