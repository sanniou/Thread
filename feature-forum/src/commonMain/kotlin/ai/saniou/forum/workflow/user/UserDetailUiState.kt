package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.UserRelationProfile
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/**
 * The single immutable UI state of the member detail screen.
 *
 * @property actionMessage one-shot message rendered by the screen and then consumed; it is
 * logical (not localized) so the holder/reducer stay resource-free.
 */
data class UserDetailUiState(
    val userHash: String,
    val topics: Flow<PagingData<Topic>>? = null,
    val comments: Flow<PagingData<Comment>>? = null,
    val currentTab: UserDetailContract.Tab = UserDetailContract.Tab.Topics,
    val supportsUserFollow: Boolean = false,
    val supportsProfileEdit: Boolean = false,
    val isSelf: Boolean = false,
    val profile: UserRelationProfile? = null,
    val isProfileLoading: Boolean = false,
    val isFollowBusy: Boolean = false,
    val isEditDialogOpen: Boolean = false,
    val editNickName: String = "",
    val editIntro: String = "",
    val editSex: Int = 0,
    val isSavingProfile: Boolean = false,
    val isUploadingPortrait: Boolean = false,
    val pendingPortraitFileName: String? = null,
    val actionMessage: UserDetailMessage? = null,
) {
    /** Portrait picking is only allowed while editing the own profile and nothing is in flight. */
    val canEditSelf: Boolean get() = supportsProfileEdit && isSelf

    val canPickPortrait: Boolean get() = canEditSelf && !isUploadingPortrait && !isSavingProfile
}

/**
 * Logical message carried by [UserDetailUiState.actionMessage].
 *
 * [Text] is a server/use-case message rendered verbatim; the other cases are the fixed copy
 * the screen used before the refactor.
 */
sealed interface UserDetailMessage {
    data class Text(val text: String) : UserDetailMessage
    data object NickNameRequired : UserDetailMessage
    data object PortraitEmpty : UserDetailMessage
    data object PortraitTooLarge : UserDetailMessage
    data object PortraitNotSelected : UserDetailMessage
}
