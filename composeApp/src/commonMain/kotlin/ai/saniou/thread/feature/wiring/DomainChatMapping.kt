@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.chat.ChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember
import ai.saniou.thread.domain.model.chat.ChatMessage
import ai.saniou.thread.domain.model.chat.ChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatMessagePage
import ai.saniou.thread.domain.model.chat.ChatMessageReaction
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatPin
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.chat.ChatThread
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.chat.ChatChannelHeader
import ai.saniou.thread.feature.chat.ChatChannelV2
import ai.saniou.thread.feature.chat.ChatDraftSnapshot
import ai.saniou.thread.feature.chat.ChatMemberV2
import ai.saniou.thread.feature.chat.ChatMessageDirectionV2
import ai.saniou.thread.feature.chat.ChatMessageV2
import ai.saniou.thread.feature.chat.ChatMessageWindow
import ai.saniou.thread.feature.chat.ChatNotificationLevelV2
import ai.saniou.thread.feature.chat.ChatPinV2
import ai.saniou.thread.feature.chat.ChatPmFolder
import ai.saniou.thread.feature.chat.ChatPrivateMessage
import ai.saniou.thread.feature.chat.ChatReactionActionV2
import ai.saniou.thread.feature.chat.ChatReaction
import ai.saniou.thread.feature.chat.ChatThreadV2
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel

/** Best-effort identity for own-message gating; empty when the source exposes no account. */
internal data class ChatIdentity(
    val usernames: Set<String> = emptySet(),
    val userIds: Set<String> = emptySet(),
)

internal fun Account?.toIdentity(): ChatIdentity {
    if (this == null) return ChatIdentity()
    return ChatIdentity(
        usernames = listOfNotNull(alias, uid).map { it.trim() }.filter { it.isNotBlank() }.toSet(),
        userIds = listOfNotNull(uid, id).map { it.trim() }.filter { it.isNotBlank() }.toSet(),
    )
}

/**
 * Channel header for the conversation pane. Permission flags are copied verbatim, including a
 * `null` `canRemoveMembers` — the member sheet treats "not reported" as "no action", never as
 * permission.
 */
internal fun ChatChannel.toHeader(
    accent: ThreadSourceV2,
    sourceName: String,
): ChatChannelHeader = ChatChannelHeader(
    id = id,
    title = title.ifBlank { slug ?: id },
    description = description.orEmpty().chatPlainExcerpt(160),
    membersCount = membersCount,
    muted = muted,
    direct = isDirect,
    accent = accent,
    sourceName = sourceName,
    canRemoveMembers = canRemoveMembers,
    isGroupDm = isGroupDm,
)

internal fun ChatChannel.toChannel(now: Long): ChatChannelV2 = ChatChannelV2(
    id = id,
    title = title.ifBlank { slug ?: id },
    description = description.orEmpty().chatPlainExcerpt(160),
    unreadCount = unreadCount,
    mentionCount = mentionCount,
    muted = muted,
    starred = starred,
    direct = isDirect,
    membersCount = membersCount,
    lastActivityLabel = lastMessageAt?.let {
        relativeTimeLabel(now, it.toEpochMilliseconds())
    }.orEmpty(),
)

internal fun ChatMessagePage.toWindow(
    channelId: String,
    identity: ChatIdentity,
    now: Long,
): ChatMessageWindow = ChatMessageWindow(
    messages = messages.map { it.toMessage(channelId, identity, now) },
    canLoadPast = canLoadMorePast,
    canLoadFuture = canLoadMoreFuture,
    lastReadMessageId = lastReadMessageId,
)

internal fun ChatMessage.toMessage(
    channelId: String,
    identity: ChatIdentity,
    now: Long,
): ChatMessageV2 {
    val resolvedChannelId = channelId.ifBlank { this.channelId }
    return ChatMessageV2(
        id = id,
        channelId = resolvedChannelId.ifBlank { this.channelId },
        authorId = userId,
        authorName = name?.takeIf { it.isNotBlank() } ?: username.ifBlank { userId },
        body = message,
        timeLabel = relativeTimeLabel(now, createdAt.toEpochMilliseconds()),
        createdAtMs = createdAt.toEpochMilliseconds(),
        own = identity.owns(userId, username),
        edited = edited || editedAt != null,
        deleted = isDeleted,
        reactions = reactions.map { it.to() },
        threadId = threadId,
        replyToId = inReplyToId,
        pinned = pinned,
        uploadIds = uploadIds,
        bookmarked = bookmarked,
        bookmarkId = bookmarkId,
        availableFlagKeys = availableFlagKeys,
    )
}

internal fun ChatMessageReaction.to(): ChatReaction = ChatReaction(
    emoji = emoji,
    count = count,
    reacted = reacted,
)

internal fun ChatThread.toThread(now: Long): ChatThreadV2 = ChatThreadV2(
    id = id,
    channelId = channelId,
    title = title?.takeIf { it.isNotBlank() } ?: "线程 $id",
    replyCount = replyCount,
    lastReplyLabel = lastReplyAt?.let {
        relativeTimeLabel(now, it.toEpochMilliseconds())
    }.orEmpty(),
    originalMessageId = originalMessageId,
    participants = participantUsernames,
)

internal fun ChatPin.toPin(
    channelId: String,
    identity: ChatIdentity,
    now: Long,
): ChatPinV2? {
    val mapped = message.toMessage(channelId, identity, now)
    return ChatPinV2(
        message = mapped.copy(pinned = true),
        pinnedBy = pinnedByUsername,
        pinnedAtLabel = pinnedAt?.let {
            relativeTimeLabel(now, it.toEpochMilliseconds())
        }.orEmpty(),
        excerpt = excerpt?.takeIf { it.isNotBlank() } ?: mapped.excerpt,
    )
}

internal fun ChatDraft.toSnapshot(): ChatDraftSnapshot = ChatDraftSnapshot(
    message = message,
    replyToMessageId = replyToMessageId,
    threadId = threadId,
    uploadIds = uploadIds,
)

internal fun ChatMember.toMember(): ChatMemberV2 = ChatMemberV2(
    userId = userId,
    username = username,
    name = name,
    following = following,
    muted = muted,
)

internal fun ChatIdentity.owns(userId: String, username: String): Boolean {
    if (username.isNotBlank() && username in usernames) return true
    if (userId.isNotBlank() && userId in userIds) return true
    return false
}

internal fun ChatPmFolder.toDomain(): PrivateMessageFolder = when (this) {
    ChatPmFolder.Inbox -> PrivateMessageFolder.Inbox
    ChatPmFolder.Sent -> PrivateMessageFolder.Sent
    ChatPmFolder.Archive -> PrivateMessageFolder.Archive
}

internal fun ChatMessageDirectionV2.toDomain(): ChatMessageDirection = when (this) {
    ChatMessageDirectionV2.Past -> ChatMessageDirection.Past
    ChatMessageDirectionV2.Future -> ChatMessageDirection.Future
}

internal fun ChatNotificationLevelV2.toDomain(): ChatNotificationLevel = when (this) {
    ChatNotificationLevelV2.Normal -> ChatNotificationLevel.Normal
    ChatNotificationLevelV2.Mention -> ChatNotificationLevel.Mention
    ChatNotificationLevelV2.Always -> ChatNotificationLevel.Always
    ChatNotificationLevelV2.Muted -> ChatNotificationLevel.Muted
}

internal fun Topic.toPrivateMessage(now: Long): ChatPrivateMessage = ChatPrivateMessage(
    sourceId = sourceId,
    topicId = id,
    title = chatTitleOf(),
    excerpt = (summary?.takeIf { it.isNotBlank() } ?: content).chatPlainExcerpt(),
    authorName = author.name,
    replyCount = commentCount,
    lastActivityLabel = relativeTimeLabel(
        now,
        lastReplyAt ?: createdAt.toEpochMilliseconds(),
    ),
    accent = SourceIdentityTable.accentFor(sourceId),
)

internal fun Topic.chatTitleOf(): String = title?.takeIf { it.isNotBlank() }
    ?: content.lineSequence().firstOrNull()?.trim().orEmpty().take(80)
        .ifBlank { "私信 $id" }

internal fun String.chatPlainExcerpt(limit: Int = 160): String =
    replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(limit)
