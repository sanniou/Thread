package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.FollowUser
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserBadge
import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.v2.article.ArticleHtmlParserV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.profile.ProfileActionV2
import ai.saniou.thread.v2.profile.ProfileBadgeV2
import ai.saniou.thread.v2.profile.ProfileFollowUserV2
import ai.saniou.thread.v2.profile.ProfileOriginV2
import ai.saniou.thread.v2.profile.ProfileSummaryV2
import ai.saniou.thread.v2.profile.ProfileTopicV2
import ai.saniou.thread.v2.profile.ProfileV2
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
internal fun UserProfile.toProfileV2(
    routeUserId: String,
    sourceId: String,
    sourceName: String,
    accent: ai.saniou.coreui.v2.theme.ThreadSourceV2,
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
): ProfileV2 {
    val username = username.ifBlank { routeUserId }
    return ProfileV2(
        sourceId = sourceId,
        sourceName = sourceName,
        userId = routeUserId,
        username = username,
        displayName = name?.takeIf { it.isNotBlank() } ?: username,
        avatarUrl = avatar?.takeIf { it.isNotBlank() },
        bio = bioExcerpt?.takeIf { it.isNotBlank() }
            ?: bio?.plainBioV2(),
        title = title?.takeIf { it.isNotBlank() },
        trustLevel = trustLevel,
        isAdmin = admin,
        isModerator = moderator,
        joinedLabel = createdAt?.toEpochMilliseconds()?.let { relativeTimeLabelV2(nowMs, it) },
        lastSeenLabel = lastSeenAt?.toEpochMilliseconds()?.let { relativeTimeLabelV2(nowMs, it) },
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
        origin = ProfileOriginV2.Full,
        accent = accent,
    )
}

/**
 * Relation-only mapping. It reads exactly the relation connector's fields; trust,
 * admin, post counts and join dates stay absent instead of being defaulted.
 */
internal fun UserRelationProfile.toProfileV2(
    routeUserId: String,
    sourceId: String,
    sourceName: String,
    accent: ai.saniou.coreui.v2.theme.ThreadSourceV2,
    currentUser: Boolean,
    canEditProfile: Boolean,
): ProfileV2 = ProfileV2(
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
    origin = ProfileOriginV2.RelationOnly,
    accent = accent,
)

internal fun UserSummary.toProfileSummaryV2(): ProfileSummaryV2 = ProfileSummaryV2(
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
internal fun UserBadge.toProfileBadgeV2(nowMs: Long): ProfileBadgeV2 = ProfileBadgeV2(
    id = id,
    name = name,
    description = description,
    longDescription = longDescription,
    iconUrl = iconUrl,
    imageUrl = imageUrl,
    grantedLabel = grantedAt
        ?.toEpochMilliseconds()
        ?.let { relativeTimeLabelV2(nowMs, it) }
        ?.let { "获得于 $it" },
    count = count,
    badgeTypeId = badgeTypeId,
)

internal fun FollowUser.toProfileFollowUserV2(): ProfileFollowUserV2 = ProfileFollowUserV2(
    id = id,
    username = username,
    name = name,
    avatarUrl = avatar?.takeIf { it.isNotBlank() },
    title = title?.takeIf { it.isNotBlank() },
)

@OptIn(ExperimentalTime::class)
internal fun Topic.toProfileTopicV2(nowMs: Long): ProfileTopicV2 = ProfileTopicV2(
    topicId = id,
    feed = toFeedItem(nowMs),
)

@OptIn(ExperimentalTime::class)
internal fun UserActionItem.toProfileActionV2(
    nowMs: Long,
    index: Int,
): ProfileActionV2 = ProfileActionV2(
    id = listOf(topicId, postNumber.toString(), postId ?: index.toString()).joinToString(":"),
    topicId = topicId,
    postNumber = postNumber,
    title = title,
    excerpt = excerpt,
    timeLabel = relativeTimeLabelV2(nowMs, createdAt.toEpochMilliseconds()),
    link = url.orEmpty(),
    actionLabel = actionLabel?.takeIf { it.isNotBlank() },
)

/** Discourse bios can be cooked HTML; the profile renders plain readable text. */
internal fun String.plainBioV2(): String? =
    ArticleHtmlParserV2.toPlainText(this)
        .replace("\r", "")
        .replace(Regex("\\n{2,}"), "\n")
        .trim()
        .takeIf { it.isNotBlank() }

