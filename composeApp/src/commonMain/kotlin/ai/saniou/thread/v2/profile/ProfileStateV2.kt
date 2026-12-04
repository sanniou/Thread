package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.v2.feed.FeedItemV2
import androidx.compose.runtime.Immutable

/** The four profile tabs. Content availability is decided by [ProfileV2.origin]. */
enum class ProfileTabV2(val label: String) {
    Summary("摘要"),
    Topics("主题"),
    Replies("回复"),
    Activity("动态"),
}

/**
 * Secondary slices of the user-actions stream (`GET /user_actions.json`).
 *
 * [filter] is the connector's opaque filter string and is sent verbatim. The ids are
 * Discourse `UserAction` action types, so only types the public endpoint actually
 * answers for another user are offered here:
 * - `1` like (likes given) and `15` solved are public action types;
 * - `2`, `6`, `7`, `9`, `11` are `UserAction.private_types` — the server answers 404 to
 *   another user's stream, so they are never offered as chips;
 * - `3` (bookmark) has no rows any more: Discourse removed that action type when
 *   bookmarks moved to their own model, so a 书签 chip would always be empty.
 *
 * Badges are not an action type at all; they stay the separate earned-badge section fed
 * by `/user-badges/{username}.json`. A source that does not declare
 * [ProfileV2.supportsActionFilters] shows one unfiltered list and no chips.
 */
enum class ProfileActivityFilterV2(val label: String, val filter: String?) {
    /** Blank filter: the server answers every public action type it can show. */
    All("全部", null),
    Likes("点赞", "1"),
    Solved("已解决", "15"),
}

/**
 * Whole-page phase.
 *
 * [Ready] and [Refreshing] keep the loaded profile on screen; [Empty] is a real
 * connector answer with no identity fields, and [Unsupported] means the source
 * exposes neither a profile nor a relation connector.
 */
enum class ProfilePhaseV2 { Loading, Refreshing, Ready, Empty, Error, Unsupported }

/** Which connector actually produced the profile. */
enum class ProfileOriginV2 {
    /** `UserProfileConnector`: profile, summary, topics and actions exist. */
    Full,

    /** `UserRelationConnector` only: the page renders exactly the fields it returns. */
    RelationOnly,
}

/** One bounded section read. */
enum class ProfileSectionPhaseV2 { Idle, Loading, LoadingMore, Ready, Error }

/**
 * The presentation profile. Every nullable field is nullable because the source
 * did not return it; the page never substitutes a zero or a fake label.
 */
@Immutable
data class ProfileV2(
    val sourceId: String,
    val sourceName: String,
    val userId: String,
    val username: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val bio: String? = null,
    val title: String? = null,
    val trustLevel: Int? = null,
    val isAdmin: Boolean = false,
    val isModerator: Boolean = false,
    val joinedLabel: String? = null,
    val lastSeenLabel: String? = null,
    val topicCount: Int? = null,
    val postCount: Int? = null,
    val likesGiven: Int? = null,
    val likesReceived: Int? = null,
    val followerCount: Int? = null,
    val followingCount: Int? = null,
    val isFollowing: Boolean = false,
    val canFollow: Boolean = false,
    val isCurrentUser: Boolean = false,

    /**
     * True only when this is the signed-in user *and* the source exposes a
     * relation connector that accepts profile writes. Other users never see an
     * edit affordance, and a source without a writer never shows a disabled
     * button that pretends to work.
     */
    val canEditProfile: Boolean = false,
    val canReport: Boolean = false,

    /**
     * True only when the source advertises the capability *and* registers the
     * profile connector that can serve it. Both flags drive real sections; a
     * false flag hides the section instead of showing an empty placeholder.
     */
    val supportsBadges: Boolean = false,
    val supportsBadgeCatalog: Boolean = false,
    val supportsFollowLists: Boolean = false,

    /**
     * True only when the source declares that its activity stream accepts named
     * filter slices *and* registers the profile connector that serves it. It gates the
     * secondary activity chips; a source without it keeps a single unfiltered list.
     */
    val supportsActionFilters: Boolean = false,
    val origin: ProfileOriginV2 = ProfileOriginV2.Full,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    /** A blank profile is an honest empty state, not a header full of placeholders. */
    val hasIdentity: Boolean
        get() = displayName.isNotBlank() ||
            username.isNotBlank() ||
            !avatarUrl.isNullOrBlank() ||
            !bio.isNullOrBlank()
}

/** One topic authored by the profile user. Reuses the feed row mapping. */
@Immutable
data class ProfileTopicV2(
    val topicId: String,
    val feed: FeedItemV2,
    val pinned: Boolean = false,
) {
    val id: String get() = feed.id
}

/** One page of authored topics plus the connector page number for the next read. */
@Immutable
data class ProfileTopicPageV2(
    val items: List<ProfileTopicV2>,
    val nextPage: Int? = null,
)

/** One user-actions row (`/user_actions.json`). */
@Immutable
data class ProfileActionV2(
    val id: String,
    val topicId: String,
    val postNumber: Int,
    val title: String,
    val excerpt: String,
    val timeLabel: String,
    val link: String = "",
) {
    /** Derived from the real post number only; the connector's `kind` is an opaque id. */
    val label: String get() = if (postNumber <= 1) "主题" else "回复 #$postNumber"
}

/** One bounded actions page plus the offset for the next read. */
@Immutable
data class ProfileActionPageV2(
    val items: List<ProfileActionV2>,
    val nextOffset: Int? = null,
)

/**
 * One badge returned by the profile connector.
 *
 * [iconUrl] may hold a real image URL or, for sources whose badges use a font
 * icon (Discourse), the icon name. [iconName] and [imageUrl] separate the two so
 * the page never renders an icon name as a broken `<img>`.
 */
@Immutable
data class ProfileBadgeV2(
    val id: String,
    val name: String,
    val description: String = "",
    val longDescription: String? = null,
    val iconUrl: String? = null,
    val imageUrl: String? = null,
    val grantedLabel: String? = null,
    val count: Int? = null,
    val badgeTypeId: Int = 0,
) {
    val iconName: String?
        get() = iconUrl?.takeIf { it.isNotBlank() && !it.isHttpUrlV2() }

    val iconImageUrl: String?
        get() = imageUrl?.takeIf { it.isNotBlank() }
            ?: iconUrl?.takeIf { it.isNotBlank() && it.isHttpUrlV2() }

}

private fun String.isHttpUrlV2(): Boolean =
    startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

/** Earned-badges section. */
@Immutable
data class ProfileBadgeListV2(
    val items: List<ProfileBadgeV2> = emptyList(),
    val phase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Idle,
    val error: String? = null,
)

/**
 * Site-wide badge catalog (`GET /badges.json`). Its presence is exactly "the
 * catalog sheet is open"; [total] is the source-reported entry count when known.
 */
@Immutable
data class ProfileBadgeCatalogV2(
    val items: List<ProfileBadgeV2> = emptyList(),
    val phase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Loading,
    val error: String? = null,
    val total: Int? = null,
)

/** Follower vs following list. */
enum class ProfileFollowKindV2(val label: String) {
    Followers("关注者"),
    Following("关注"),
}

/** One row of a follower/following list, already display-ready. */
@Immutable
data class ProfileFollowUserV2(
    val id: String,
    val username: String = "",
    val name: String? = null,
    val avatarUrl: String? = null,
    val title: String? = null,
) {
    val displayName: String
        get() = name?.takeIf { it.isNotBlank() }
            ?: username.takeIf { it.isNotBlank() }
            ?: "用户"

    /** Route key: Discourse profiles resolve by username, not numeric id. */
    val routeId: String
        get() = username.takeIf { it.isNotBlank() } ?: id
}

/** One page of a follower/following list plus the connector's `more` flag. */
@Immutable
data class ProfileFollowPageV2(
    val users: List<ProfileFollowUserV2> = emptyList(),
    val page: Int = 0,
    val more: Boolean = false,
)

/** The open follower/following sheet; its presence *is* the open flag. */
@Immutable
data class ProfileFollowListV2(
    val kind: ProfileFollowKindV2,
    val users: List<ProfileFollowUserV2> = emptyList(),
    val phase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Loading,
    val error: String? = null,
    val page: Int = 0,
    val more: Boolean = false,
) {
    val hasMore: Boolean
        get() = more && phase != ProfileSectionPhaseV2.LoadingMore
}

/**
 * Aggregate summary (`/u/{username}/summary.json`). Fields are non-null because
 * this model is only built after a successful connector read.
 */
@Immutable
data class ProfileSummaryV2(
    val daysVisited: Int = 0,
    val postsReadCount: Int = 0,
    val topicsEntered: Int = 0,
    val likesGiven: Int = 0,
    val likesReceived: Int = 0,
    val topicCount: Int = 0,
    val postCount: Int = 0,
    val timeReadSeconds: Long = 0,
    val bookmarkCount: Int = 0,
)

/** Authored topics section. */
@Immutable
data class ProfileTopicListV2(
    val items: List<ProfileTopicV2> = emptyList(),
    val phase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Idle,
    val error: String? = null,
    val nextPage: Int? = null,
) {
    val hasMore: Boolean get() = nextPage != null
}

/** Replies / activity section. */
@Immutable
data class ProfileActionListV2(
    val items: List<ProfileActionV2> = emptyList(),
    val phase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Idle,
    val error: String? = null,
    val nextOffset: Int? = null,
    /**
     * The connector filter these rows were requested with. A late response for a
     * previous filter is recognised by this value and dropped, so switching a chip can
     * never mix two streams. `null` is the connector's default (unfiltered) read.
     */
    val filter: String? = null,
) {
    val hasMore: Boolean get() = nextOffset != null
}

/** Follow rollback pair captured before the optimistic toggle. */
@Immutable
data class ProfileFollowRollbackV2(
    val isFollowing: Boolean,
    val followerCount: Int?,
)

/**
 * Open self-profile edit draft. The presence of this object is exactly the
 * "sheet is open" flag, so a dismissed sheet can never be re-rendered by a
 * stale boolean.
 */
@Immutable
data class ProfileEditDraftV2(
    val nickname: String = "",
    val intro: String = "",
    /** Tieba convention: 0 unknown / 1 male / 2 female. */
    val sex: Int = 0,
    /** Free text `YYYY-MM-DD`; blank means "leave unset". */
    val birthdayLabel: String = "",
    val saving: Boolean = false,
    val error: String? = null,
    /** Validation messages stay hidden until the first submit attempt. */
    val showValidation: Boolean = false,
)

/**
 * The single immutable state of the v2 profile page.
 *
 * Loading is explicit per section so one failed tab never blanks the header or
 * another tab's already loaded rows.
 */
@Immutable
data class ProfileStateV2(
    val sourceId: String,
    val userId: String,
    val phase: ProfilePhaseV2 = ProfilePhaseV2.Loading,
    val profile: ProfileV2? = null,
    val isFollowing: Boolean = false,
    val followPending: Boolean = false,
    val followRollback: ProfileFollowRollbackV2? = null,
    val canFollow: Boolean = false,
    val isCurrentUser: Boolean = false,
    val isBlocked: Boolean = false,
    val blockPending: Boolean = false,
    val activeTab: ProfileTabV2 = ProfileTabV2.Summary,
    val summary: ProfileSummaryV2? = null,
    val summaryPhase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Idle,
    val summaryError: String? = null,
    val topics: ProfileTopicListV2 = ProfileTopicListV2(),
    val replies: ProfileActionListV2 = ProfileActionListV2(),
    val activity: ProfileActionListV2 = ProfileActionListV2(),
    val badges: ProfileBadgeListV2 = ProfileBadgeListV2(),
    val badgeDetail: ProfileBadgeV2? = null,
    val badgeCatalog: ProfileBadgeCatalogV2? = null,
    val followList: ProfileFollowListV2? = null,
    val edit: ProfileEditDraftV2? = null,
    val avatarUploading: Boolean = false,
    val avatarError: String? = null,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
) {
    val displayName: String get() = profile?.displayName.orEmpty()

    /** Self-profile writes need both identity and a source writer. */
    val canEditProfile: Boolean get() = profile?.canEditProfile == true

    val isEditingProfile: Boolean get() = edit != null

    val sourceName: String
        get() = profile?.sourceName ?: sourceId

    val accent: ThreadSourceV2
        get() = profile?.accent ?: ThreadSourceV2.Feed

    val showsTabs: Boolean
        get() = profile?.origin == ProfileOriginV2.Full &&
            (phase == ProfilePhaseV2.Ready || phase == ProfilePhaseV2.Refreshing)

    val isRelationOnly: Boolean
        get() = profile?.origin == ProfileOriginV2.RelationOnly

    /** Badge section is offered only for sources that declared the capability. */
    val showsBadges: Boolean
        get() = (phase == ProfilePhaseV2.Ready || phase == ProfilePhaseV2.Refreshing) &&
            profile?.supportsBadges == true

    /** Badge catalog is a separate read and appears only when the source advertises it. */
    val showsBadgeCatalog: Boolean
        get() = (phase == ProfilePhaseV2.Ready || phase == ProfilePhaseV2.Refreshing) &&
            profile?.supportsBadgeCatalog == true

    /** Ids of badges this profile user actually earned; used to label catalog rows. */
    val earnedBadgeIds: Set<String>
        get() = badges.items.mapTo(HashSet()) { it.id }

    fun ownsBadge(badgeId: String): Boolean = badgeId in earnedBadgeIds

    /** Follower/following rows exist only when the connector can list them. */
    val showsFollowLists: Boolean
        get() = (phase == ProfilePhaseV2.Ready || phase == ProfilePhaseV2.Refreshing) &&
            profile?.supportsFollowLists == true

    /**
     * Secondary activity chips are offered only when the source declares real named
     * filters. The header and the other tabs do not depend on this flag.
     */
    val showsActivityFilters: Boolean
        get() = showsTabs && profile?.supportsActionFilters == true

    /** The chip matching the rows currently loaded (or being loaded) in the activity tab. */
    val activityFilter: ProfileActivityFilterV2
        get() = ProfileActivityFilterV2.entries.firstOrNull { it.filter == activity.filter }
            ?: ProfileActivityFilterV2.All

    fun actionList(tab: ProfileTabV2): ProfileActionListV2? = when (tab) {
        ProfileTabV2.Replies -> replies
        ProfileTabV2.Activity -> activity
        else -> null
    }
}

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
        val page: Int,
        val append: Boolean,
        val data: ProfileTopicPageV2,
    ) : ProfileEventV2

    data class TopicsFailed(
        val page: Int,
        val append: Boolean,
        val message: String,
    ) : ProfileEventV2

    data class ActionsLoaded(
        val tab: ProfileTabV2,
        val offset: Int,
        val append: Boolean,
        val filter: String?,
        val data: ProfileActionPageV2,
    ) : ProfileEventV2

    data class ActionsFailed(
        val tab: ProfileTabV2,
        val offset: Int,
        val append: Boolean,
        val filter: String?,
        val message: String,
    ) : ProfileEventV2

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
        val page: Int,
        val append: Boolean,
        val data: ProfileFollowPageV2,
    ) : ProfileEventV2

    data class FollowListFailed(
        val kind: ProfileFollowKindV2,
        val page: Int,
        val append: Boolean,
        val message: String,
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
        val page: Int,
        val append: Boolean,
    ) : ProfileEffectV2

    data class LoadActions(
        val sourceId: String,
        val userId: String,
        val tab: ProfileTabV2,
        val filter: String?,
        val offset: Int,
        val append: Boolean,
    ) : ProfileEffectV2

    data class LoadBadges(val sourceId: String, val userId: String) : ProfileEffectV2

    data class LoadBadgeCatalog(val sourceId: String) : ProfileEffectV2

    data class LoadFollowList(
        val sourceId: String,
        val userId: String,
        val kind: ProfileFollowKindV2,
        val page: Int,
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
