package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.UserContentRepository
import ai.saniou.thread.domain.usecase.user.FollowUserUseCase
import ai.saniou.thread.domain.usecase.user.GetUserRelationProfileUseCase
import ai.saniou.thread.domain.usecase.user.UnfollowUserUseCase
import ai.saniou.thread.domain.usecase.user.UpdateUserProfileUseCase
import ai.saniou.thread.domain.usecase.user.UploadUserPortraitUseCase
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Thin Voyager lifecycle/scope adapter. Behavior lives in the three concern holders:
 * [UserDetailContentStateHolder] (pagers/tab), [UserDetailRelationStateHolder]
 * (capabilities/profile/follow) and [UserDetailProfileStateHolder] (edit dialog/portrait),
 * all sharing [UserDetailStore]. Navigation effects are delegated here.
 */
class UserDetailViewModel(
    private val sourceId: String,
    private val userHash: String,
    userContentRepository: UserContentRepository,
    getUserRelationProfileUseCase: GetUserRelationProfileUseCase,
    followUserUseCase: FollowUserUseCase,
    unfollowUserUseCase: UnfollowUserUseCase,
    updateUserProfileUseCase: UpdateUserProfileUseCase,
    uploadUserPortraitUseCase: UploadUserPortraitUseCase,
    sourceRepository: SourceRepository,
    accountRepository: AccountRepository,
) : ScreenModel {

    private val store = UserDetailStore(UserDetailUiState(userHash = userHash))

    private val relationHolder = UserDetailRelationStateHolder(
        dependencies = UserDetailRelationDependencies(
            sourceId = sourceId,
            userHash = userHash,
            sourceRepository = sourceRepository,
            accountRepository = accountRepository,
            getProfile = getUserRelationProfileUseCase,
            follow = followUserUseCase,
            unfollow = unfollowUserUseCase,
        ),
        store = store,
        scope = screenModelScope,
    )

    private val contentHolder = UserDetailContentStateHolder(
        dependencies = UserDetailContentDependencies(
            sourceId = sourceId,
            userHash = userHash,
            userContentRepository = userContentRepository,
        ),
        store = store,
    )

    private val profileHolder = UserDetailProfileStateHolder(
        dependencies = UserDetailProfileDependencies(
            sourceId = sourceId,
            updateProfile = updateUserProfileUseCase,
            uploadPortrait = uploadUserPortraitUseCase,
        ),
        store = store,
        scope = screenModelScope,
        onProfileChanged = relationHolder::refreshProfile,
    )

    val state: StateFlow<UserDetailUiState> = store.state

    val effect: Flow<UserDetailContract.Effect> = store.effects

    fun onEvent(event: Event) {
        when (event) {
            // Pure navigation delegation; the screen owns the back stack.
            Event.Back -> screenModelScope.launch {
                store.emit(UserDetailContract.Effect.NavigateBack)
            }

            Event.ToggleFollow -> relationHolder.onEvent(event)
            is Event.SwitchTab -> contentHolder.onEvent(event)

            Event.OpenEditProfile,
            Event.DismissEditProfile,
            is Event.EditNickNameChanged,
            is Event.EditIntroChanged,
            is Event.EditSexChanged,
            Event.SubmitEditProfile,
            Event.PickPortrait,
            is Event.PortraitPicked,
            Event.UploadPortrait,
            Event.ClearPendingPortrait,
            Event.ConsumeActionMessage,
            -> profileHolder.onEvent(event)
        }
    }
}
