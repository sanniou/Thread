package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.FollowUser
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.feature.article.ArticleHtmlParser
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.profile.ProfileAction
import ai.saniou.thread.feature.profile.ProfileBadge
import ai.saniou.thread.feature.profile.ProfileFollowUser
import ai.saniou.thread.feature.profile.ProfileOrigin
import ai.saniou.thread.feature.profile.ProfileSummary
import ai.saniou.thread.feature.profile.ProfileTopic
import ai.saniou.thread.feature.profile.Profile
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
internal fun UserProfile.toProfile(
    routeUserId: String,
    sourceId: String,
    sourceName: String,
    accent: ai.saniou.coreui.components.theme.ThreadSource,
    nowMs: Long,
    relationAvailable: Boolean,
    currentUser: Boolean,
    canEditProfile: Boolean,
    supportsBadges: Boolean,
    supportsBadgeCatalog: Boolean,
    supportsFollowLists: Boolean,
    supportsActionFilters: Boolean,
    activitySlices: List<UserHistorySlice> = emptyList(),
    canViewPendingPosts: Boolean = false,
): Profile {
    val username = username.ifBlank { routeUserId }
    return Profile(
        sourceId = sourceId,
        sourceName = sourceName,
        userId = routeUserId,
        username = username,
        displayName = name?.takeIf { it.isNotBlank() } ?: username,
        avatarUrl = avatar?.takeIf { it.isNotBlank() },
        bio = bioExcerpt?.takeIf { it.isNotBlank() }
            ?: bio?.plainBio(),
        title = title?.takeIf { it.isNotBlank() },
        trustLevel = trustLevel,
        isAdmin = admin,
        isModerator = moderator,
        joinedLabel = createdAt?.toEpochMilliseconds()?.let { relativeTimeLabel(nowMs, it) },
        lastSeenLabel = lastSeenAt?.toEpochMilliseconds()?.let { relativeTimeLabel(nowMs, it) },
        topicCount = topicCount,
        postCount = postCount,
        likesGiven = likesGiven,
        likesReceived = likesReceived,
        followerCount = followerCount,
        followingCount = followingCount,
        isFollowing = isFollowed == true,
        canFollow = relationAvailable && canFollow != false && !currentUser,
        isCurrentUser = currentUser,
        canEditProfile = canEditProfile,
        // The server's own answer: `available_profile_flag_ids` is empty unless this reader may
        // flag this profile right now (signed in, flaggable-profiles enabled, target not staff,
        // no pending flag of theirs). Nothing here guesses from settings it cannot read.
        canReport = availableProfileFlagIds.isNotEmpty(),
        supportsBadges = supportsBadges,
        supportsBadgeCatalog = supportsBadgeCatalog,
        supportsFollowLists = supportsFollowLists,
        supportsActionFilters = supportsActionFilters,
        activitySlices = activitySlices,
        canViewPendingPosts = canViewPendingPosts,
        origin = ProfileOrigin.Full,
        accent = accent,
    )
}

/**
 * Relation-only mapping. It reads exactly the relation connector's fields; trust,
 * admin, post counts and join dates stay absent instead of being defaulted.
 */
internal fun UserRelationProfile.toProfile(
    routeUserId: String,
    sourceId: String,
    sourceName: String,
    accent: ai.saniou.coreui.components.theme.ThreadSource,
    currentUser: Boolean,
    canEditProfile: Boolean,
): Profile = Profile(
    sourceId = sourceId,
    sourceName = sourceName,
    userId = routeUserId,
    username = "",
    displayName = name.takeIf { it.isNotBlank() } ?: routeUserId,
    avatarUrl = avatar?.takeIf { it.isNotBlank() },
    bio = intro?.takeIf { it.isNotBlank() },
    trustLevel = null,
    isAdmin = false,
    isModerator = false,
    joinedLabel = null,
    lastSeenLabel = null,
    topicCount = null,
    postCount = null,
    likesGiven = null,
    likesReceived = null,
    followerCount = fansCount?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt(),
    followingCount = followCount?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt(),
    isFollowing = isFollowing,
    canFollow = !currentUser,
    isCurrentUser = currentUser,
    canEditProfile = canEditProfile,
    canReport = false,
    origin = ProfileOrigin.RelationOnly,
    accent = accent,
)

internal fun UserSummary.toProfileSummary(): ProfileSummary = ProfileSummary(
    daysVisited = daysVisited,
    postsReadCount = postsReadCount,
    topicsEntered = topicsEntered,
    likesGiven = likesGiven,
    likesReceived = likesReceived,
    topicCount = topicCount,
    postCount = postCount,
    timeReadSeconds = timeReadSeconds,
    bookmarkCount = bookmarkCount,
)

@OptIn(ExperimentalTime::class)
internal fun UserBadge.toProfileBadge(nowMs: Long): ProfileBadge = ProfileBadge(
    id = id,
    name = name,
    description = description,
    longDescription = longDescription,
    iconUrl = iconUrl,
    imageUrl = imageUrl,
    grantedLabel = grantedAt
        ?.toEpochMilliseconds()
        ?.let { relativeTimeLabel(nowMs, it) }
        ?.let { "获得于 $it" },
    count = count,
    badgeTypeId = badgeTypeId,
)

internal fun FollowUser.toProfileFollowUser(): ProfileFollowUser = ProfileFollowUser(
    id = id,
    username = username,
    name = name,
    avatarUrl = avatar?.takeIf { it.isNotBlank() },
    title = title?.takeIf { it.isNotBlank() },
)

@OptIn(ExperimentalTime::class)
internal fun Topic.toProfileTopic(
    nowMs: Long,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): ProfileTopic = ProfileTopic(
    topicId = id,
    feed = toFeedItem(nowMs, capabilities),
)

@OptIn(ExperimentalTime::class)
internal fun UserActionItem.toProfileAction(
    nowMs: Long,
    index: Int,
): ProfileAction = ProfileAction(
    id = listOf(topicId, postNumber.toString(), postId ?: index.toString()).joinToString(":"),
    topicId = topicId,
    postNumber = postNumber,
    title = title,
    excerpt = excerpt,
    timeLabel = relativeTimeLabel(nowMs, createdAt.toEpochMilliseconds()),
    link = url.orEmpty(),
    actionLabel = actionLabel?.takeIf { it.isNotBlank() },
)

/** Discourse bios can be cooked HTML; the profile renders plain readable text. */
internal fun String.plainBio(): String? =
    ArticleHtmlParser.toPlainText(this)
        .replace("\r", "")
        .replace(Regex("\\n{2,}"), "\n")
        .trim()
        .takeIf { it.isNotBlank() }

