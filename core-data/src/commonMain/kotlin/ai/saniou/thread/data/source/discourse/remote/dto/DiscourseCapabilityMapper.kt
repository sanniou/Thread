package ai.saniou.thread.data.source.discourse.remote.dto

import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.RemoteDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.model.forum.TopicVoting
import ai.saniou.thread.domain.model.forum.TopicAssignment
import ai.saniou.thread.domain.model.forum.TopicWindow
import ai.saniou.thread.domain.model.forum.UploadAsset
import ai.saniou.thread.domain.model.inbox.NotificationItem
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

internal fun DiscourseTopic.toDomainTopic(
    usersMap: Map<Long, DiscourseUser>,
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
    categoryNames: Map<String, String> = emptyMap(),
): Topic {
    // Discourse marks the topic author with "Original Poster" in the poster list.
    val originalPosterId =
        posters.firstOrNull { it.description.contains("Original Poster") }?.userId
            ?: posters.firstOrNull()?.userId
    val user = originalPosterId?.let { usersMap[it] }

    return Topic(
        id = id.toString(),
        channelId = categoryId.toString(),
        commentCount = replyCount.toLong(),
        images = imageUrl?.resolveDiscourseUrl(sourceBaseUrl)?.let {
            listOf(Image(originalUrl = it, thumbnailUrl = it))
        } ?: emptyList(),
        title = title,
        content = excerpt.orEmpty(),
        createdAt = createdAt.parseInstant(),
        sourceName = sourceName,
        sourceId = sourceId,
        sourceUrl = "$sourceBaseUrl/t/$slug/$id",
        author = Author(
            id = user?.username ?: "Unknown",
            name = user?.name ?: user?.username ?: "Anonymous",
            avatar = user?.avatarTemplate?.replace("{size}", "80")
                ?.resolveDiscourseUrl(sourceBaseUrl),
            sourceName = sourceName,
        ),
        channelName = categoryNames[categoryId.toString()] ?: sourceName,
        isLocal = false,
        lastViewedCommentId = "",
        comments = emptyList(),
        summary = excerpt,
        tags = tags.orEmpty().map { tag -> discourseTag(sourceId, sourceBaseUrl, tag) },
        lastReplyAt = lastPostedAt.parseInstant().toEpochMilliseconds(),
    )
}

/** Maps a full topic response into the topic header plus its first read window. */
/**
 * `discourse-assign` state, or `null` when the payload carried no assignment information.
 *
 * `can_assign` present means the plugin is installed *and* a current user exists; the value is
 * the server's own permission answer for this reader.
 */
private fun DiscourseTopicDetailResponse.assignmentOrNull(): TopicAssignment? {
    if (canAssign == null && assignedToUser == null && assignedToGroup == null &&
        assignmentNote == null && assignmentStatus == null
    ) {
        return null
    }
    return TopicAssignment(
        canAssign = canAssign == true,
        assignedToUser = assignedToUser?.username?.takeIf { it.isNotBlank() },
        assignedToGroup = assignedToGroup?.name?.takeIf { it.isNotBlank() },
        note = assignmentNote?.takeIf { it.isNotBlank() },
        status = assignmentStatus?.takeIf { it.isNotBlank() },
    )
}

internal fun DiscourseTopicDetailResponse.toDomainWindow(
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
    categoryNames: Map<String, String> = emptyMap(),
): TopicWindow {
    val postIdsByNumber = postStream.posts.associate { it.postNumber to it.id.toString() }
    // `is_post_voting` is serialized only for a real Q&A topic, so `null` means "not Q&A here".
    // This payload carries every gate `can_vote_on_post?` checks, so the per-post vote
    // affordance is derived here and nowhere else.
    val votingContext = PostVotingContext(
        isQa = isPostVoting,
        // Two of the three gates `can_vote_on_post?` checks; without them the post keeps its
        // count but advertises no vote affordance.
        topicOpenForVoting = !closed && !archived,
        // `Guardian#can_vote_on_post?` refuses an anonymous reader, and the plugin serializes no
        // login flag: `details.can_create_post` is the payload's own proof that this reader is
        // signed in (`Guardian#can_create?` is false unless authenticated).
        readerSignedIn = details?.canCreatePost == true,
    )
    val comments = postStream.posts.map { post ->
        post.toDomainComment(
            sourceId = sourceId,
            sourceName = sourceName,
            threadId = id.toString(),
            sourceBaseUrl = sourceBaseUrl,
            replyTargetId = post.replyToPostNumber?.let(postIdsByNumber::get),
            voting = votingContext,
        )
    }
    val firstPost = postStream.posts.firstOrNull()
    val topic = Topic(
        id = id.toString(),
        channelId = categoryId.toString(),
        commentCount = replyCount.toLong(),
        images = firstPost?.cooked.orEmpty().extractDiscourseImages(sourceBaseUrl),
        createdAt = (createdAt ?: firstPost?.createdAt).parseInstant(),
        title = title,
        content = firstPost?.cooked ?: "",
        sourceName = sourceName,
        sourceId = sourceId,
        sourceUrl = "$sourceBaseUrl/t/$slug/$id",
        author = Author(
            id = firstPost?.username ?: "",
            name = firstPost?.name ?: firstPost?.username ?: "Anonymous",
            avatar = firstPost?.avatarTemplate?.replace("{size}", "120")
                ?.resolveDiscourseUrl(sourceBaseUrl),
            sourceName = sourceName,
        ),
        channelName = categoryNames[categoryId.toString()] ?: sourceName,
        isLocal = false,
        lastViewedCommentId = "",
        comments = comments.drop(1),
        summary = null,
        tags = tags.map { tag -> discourseTag(sourceId, sourceBaseUrl, tag) },
        lastReplyAt = lastPostedAt.parseInstant().toEpochMilliseconds(),
        voting = TopicVoting(
            isQa = isPostVoting == true,
            voteCount = voteCount,
            canVote = canVote == true,
            userVoted = userVoted == true,
        ).takeIf {
            // The two plugins are independent: a Q&A topic is a real payload even when
            // topic-voting is absent, and a topic-voting payload is real even when the
            // topic is not Q&A. Nothing is published when neither plugin reported a field.
            isPostVoting == true || voteCount != null || canVote != null || userVoted != null
        },
    )
    return TopicWindow(
        topic = topic,
        posts = comments,
        stream = postStream.stream.orEmpty().map(Long::toString),
        postPositions = postStream.posts.associate { it.id.toString() to it.postNumber },
        highestPostNumber = highestPostNumber,
        notificationLevel = TopicNotificationLevel.fromApiValue(
            notificationLevel ?: details?.notificationLevel,
        ),
        bookmarked = bookmarked,
        validReactions = validReactions,
        suggestedTopics = suggestedTopics.map {
            it.toDomainTopic(emptyMap(), sourceId, sourceName, sourceBaseUrl, categoryNames)
        },
        // `null` everywhere means the plugin is not installed (or the reader may not assign):
        // either way the reader gets no control, which is the honest answer.
        assignment = assignmentOrNull(),
    )
}

/** Maps a posts-only window (`/t/{id}/posts.json`). */
internal fun DiscourseTopicPostsResponse.toDomainWindow(
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
): TopicWindow {
    val postIdsByNumber = postStream.posts.associate { it.postNumber to it.id.toString() }
    val comments = postStream.posts.map { post ->
        post.toDomainComment(
            sourceId = sourceId,
            sourceName = sourceName,
            threadId = (id ?: post.topicId ?: 0).toString(),
            sourceBaseUrl = sourceBaseUrl,
            replyTargetId = post.replyToPostNumber?.let(postIdsByNumber::get),
            // `/t/{id}/posts.json` carries neither `is_post_voting` nor the topic gates: the
            // post's own count is the only Q&A proof, and no affordance is claimed from it.
            voting = PostVotingContext(),
        )
    }
    return TopicWindow(
        posts = comments,
        stream = postStream.stream.orEmpty().map(Long::toString),
        postPositions = postStream.posts.associate { it.id.toString() to it.postNumber },
        highestPostNumber = highestPostNumber ?: comments.maxOfOrNull { it.floor.toInt() } ?: 0,
        suggestedTopics = suggestedTopics.map {
            it.toDomainTopic(emptyMap(), sourceId, sourceName, sourceBaseUrl)
        },
    )
}

internal fun DiscourseNotification.toDomain(sourceBaseUrl: String): NotificationItem {
    val dataObject = data.opaqueObject()
    val actor = dataObject["display_username"]
        ?: dataObject["username"]
        ?: dataObject["original_username"]
    val avatarTemplate = actingUserAvatarTemplate ?: dataObject["avatar_template"]
    return NotificationItem(
        id = id.toString(),
        typeId = notificationType,
        read = read,
        highPriority = highPriority,
        createdAt = createdAt.parseInstant(),
        topicId = topicId?.toString(),
        postNumber = postNumber,
        slug = slug,
        title = fancyTitle ?: dataObject["topic_title"],
        actorUsername = actor,
        actorAvatar = avatarTemplate?.avatarUrl()?.resolveDiscourseUrl(sourceBaseUrl),
        chatChannelId = dataObject["chat_channel_id"]?.takeIf(String::isNotBlank),
        chatMessageId = dataObject["chat_message_id"]?.takeIf(String::isNotBlank),
        chatThreadId = dataObject["chat_thread_id"]?.takeIf(String::isNotBlank),
        canonicalUrl = topicId?.let { id ->
            buildString {
                append(sourceBaseUrl.trimEnd('/'))
                append("/t/")
                slug?.takeIf { it.isNotBlank() }?.let { append(it).append('/') }
                append(id)
                postNumber?.takeIf { it > 0 }?.let { append('/').append(it) }
            }
        },
        data = dataObject.filterValues { it.length < MAX_NOTIFICATION_DATA_VALUE },
    )
}

internal fun DiscourseBookmark.toDomain(): BookmarkEntry {
    val type = BookmarkableType.entries.firstOrNull { it.wireName == bookmarkableType }
        ?: BookmarkableType.TOPIC
    val resolvedTopicId = topicId ?: topic?.id
    return BookmarkEntry(
        id = id.toString(),
        type = type,
        bookmarkableId = bookmarkableId.toString(),
        name = name,
        createdAt = createdAt.parseInstant().takeIf { createdAt != null },
        updatedAt = updatedAt.parseInstant().takeIf { updatedAt != null },
        reminderAt = reminderAt.parseInstant().takeIf { reminderAt != null },
        autoDeletePreference = autoDeletePreference,
        topicId = resolvedTopicId?.toString(),
        postNumber = postNumber,
        title = title ?: topic?.title,
        slug = slug ?: topic?.slug,
        excerpt = excerpt,
    )
}

internal fun DiscourseUserProfile.toDomain(sourceBaseUrl: String): UserProfile = UserProfile(
    id = id.toString(),
    username = username,
    name = name,
    avatar = avatarTemplate?.replace("{size}", "120")?.resolveDiscourseUrl(sourceBaseUrl),
    title = title,
    bio = bioCooked ?: bioRaw,
    bioExcerpt = bioExcerpt,
    trustLevel = trustLevel,
    admin = admin,
    moderator = moderator,
    createdAt = createdAt.parseInstant().takeIf { createdAt != null },
    lastSeenAt = lastSeenAt.parseInstant().takeIf { lastSeenAt != null },
    lastPostedAt = lastPostedAt.parseInstant().takeIf { lastPostedAt != null },
    topicCount = topicCount,
    postCount = postCount,
    likesGiven = likesGiven,
    likesReceived = likesReceived,
    website = website,
    location = location,
    cardBackgroundUrl = cardBackgroundUploadUrl?.resolveDiscourseUrl(sourceBaseUrl),
    isFollowed = isFollowed,
    canFollow = canFollow,
    followerCount = totalFollowers,
    followingCount = totalFollowing,
    topicPostCounts = topicPostCount.orEmpty().mapKeys { it.key.toString() },
    availableProfileFlagIds = availableProfileFlagIds,
    pendingProfileFlagId = pendingProfileFlagId,
)

internal fun DiscourseUserSummaryResponse.toDomain(
    username: String,
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
): UserSummary = UserSummary(
    daysVisited = userSummary.daysVisited,
    postsReadCount = userSummary.postsReadCount,
    topicsEntered = userSummary.topicsEntered,
    likesGiven = userSummary.likesGiven,
    likesReceived = userSummary.likesReceived,
    topicCount = userSummary.topicCount,
    postCount = userSummary.postCount,
    timeReadSeconds = userSummary.timeRead,
    bookmarkCount = userSummary.bookmarkCount,
    topTopics = topics.map { it.toDomainTopic(emptyMap(), sourceId, sourceName, sourceBaseUrl) },
    topReplies = userSummary.replies.map { reply ->
        Comment(
            id = (reply.postId ?: "${reply.topicId}-${reply.postNumber}").toString(),
            topicId = reply.topicId.toString(),
            author = Author(
                id = username,
                name = username,
                sourceName = sourceName,
            ),
            createdAt = reply.createdAt.parseInstant(),
            title = reply.title,
            content = reply.excerpt,
            images = reply.excerpt.extractDiscourseImages(sourceBaseUrl),
            isAdmin = false,
            floor = reply.postNumber.toLong(),
            sourceId = sourceId,
            isPo = false,
        )
    },
)

internal fun DiscourseUserAction.toDomainItem(sourceBaseUrl: String): UserActionItem = UserActionItem(
    kind = (postId ?: topicId).toString(),
    topicId = topicId.toString(),
    postNumber = postNumber,
    postId = postId?.toString(),
    title = title,
    excerpt = excerpt,
    username = username,
    name = name,
    avatar = avatarTemplate.avatarUrl()?.resolveDiscourseUrl(sourceBaseUrl),
    slug = slug,
    createdAt = createdAt.parseInstant(),
    url = "$sourceBaseUrl/t/$slug/$topicId/$postNumber",
)

internal fun DiscourseDraft.toDomain(): RemoteDraft = RemoteDraft(
    key = draftKey,
    data = data.toComposerPayload(),
    sequence = draftSequence,
    title = title,
    excerpt = excerpt,
    updatedAtEpochMillis = updatedAt.parseInstant().takeIf { updatedAt != null }
        ?.toEpochMilliseconds(),
    username = username,
    avatar = avatarTemplate,
    topicId = topicId?.toString(),
    archetype = archetype,
)

internal fun DiscoursePostActionType.toDomain(): PostFlagReason = PostFlagReason(
    id = id,
    name = name,
    description = description,
    isFlag = isFlag,
    longForm = longForm,
    requireMessage = requireMessage,
    nameKey = nameKey,
    enabled = enabled,
)

internal fun DiscourseUploadResponse.toDomain(): UploadAsset = UploadAsset(
    id = id.toString(),
    url = url,
    shortUrl = shortUrl,
    originalFilename = originalFilename,
    filesize = filesize,
    width = width,
    height = height,
)

internal fun DiscourseUploadLookup.toDomain(): UploadAsset = UploadAsset(
    id = id?.toString(),
    url = url,
    shortUrl = shortUrl,
    originalFilename = originalFilename,
    filesize = filesize,
    width = width,
    height = height,
)

internal fun String?.parseInstant(): Instant = this?.let { value ->
    runCatching { Instant.parse(value) }.getOrNull()
} ?: Instant.fromEpochMilliseconds(0)

internal fun discourseTag(
    sourceId: String,
    baseUrl: String,
    name: String,
): ai.saniou.thread.domain.model.Tag = ai.saniou.thread.domain.model.Tag(
    id = "$sourceId:$name",
    name = name,
    url = "$baseUrl/tag/$name",
)

private fun String.avatarUrl(): String? = takeIf { it.isNotBlank() }?.replace("{size}", "80")

private fun JsonElement?.opaqueObject(): Map<String, String> = when (this) {
    is JsonObject -> mapNotNull { (key, value) ->
        (value as? JsonPrimitive)?.content?.let { key to it }
    }.toMap()
    is JsonPrimitive -> content?.let { raw ->
        runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(raw).opaqueObject()
        }.getOrElse { emptyMap() }
    } ?: emptyMap()
    else -> emptyMap()
}

private fun JsonElement?.toComposerPayload(): String = when (this) {
    null -> ""
    is JsonPrimitive -> content
    else -> toString()
}

private const val MAX_NOTIFICATION_DATA_VALUE = 512
