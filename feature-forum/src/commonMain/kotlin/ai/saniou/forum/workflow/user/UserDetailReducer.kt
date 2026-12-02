package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Tab
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.UserRelationProfile
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/** Everything that can happen to the member detail screen, including async completions. */
sealed interface UserDetailAction {
    // Content tabs
    data class ContentLoaded(
        val topics: Flow<PagingData<Topic>>,
        val comments: Flow<PagingData<Comment>>,
    ) : UserDetailAction

    data class TabChanged(val tab: Tab) : UserDetailAction

    // Relation: capabilities, profile, follow
    data class CapabilitiesLoaded(
        val supportsUserFollow: Boolean,
        val supportsProfileEdit: Boolean,
        val isSelf: Boolean,
    ) : UserDetailAction

    data object ProfileLoading : UserDetailAction
    data class ProfileLoaded(
        val profile: UserRelationProfile,
        val isSelfByProfile: Boolean,
    ) : UserDetailAction

    /** Quiet refresh after a mutation: only the profile payload is replaced. */
    data class ProfileRefreshed(val profile: UserRelationProfile) : UserDetailAction
    data class ProfileLoadFailed(val message: UserDetailMessage?) : UserDetailAction

    data class FollowBusy(val busy: Boolean) : UserDetailAction
    data class FollowSucceeded(
        val isFollowing: Boolean,
        val message: UserDetailMessage?,
    ) : UserDetailAction

    data class FollowFailed(val message: UserDetailMessage?) : UserDetailAction

    // Self profile editing / portrait
    data class EditOpened(
        val nickName: String,
        val intro: String,
        val sex: Int,
    ) : UserDetailAction

    data object EditDismissed : UserDetailAction
    data class NickNameChanged(val value: String) : UserDetailAction
    data class IntroChanged(val value: String) : UserDetailAction
    data class SexChanged(val value: Int) : UserDetailAction
    data class SavingProfile(val saving: Boolean) : UserDetailAction

    /** Profile update succeeded: the dialog closes and the local profile is patched optimistically. */
    data class EditSubmitted(
        val message: UserDetailMessage?,
        val nickName: String,
        val intro: String?,
        val sex: Int,
    ) : UserDetailAction

    data class EditSubmitFailed(val message: UserDetailMessage?) : UserDetailAction
    data class UploadingPortrait(val uploading: Boolean) : UserDetailAction
    data class PortraitUploaded(val message: UserDetailMessage?) : UserDetailAction
    data class PortraitUploadFailed(val message: UserDetailMessage?) : UserDetailAction
    data class PortraitSelected(val fileName: String) : UserDetailAction
    data object PendingPortraitCleared : UserDetailAction

    // One-shot message
    data class MessageSet(val message: UserDetailMessage?) : UserDetailAction
    data object MessageConsumed : UserDetailAction
}

/**
 * Pure, synchronous state transitions for the member detail screen.
 *
 * No coroutines, repositories or resources here: given the same state and action the result
 * is always identical.
 */
object UserDetailReducer {
    fun reduce(state: UserDetailUiState, action: UserDetailAction): UserDetailUiState =
        when (action) {
            is UserDetailAction.ContentLoaded -> state.copy(
                topics = action.topics,
                comments = action.comments,
            )

            is UserDetailAction.TabChanged -> state.copy(currentTab = action.tab)

            is UserDetailAction.CapabilitiesLoaded -> state.copy(
                supportsUserFollow = action.supportsUserFollow,
                supportsProfileEdit = action.supportsProfileEdit,
                isSelf = action.isSelf,
            )

            UserDetailAction.ProfileLoading -> state.copy(isProfileLoading = true)

            is UserDetailAction.ProfileLoaded -> state.copy(
                profile = action.profile,
                isProfileLoading = false,
                // Either the account uid matched the route or the profile payload did.
                isSelf = state.isSelf || action.isSelfByProfile,
            )

            is UserDetailAction.ProfileRefreshed -> state.copy(profile = action.profile)

            is UserDetailAction.ProfileLoadFailed -> state.copy(
                isProfileLoading = false,
                actionMessage = action.message,
            )

            is UserDetailAction.FollowBusy -> state.copy(isFollowBusy = action.busy)

            is UserDetailAction.FollowSucceeded -> state.copy(
                profile = state.profile?.copy(isFollowing = action.isFollowing),
                isFollowBusy = false,
                actionMessage = action.message,
            )

            is UserDetailAction.FollowFailed -> state.copy(
                isFollowBusy = false,
                actionMessage = action.message,
            )

            is UserDetailAction.EditOpened -> state.copy(
                isEditDialogOpen = true,
                editNickName = action.nickName,
                editIntro = action.intro,
                editSex = action.sex,
            )

            UserDetailAction.EditDismissed -> state.copy(
                isEditDialogOpen = false,
                isSavingProfile = false,
                isUploadingPortrait = false,
            )

            is UserDetailAction.NickNameChanged -> state.copy(editNickName = action.value)

            is UserDetailAction.IntroChanged -> state.copy(editIntro = action.value)

            is UserDetailAction.SexChanged -> state.copy(editSex = action.value)

            is UserDetailAction.SavingProfile -> state.copy(isSavingProfile = action.saving)

            is UserDetailAction.EditSubmitted -> state.copy(
                isSavingProfile = false,
                isEditDialogOpen = false,
                actionMessage = action.message,
                profile = state.profile?.copy(
                    name = action.nickName,
                    intro = action.intro,
                    sex = action.sex,
                ),
            )

            is UserDetailAction.EditSubmitFailed -> state.copy(
                isSavingProfile = false,
                actionMessage = action.message,
            )

            is UserDetailAction.UploadingPortrait -> state.copy(
                isUploadingPortrait = action.uploading,
            )

            is UserDetailAction.PortraitUploaded -> state.copy(
                isUploadingPortrait = false,
                actionMessage = action.message,
            )

            is UserDetailAction.PortraitUploadFailed -> state.copy(
                isUploadingPortrait = false,
                actionMessage = action.message,
            )

            is UserDetailAction.PortraitSelected -> state.copy(
                pendingPortraitFileName = action.fileName,
            )

            UserDetailAction.PendingPortraitCleared -> state.copy(pendingPortraitFileName = null)

            is UserDetailAction.MessageSet -> state.copy(actionMessage = action.message)

            UserDetailAction.MessageConsumed -> state.copy(actionMessage = null)
        }
}
