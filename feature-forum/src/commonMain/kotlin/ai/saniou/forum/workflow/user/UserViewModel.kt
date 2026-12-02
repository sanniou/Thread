package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserContract.Event
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.user.LoginSourceUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [UserStateHolder] so it can be
 * tested without Compose, Voyager or a Main dispatcher.
 */
class UserViewModel(
    getAvailableSourcesUseCase: GetAvailableSourcesUseCase,
    accountRepository: AccountRepository,
    loginSourceUseCase: LoginSourceUseCase,
) : ScreenModel {

    private val holder = UserStateHolder(
        dependencies = UserDependencies(
            getAvailableSources = getAvailableSourcesUseCase,
            accounts = accountRepository,
            login = loginSourceUseCase,
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<UserUiState> = holder.state

    val effect: Flow<UserContract.Effect> = holder.effects.map { it.toContractEffect() }

    fun onEvent(event: Event) = holder.onEvent(event)
}
