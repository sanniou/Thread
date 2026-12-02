package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.user.LoginSourceUseCase
import ai.saniou.forum.workflow.user.UserContract.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The narrow dependency set of the account screen, built by the composition root. */
data class UserDependencies(
    val getAvailableSources: GetAvailableSourcesUseCase,
    val accounts: AccountRepository,
    val login: LoginSourceUseCase,
)

/** Holder-facing effects carry logical messages so the holder needs no resources. */
internal sealed interface UserEffect {
    data class ShowMessage(val message: UserMessage) : UserEffect
}

internal sealed interface UserMessage {
    data class AddAccountFailed(val detail: String) : UserMessage
    data class DeleteAccountFailed(val detail: String) : UserMessage
}

/**
 * Owns account-list observation, login and reorder persistence.
 *
 * A new [Event.LoadData] cancels the previous observation, so switching sources never mixes
 * accounts. The holder is a plain class and runs on the injected [scope].
 */
class UserStateHolder(
    private val dependencies: UserDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(UserUiState())
    val state: StateFlow<UserUiState> = _state.asStateFlow()

    private val _effects = Channel<UserEffect>(Channel.BUFFERED)
    internal val effects: Flow<UserEffect> = _effects.receiveAsFlow()

    private var accountCollection: Job? = null

    fun onEvent(event: Event) {
        when (event) {
            is Event.LoadData -> loadData(event.sourceId)
            is Event.AddAccount -> addAccount(event.inputs)
            is Event.DeleteAccount -> deleteAccount(event.account)
            is Event.UpdateAccountOrder -> updateAccountOrder(event.accounts)
        }
    }

    private fun loadData(sourceId: String) {
        accountCollection?.cancel()
        dispatch(UserAction.LoadStarted(sourceId))
        accountCollection = scope.launch {
            try {
                val source = dependencies.getAvailableSources().first().find { it.id == sourceId }
                dispatch(
                    UserAction.LoginStrategyLoaded(
                        source?.takeIf { it.capabilities.supportsLogin }?.loginStrategy,
                    ),
                )
                dependencies.accounts.getAccounts(sourceId).collectLatest { accounts ->
                    dispatch(UserAction.AccountsLoaded(accounts))
                }
            } catch (error: Exception) {
                dispatch(UserAction.LoadFailed(error.message.orEmpty()))
            }
        }
    }

    private fun addAccount(inputs: Map<String, String>) {
        scope.launch {
            try {
                dependencies.login(_state.value.sourceId, inputs)
            } catch (error: Exception) {
                emit(UserEffect.ShowMessage(UserMessage.AddAccountFailed(error.message.orEmpty())))
            }
        }
    }

    private fun deleteAccount(account: Account) {
        scope.launch {
            try {
                dependencies.accounts.deleteAccount(account.id)
            } catch (error: Exception) {
                emit(
                    UserEffect.ShowMessage(UserMessage.DeleteAccountFailed(error.message.orEmpty())),
                )
            }
        }
    }

    private fun updateAccountOrder(newList: List<Account>) {
        dispatch(UserAction.AccountOrderChanged(newList))
        scope.launch {
            newList.forEachIndexed { index, account ->
                dependencies.accounts.updateAccount(account.copy(sort = index.toLong()))
            }
        }
    }

    private fun dispatch(action: UserAction) {
        _state.update { UserReducer.reduce(it, action) }
    }

    private suspend fun emit(effect: UserEffect) {
        _effects.send(effect)
    }
}
