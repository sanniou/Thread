package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [ProfileReducerV2]. */
sealed interface ProfileEventV2 {
    data object Load : ProfileEventV2

    data class ProfileLoaded(val profile: ProfileV2) : ProfileEventV2

    data class ProfileLoadFailed(val message: String) : ProfileEventV2

    data object ProfileUnsupported : ProfileEventV2

    data object Refresh : ProfileEventV2

    data class SelectTab(val tab: ProfileTabV2) : ProfileEventV2

    /** Switches the activity stream to another real connector filter, reloading at offset 0. */
    data class SelectActivityFilter(val filter: ProfileActivityFilterV2) : ProfileEventV2

    data object ToggleFollow : ProfileEventV2

    data class FollowSucceeded(val message: String?) : ProfileEventV2

    data class FollowFailed(val message: String) : ProfileEventV2

    data object BlockClicked : ProfileEventV2

    data object BlockSucceeded : ProfileEventV2

    data class BlockFailed(val message: String) : ProfileEventV2

    data object CopyId : ProfileEventV2

    data object ReportUser : ProfileEventV2

    data object ReportSucceeded : ProfileEventV2

    data class ReportFailed(val message: String) : ProfileEventV2

    data class SummaryLoaded(val summary: ProfileSummaryV2) : ProfileEventV2

    data class SummaryFailed(val message: String) : ProfileEventV2

    data class TopicsLoaded(
        val append: Boolean,
        val data: ProfileTopicPageV2,
    ) : ProfileEventV2

    data class TopicsFailed(
        val append: Boolean,
        val message: String,
        /** The connector rejected the anchor as stale; the section restarts once. */
        val staleToken: Boolean = false,
    ) : ProfileEventV2

    data class ActionsLoaded(
        val tab: ProfileTabV2,
        val append: Boolean,
        val filter: String?,
        val data: ProfileActionPageV2,
        /** Plugin slice these rows came from; `null` for a `user_actions` read. */
        val slice: UserHistorySlice? = null,
    ) : ProfileEventV2

    data class ActionsFailed(
        val tab: ProfileTabV2,
        val append: Boolean,
        val filter: String?,
        val message: String,
        val staleToken: Boolean = false,
        val slice: UserHistorySlice? = null,
    ) : ProfileEventV2

    // ---- Owner moderation queue ---------------------------------------------

    /** Asks for the owner's queue; the reducer guards on the profile's own flag. */
    data object OpenPendingPosts : ProfileEventV2

    data class PendingPostsLoaded(val posts: List<PendingPostV2>) : ProfileEventV2

    data class PendingPostsFailed(val message: String) : ProfileEventV2

    /** Asks to withdraw one queued post; the row shows a spinner until the server answers. */
    data class WithdrawPendingPost(val reviewableId: String) : ProfileEventV2

    data class PendingPostWithdrawn(val reviewableId: String) : ProfileEventV2

    data class PendingPostWithdrawFailed(
        val reviewableId: String,
        val message: String,
    ) : ProfileEventV2

    // ---- Local stat-chip preference -----------------------------------------

    /** Reads the stored preference; sent by the store on start, never by the UI. */
    data object LoadStatsPrefs : ProfileEventV2

    data class StatsPrefsLoaded(val prefs: ProfileStatsPrefsV2) : ProfileEventV2

    data object OpenStatsEditor : ProfileEventV2

    data object CloseStatsEditor : ProfileEventV2

    data class ToggleStat(val key: ProfileStatKeyV2) : ProfileEventV2

    data object ResetStats : ProfileEventV2

    data object SaveStats : ProfileEventV2

    data class StatsSaved(val prefs: ProfileStatsPrefsV2) : ProfileEventV2

    data class StatsSaveFailed(val message: String) : ProfileEventV2

    // ---- Badges and follower/following lists --------------------------------

    data class BadgesLoaded(val badges: List<ProfileBadgeV2>) : ProfileEventV2

    data class BadgesFailed(val message: String) : ProfileEventV2

    data object RetryBadges : ProfileEventV2

    data class OpenBadge(val badge: ProfileBadgeV2) : ProfileEventV2

    data object CloseBadge : ProfileEventV2

    data object OpenBadgeCatalog : ProfileEventV2

    data object CloseBadgeCatalog : ProfileEventV2

    data class BadgeCatalogLoaded(
        val badges: List<ProfileBadgeV2>,
        val total: Int? = null,
    ) : ProfileEventV2

    data class BadgeCatalogFailed(val message: String) : ProfileEventV2

    data object RetryBadgeCatalog : ProfileEventV2

    data class OpenFollowList(val kind: ProfileFollowKindV2) : ProfileEventV2

    data object CloseFollowList : ProfileEventV2

    data class FollowListLoaded(
        val kind: ProfileFollowKindV2,
        val append: Boolean,
        val data: ProfileFollowPageV2,
    ) : ProfileEventV2

    data class FollowListFailed(
        val kind: ProfileFollowKindV2,
        val append: Boolean,
        val message: String,
        val staleToken: Boolean = false,
    ) : ProfileEventV2

    data object LoadMoreFollowList : ProfileEventV2

    /** Closes the follow sheet and opens that user's profile route. */
    data class OpenFollowUser(val userId: String) : ProfileEventV2

    data object LoadMore : ProfileEventV2

    data object Retry : ProfileEventV2

    data object DismissBanner : ProfileEventV2

    data class OpenTopic(val topicId: String) : ProfileEventV2

    // ---- Self-profile editing -------------------------------------------------

    data object OpenEditProfile : ProfileEventV2

    data object CloseEditProfile : ProfileEventV2

    data class EditNicknameChanged(val value: String) : ProfileEventV2

    data class EditIntroChanged(val value: String) : ProfileEventV2

    data class EditSexChanged(val sex: Int) : ProfileEventV2

    data class EditBirthdayChanged(val value: String) : ProfileEventV2

    data object SubmitProfileEdit : ProfileEventV2

    data class ProfileEditSucceeded(val message: String?) : ProfileEventV2

    data class ProfileEditFailed(val message: String) : ProfileEventV2

    data object UploadAvatar : ProfileEventV2

    /** `url == null` means the picker was cancelled (or no URL came back): silent. */
    data class AvatarUploadSucceeded(val url: String?) : ProfileEventV2

    data class AvatarUploadFailed(val message: String) : ProfileEventV2
}

/** One-shot side effects executed by [ProfileStoreV2]; the reducer stays pure. */
sealed interface ProfileEffectV2 {
    data class LoadProfile(val sourceId: String, val userId: String) : ProfileEffectV2

    data class LoadSummary(val sourceId: String, val userId: String) : ProfileEffectV2

    data class LoadTopics(
        val sourceId: String,
        val userId: String,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ProfileEffectV2

    data class LoadActions(
        val sourceId: String,
        val userId: String,
        val tab: ProfileTabV2,
        val filter: String?,
        val anchor: PageAnchor,
        val append: Boolean,
        /** Plugin slice to read instead of `user_actions`; `null` keeps the action stream. */
        val slice: UserHistorySlice? = null,
    ) : ProfileEffectV2

    data class LoadPendingPosts(val sourceId: String, val userId: String) : ProfileEffectV2

    data class WithdrawPendingPost(
        val sourceId: String,
        val userId: String,
        val reviewableId: String,
    ) : ProfileEffectV2

    /** Reads the stored local stat preference; no server call exists for it. */
    data object LoadStatsPrefs : ProfileEffectV2

    data class SaveStatsPrefs(val prefs: ProfileStatsPrefsV2) : ProfileEffectV2

    data class LoadBadges(val sourceId: String, val userId: String) : ProfileEffectV2

    data class LoadBadgeCatalog(val sourceId: String) : ProfileEffectV2

    data class LoadFollowList(
        val sourceId: String,
        val userId: String,
        val kind: ProfileFollowKindV2,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ProfileEffectV2

    data class OpenUser(val sourceId: String, val userId: String) : ProfileEffectV2

    data class Follow(val sourceId: String, val userId: String) : ProfileEffectV2

    data class Unfollow(val sourceId: String, val userId: String) : ProfileEffectV2

    data class Block(val sourceId: String, val userId: String) : ProfileEffectV2

    data class Report(val sourceId: String, val userId: String) : ProfileEffectV2

    data class CopyId(val text: String) : ProfileEffectV2

    data class OpenThread(val sourceId: String, val topicId: String) : ProfileEffectV2

    data class SaveProfile(
        val sourceId: String,
        val userId: String,
        val nickname: String,
        val intro: String,
        val sex: Int,
        val birthdayTimeSec: Long?,
    ) : ProfileEffectV2

    data class UploadAvatar(val sourceId: String, val userId: String) : ProfileEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ProfileReductionV2(
    val state: ProfileStateV2,
    val effects: List<ProfileEffectV2> = emptyList(),
)
