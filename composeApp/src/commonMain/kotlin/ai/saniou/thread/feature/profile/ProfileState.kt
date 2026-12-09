package ai.saniou.thread.feature.profile

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.feed.FeedItem
import androidx.compose.runtime.Immutable

/** The four profile tabs. Content availability is decided by [Profile.origin]. */
enum class ProfileTab(val label: String) {
    Summary("摘要"),
    Topics("主题"),
    Replies("回复"),
    Activity("动态"),
}

/**
 * Whole-page phase.
 *
 * [Ready] and [Refreshing] keep the loaded profile on screen; [Empty] is a real
 * connector answer with no identity fields, and [Unsupported] means the source
 * exposes neither a profile nor a relation connector.
 */
enum class ProfilePhase { Loading, Refreshing, Ready, Empty, Error, Unsupported }

/** Which connector actually produced the profile. */
enum class ProfileOrigin {
    /** `UserProfileConnector`: profile, summary, topics and actions exist. */
    Full,

    /** `UserRelationConnector` only: the page renders exactly the fields it returns. */
    RelationOnly,
}

/** One bounded section read. */
enum class ProfileSectionPhase { Idle, Loading, LoadingMore, Ready, Error }

/**
 * The presentation profile. Every nullable field is nullable because the source
 * did not return it; the page never substitutes a zero or a fake label.
 */
@Immutable
data class Profile(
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

    /**
     * Plugin activity slices this source can really page, in chip order.
     *
     * Each entry is backed by a real endpoint the connector answered for: reactions
     * (`discourse-reactions`), boosts (`discourse-boosts`), votes (`discourse-topic-voting`) and
     * solved (`discourse-solved`). An empty list means the activity tab keeps the single
     * unfiltered stream — the page never renders a chip that would only ever show an error.
     */
    val activitySlices: List<UserHistorySlice> = emptyList(),

    /**
     * True only for the signed-in user on a source that can list the moderation queue. The
     * server refuses another user's queue, so this is never true for a third-party profile.
     */
    val canViewPendingPosts: Boolean = false,
    val origin: ProfileOrigin = ProfileOrigin.Full,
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
data class ProfileTopic(
    val topicId: String,
    val feed: FeedItem,
    val pinned: Boolean = false,
) {
    val id: String get() = feed.id
}

/**
 * One page of authored topics. [nextToken] is the opaque connector token for the next
 * read, or `null` when the connector declared no further page. A full page alone never
 * produces a token, so [hasMore] cannot disagree with the token.
 */
@Immutable
data class ProfileTopicPage(
    val items: List<ProfileTopic>,
    val nextToken: PageToken? = null,
) {
    val hasMore: Boolean get() = nextToken != null
}

/**
 * One badge returned by the profile connector.
 *
 * [iconUrl] may hold a real image URL or, for sources whose badges use a font
 * icon (Discourse), the icon name. [iconName] and [imageUrl] separate the two so
 * the page never renders an icon name as a broken `<img>`.
 */
@Immutable
data class ProfileBadge(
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
        get() = iconUrl?.takeIf { it.isNotBlank() && !it.isHttpUrl() }

    val iconImageUrl: String?
        get() = imageUrl?.takeIf { it.isNotBlank() }
            ?: iconUrl?.takeIf { it.isNotBlank() && it.isHttpUrl() }

}

private fun String.isHttpUrl(): Boolean =
    startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

/** Earned-badges section. */
@Immutable
data class ProfileBadgeList(
    val items: List<ProfileBadge> = emptyList(),
    val phase: ProfileSectionPhase = ProfileSectionPhase.Idle,
    val error: String? = null,
)

/**
 * Site-wide badge catalog (`GET /badges.json`). Its presence is exactly "the
 * catalog sheet is open"; [total] is the source-reported entry count when known.
 */
@Immutable
data class ProfileBadgeCatalog(
    val items: List<ProfileBadge> = emptyList(),
    val phase: ProfileSectionPhase = ProfileSectionPhase.Loading,
    val error: String? = null,
    val total: Int? = null,
)

/** Follower vs following list. */
enum class ProfileFollowKind(val label: String) {
    Followers("关注者"),
    Following("关注"),
}

/** One row of a follower/following list, already display-ready. */
@Immutable
data class ProfileFollowUser(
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

/** One page of a follower/following list plus the connector's next token. */
@Immutable
data class ProfileFollowPage(
    val users: List<ProfileFollowUser> = emptyList(),
    val nextToken: PageToken? = null,
) {
    val hasMore: Boolean get() = nextToken != null
}

/** The open follower/following sheet; its presence *is* the open flag. */
@Immutable
data class ProfileFollowList(
    val kind: ProfileFollowKind,
    val users: List<ProfileFollowUser> = emptyList(),
    val phase: ProfileSectionPhase = ProfileSectionPhase.Loading,
    val error: String? = null,
    val nextToken: PageToken? = null,
) {
    val hasMore: Boolean
        get() = nextToken != null && phase != ProfileSectionPhase.LoadingMore
}

/**
 * Aggregate summary (`/u/{username}/summary.json`). Fields are non-null because
 * this model is only built after a successful connector read.
 */
@Immutable
data class ProfileSummary(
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
data class ProfileTopicList(
    val items: List<ProfileTopic> = emptyList(),
    val phase: ProfileSectionPhase = ProfileSectionPhase.Idle,
    val error: String? = null,
    val nextToken: PageToken? = null,
) {
    val hasMore: Boolean get() = nextToken != null
}

/** Replies / activity section. */
@Immutable
data class ProfileActionList(
    val items: List<ProfileAction> = emptyList(),
    val phase: ProfileSectionPhase = ProfileSectionPhase.Idle,
    val error: String? = null,
    val nextToken: PageToken? = null,
    /**
     * The connector filter these rows were requested with. A late response for a
     * previous filter is recognised by this value and dropped, so switching a chip can
     * never mix two streams. `null` is the connector's default (unfiltered) read.
     */
    val filter: String? = null,
    /**
     * The plugin slice these rows came from, or `null` for a `user_actions` read.
     *
     * It is part of the identity of the loaded page: a reactions page and a solved page can both
     * have `filter == null`, so [filter] alone cannot tell a late response which chip it belongs
     * to. Both fields are compared before rows are accepted.
     */
    val slice: UserHistorySlice? = null,
) {
    val hasMore: Boolean get() = nextToken != null
}

/** Follow rollback pair captured before the optimistic toggle. */
@Immutable
data class ProfileFollowRollback(
    val isFollowing: Boolean,
    val followerCount: Int?,
)

/**
 * Open self-profile edit draft. The presence of this object is exactly the
 * "sheet is open" flag, so a dismissed sheet can never be re-rendered by a
 * stale boolean.
 */
@Immutable
data class ProfileEditDraft(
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
 * The single immutable state of the profile page.
 *
 * Loading is explicit per section so one failed tab never blanks the header or
 * another tab's already loaded rows.
 */
@Immutable
data class ProfileState(
    val sourceId: String,
    val userId: String,
    val phase: ProfilePhase = ProfilePhase.Loading,
    val profile: Profile? = null,
    val isFollowing: Boolean = false,
    val followPending: Boolean = false,
    val followRollback: ProfileFollowRollback? = null,
    val canFollow: Boolean = false,
    val isCurrentUser: Boolean = false,
    val isBlocked: Boolean = false,
    val blockPending: Boolean = false,
    val activeTab: ProfileTab = ProfileTab.Summary,
    val summary: ProfileSummary? = null,
    val summaryPhase: ProfileSectionPhase = ProfileSectionPhase.Idle,
    val summaryError: String? = null,
    val topics: ProfileTopicList = ProfileTopicList(),
    val replies: ProfileActionList = ProfileActionList(),
    val activity: ProfileActionList = ProfileActionList(),
    val badges: ProfileBadgeList = ProfileBadgeList(),
    val badgeDetail: ProfileBadge? = null,
    val badgeCatalog: ProfileBadgeCatalog? = null,
    val followList: ProfileFollowList? = null,
    /** Owner-only moderation queue; only read when [Profile.canViewPendingPosts]. */
    val pending: ProfilePendingList = ProfilePendingList(),
    /** Local stat-chip preference; [ProfileStatsPrefs.Default] until the stored value loads. */
    val statsPrefs: ProfileStatsPrefs = ProfileStatsPrefs.Default,
    val statsEditor: ProfileStatsEditor? = null,
    val edit: ProfileEditDraft? = null,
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
        get() = profile?.origin == ProfileOrigin.Full &&
            (phase == ProfilePhase.Ready || phase == ProfilePhase.Refreshing)

    val isRelationOnly: Boolean
        get() = profile?.origin == ProfileOrigin.RelationOnly

    /** Badge section is offered only for sources that declared the capability. */
    val showsBadges: Boolean
        get() = (phase == ProfilePhase.Ready || phase == ProfilePhase.Refreshing) &&
            profile?.supportsBadges == true

    /** Badge catalog is a separate read and appears only when the source advertises it. */
    val showsBadgeCatalog: Boolean
        get() = (phase == ProfilePhase.Ready || phase == ProfilePhase.Refreshing) &&
            profile?.supportsBadgeCatalog == true

    /** Ids of badges this profile user actually earned; used to label catalog rows. */
    val earnedBadgeIds: Set<String>
        get() = badges.items.mapTo(HashSet()) { it.id }

    fun ownsBadge(badgeId: String): Boolean = badgeId in earnedBadgeIds

    /** Follower/following rows exist only when the connector can list them. */
    val showsFollowLists: Boolean
        get() = (phase == ProfilePhase.Ready || phase == ProfilePhase.Refreshing) &&
            profile?.supportsFollowLists == true

    /**
     * Secondary activity chips are offered only when the source declares real named
     * filters. The header and the other tabs do not depend on this flag.
     */
    val showsActivityFilters: Boolean
        get() = showsTabs && profile?.supportsActionFilters == true

    /** The chip matching the rows currently loaded (or being loaded) in the activity tab. */
    val activityFilter: ProfileActivityFilter
        get() = ProfileActivityFilter.entries.firstOrNull { it.matches(activity) }
            ?: ProfileActivityFilter.All

    /**
     * The chips this page may render: the plain stream plus one chip per slice the source can
     * really page. A slice absent from [Profile.activitySlices] never becomes a chip, so the
     * row cannot offer a filter whose endpoint the site does not have.
     */
    val activityFilters: List<ProfileActivityFilter>
        get() {
            val slices = profile?.activitySlices.orEmpty()
            return ProfileActivityFilter.entries.filter { filter ->
                filter.slice == null || filter.slice in slices
            }
        }

    /** The queue section exists only for the owner on a source that lists it. */
    val showsPendingPosts: Boolean
        get() = showsTabs && isCurrentUser && profile?.canViewPendingPosts == true

    /** The stat editor is a local preference, so it is offered on every full profile. */
    val showsStatsEditor: Boolean
        get() = (phase == ProfilePhase.Ready || phase == ProfilePhase.Refreshing) &&
            profile != null

    fun actionList(tab: ProfileTab): ProfileActionList? = when (tab) {
        ProfileTab.Replies -> replies
        ProfileTab.Activity -> activity
        else -> null
    }
}
