package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.user.LoginStrategy

/**
 * The single immutable UI state of the account (user center) screen.
 *
 * @property errorDetail raw failure detail of the account-list load; the screen wraps it in
 * the localized "failed to list accounts" copy. `null` means no error is shown.
 */
data class UserUiState(
    val isLoading: Boolean = true,
    val cookies: List<Account> = emptyList(),
    val errorDetail: String? = null,
    val sourceId: String = "",
    val loginStrategy: LoginStrategy? = null,
)
