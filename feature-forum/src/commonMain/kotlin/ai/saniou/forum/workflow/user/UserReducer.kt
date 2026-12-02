package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginStrategy

/** Everything that can happen to the account screen, including async completions. */
sealed interface UserAction {
    data class LoadStarted(val sourceId: String) : UserAction
    data class LoginStrategyLoaded(val strategy: LoginStrategy?) : UserAction

    /** Accounts are stored sorted by their persisted `sort` index. */
    data class AccountsLoaded(val accounts: List<Account>) : UserAction
    data class LoadFailed(val detail: String) : UserAction

    /** Optimistic local reorder; persistence happens in the holder. */
    data class AccountOrderChanged(val accounts: List<Account>) : UserAction
}

/**
 * Pure, synchronous state transitions for the account screen.
 *
 * No coroutines, repositories or resources here: given the same state and action the result
 * is always identical.
 */
object UserReducer {
    fun reduce(state: UserUiState, action: UserAction): UserUiState = when (action) {
        is UserAction.LoadStarted -> state.copy(
            isLoading = true,
            errorDetail = null,
            sourceId = action.sourceId,
            loginStrategy = null,
        )

        is UserAction.LoginStrategyLoaded -> state.copy(loginStrategy = action.strategy)

        is UserAction.AccountsLoaded -> state.copy(
            isLoading = false,
            cookies = action.accounts.sortedBy(Account::sort),
        )

        is UserAction.LoadFailed -> state.copy(
            isLoading = false,
            errorDetail = action.detail,
        )

        is UserAction.AccountOrderChanged -> state.copy(cookies = action.accounts)
    }
}
