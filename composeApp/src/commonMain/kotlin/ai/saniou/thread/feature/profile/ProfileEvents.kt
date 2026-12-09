package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [ProfileReducer]. */
sealed interface ProfileEvent {
    data object Load : ProfileEvent

    data class ProfileLoaded(val profile: Profile) : ProfileEvent

    data class ProfileLoadFailed(val message: String) : ProfileEvent

    data object ProfileUnsupported : ProfileEvent

    data object Refresh : ProfileEvent

    data class SelectTab(val tab: ProfileTab) : ProfileEvent

    /** Switches the activity stream to another real connector filter, reloading at offset 0. */
    data class SelectActivityFilter(val filter: ProfileActivityFilter) : ProfileEvent

    data object ToggleFollow : ProfileEvent

    data class FollowSucceeded(val message: String?) : ProfileEvent

    data class FollowFailed(val message: String) : ProfileEvent

    data object BlockClicked : ProfileEvent

    data object BlockSucceeded : ProfileEvent

    data class BlockFailed(val message: String) : ProfileEvent

    data object CopyId : ProfileEvent

    data object ReportUser : ProfileEvent

    data object ReportSucceeded : ProfileEvent

    data class ReportFailed(val message: String) : ProfileEvent

    data class SummaryLoaded(val summary: ProfileSummary) : ProfileEvent

    data class SummaryFailed(val message: String) : ProfileEvent

    data class TopicsLoaded(
        val append: Boolean,
        val data: ProfileTopicPage,
    ) : ProfileEvent

    data class TopicsFailed(
        val append: Boolean,
        val message: String,
        /** The connector rejected the anchor as stale; the section restarts once. */
        val staleToken: Boolean = false,
    ) : ProfileEvent

    data class ActionsLoaded(
        val tab: ProfileTab,
        val append: Boolean,
        val filter: String?,
        val data: ProfileActionPage,
        /** Plugin slice these rows came from; `null` for a `user_actions` read. */
        val slice: UserHistorySlice? = null,
    ) : ProfileEvent

    data class ActionsFailed(
        val tab: ProfileTab,
        val append: Boolean,
        val filter: String?,
        val message: String,
        val staleToken: Boolean = false,
        val slice: UserHistorySlice? = null,
    ) : ProfileEvent

    // ---- Owner moderation queue ---------------------------------------------

    /** Asks for the owner's queue; the reducer guards on the profile's own flag. */
    data object OpenPendingPosts : ProfileEvent

    data class PendingPostsLoaded(val posts: List<PendingPostV2>) : ProfileEvent

    data class PendingPostsFailed(val message: String) : ProfileEvent

    /** Asks to withdraw one queued post; the row shows a spinner until the server answers. */
    data class WithdrawPendingPost(val reviewableId: String) : ProfileEvent

    data class PendingPostWithdrawn(val reviewableId: String) : ProfileEvent

    data class PendingPostWithdrawFailed(
        val reviewableId: String,
        val message: String,
    ) : ProfileEvent

    // ---- Local stat-chip preference -----------------------------------------

    /** Reads the stored preference; sent by the store on start, never by the UI. */
    data object LoadStatsPrefs : ProfileEvent

    data class StatsPrefsLoaded(val prefs: ProfileStatsPrefs) : ProfileEvent

    data object OpenStatsEditor : ProfileEvent

    data object CloseStatsEditor : ProfileEvent

    data class ToggleStat(val key: ProfileStatKey) : ProfileEvent

    data object ResetStats : ProfileEvent

    data object SaveStats : ProfileEvent

    data class StatsSaved(val prefs: ProfileStatsPrefs) : ProfileEvent

    data class StatsSaveFailed(val message: String) : ProfileEvent

    // ---- Badges and follower/following lists --------------------------------

    data class BadgesLoaded(val badges: List<ProfileBadge>) : ProfileEvent

    data class BadgesFailed(val message: String) : ProfileEvent

    data object RetryBadges : ProfileEvent

    data class OpenBadge(val badge: ProfileBadge) : ProfileEvent

    data object CloseBadge : ProfileEvent

    data object OpenBadgeCatalog : ProfileEvent

    data object CloseBadgeCatalog : ProfileEvent

    data class BadgeCatalogLoaded(
        val badges: List<ProfileBadge>,
        val total: Int? = null,
    ) : ProfileEvent

    data class BadgeCatalogFailed(val message: String) : ProfileEvent

    data object RetryBadgeCatalog : ProfileEvent

    data class OpenFollowList(val kind: ProfileFollowKind) : ProfileEvent

    data object CloseFollowList : ProfileEvent

    data class FollowListLoaded(
        val kind: ProfileFollowKind,
        val append: Boolean,
        val data: ProfileFollowPage,
    ) : ProfileEvent

    data class FollowListFailed(
        val kind: ProfileFollowKind,
        val append: Boolean,
        val message: String,
        val staleToken: Boolean = false,
    ) : ProfileEvent

    data object LoadMoreFollowList : ProfileEvent

    /** Closes the follow sheet and opens that user's profile route. */
    data class OpenFollowUser(val userId: String) : ProfileEvent

    data object LoadMore : ProfileEvent

    data object Retry : ProfileEvent

    data object DismissBanner : ProfileEvent

    data class OpenTopic(val topicId: String) : ProfileEvent

    // ---- Self-profile editing -------------------------------------------------

    data object OpenEditProfile : ProfileEvent

    data object CloseEditProfile : ProfileEvent

    data class EditNicknameChanged(val value: String) : ProfileEvent

    data class EditIntroChanged(val value: String) : ProfileEvent

    data class EditSexChanged(val sex: Int) : ProfileEvent

    data class EditBirthdayChanged(val value: String) : ProfileEvent

    data object SubmitProfileEdit : ProfileEvent

    data class ProfileEditSucceeded(val message: String?) : ProfileEvent

    data class ProfileEditFailed(val message: String) : ProfileEvent

    data object UploadAvatar : ProfileEvent

    /** `url == null` means the picker was cancelled (or no URL came back): silent. */
    data class AvatarUploadSucceeded(val url: String?) : ProfileEvent

    data class AvatarUploadFailed(val message: String) : ProfileEvent
}

/** One-shot side effects executed by [ProfileStore]; the reducer stays pure. */
sealed interface ProfileEffect {
    data class LoadProfile(val sourceId: String, val userId: String) : ProfileEffect

    data class LoadSummary(val sourceId: String, val userId: String) : ProfileEffect

    data class LoadTopics(
        val sourceId: String,
        val userId: String,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ProfileEffect

    data class LoadActions(
        val sourceId: String,
        val userId: String,
        val tab: ProfileTab,
        val filter: String?,
        val anchor: PageAnchor,
        val append: Boolean,
        /** Plugin slice to read instead of `user_actions`; `null` keeps the action stream. */
        val slice: UserHistorySlice? = null,
    ) : ProfileEffect

    data class LoadPendingPosts(val sourceId: String, val userId: String) : ProfileEffect

    data class WithdrawPendingPost(
        val sourceId: String,
        val userId: String,
        val reviewableId: String,
    ) : ProfileEffect

    /** Reads the stored local stat preference; no server call exists for it. */
    data object LoadStatsPrefs : ProfileEffect

    data class SaveStatsPrefs(val prefs: ProfileStatsPrefs) : ProfileEffect

    data class LoadBadges(val sourceId: String, val userId: String) : ProfileEffect

    data class LoadBadgeCatalog(val sourceId: String) : ProfileEffect

    data class LoadFollowList(
        val sourceId: String,
        val userId: String,
        val kind: ProfileFollowKind,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ProfileEffect

    data class OpenUser(val sourceId: String, val userId: String) : ProfileEffect

    data class Follow(val sourceId: String, val userId: String) : ProfileEffect

    data class Unfollow(val sourceId: String, val userId: String) : ProfileEffect

    data class Block(val sourceId: String, val userId: String) : ProfileEffect

    data class Report(val sourceId: String, val userId: String) : ProfileEffect

    data class CopyId(val text: String) : ProfileEffect

    data class OpenThread(val sourceId: String, val topicId: String) : ProfileEffect

    data class SaveProfile(
        val sourceId: String,
        val userId: String,
        val nickname: String,
        val intro: String,
        val sex: Int,
        val birthdayTimeSec: Long?,
    ) : ProfileEffect

    data class UploadAvatar(val sourceId: String, val userId: String) : ProfileEffect
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ProfileReduction(
    val state: ProfileState,
    val effects: List<ProfileEffect> = emptyList(),
)
