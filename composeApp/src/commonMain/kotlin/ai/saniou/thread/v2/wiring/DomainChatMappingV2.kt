@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.v2.wiring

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
import ai.saniou.thread.v2.chat.ChatChannelHeaderV2
import ai.saniou.thread.v2.chat.ChatChannelV2
import ai.saniou.thread.v2.chat.ChatDraftSnapshotV2
import ai.saniou.thread.v2.chat.ChatMemberV2
import ai.saniou.thread.v2.chat.ChatMessageDirectionV2
import ai.saniou.thread.v2.chat.ChatMessageV2
import ai.saniou.thread.v2.chat.ChatMessageWindowV2
import ai.saniou.thread.v2.chat.ChatNotificationLevelV2
import ai.saniou.thread.v2.chat.ChatPinV2
import ai.saniou.thread.v2.chat.ChatPmFolderV2
import ai.saniou.thread.v2.chat.ChatPrivateMessageV2
import ai.saniou.thread.v2.chat.ChatReactionActionV2
import ai.saniou.thread.v2.chat.ChatReactionV2
import ai.saniou.thread.v2.chat.ChatThreadV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2

/** Best-effort identity for own-message gating; empty when the source exposes no account. */
internal data class ChatIdentityV2(
    val usernames: Set<String> = emptySet(),
    val userIds: Set<String> = emptySet(),
)

internal fun Account?.toIdentityV2(): ChatIdentityV2 {
    if (this == null) return ChatIdentityV2()
    return ChatIdentityV2(
        usernames = listOfNotNull(alias, uid).map { it.trim() }.filter { it.isNotBlank() }.toSet(),
        userIds = listOfNotNull(uid, id).map { it.trim() }.filter { it.isNotBlank() }.toSet(),
    )
}

/**
 * Channel header for the conversation pane. Permission flags are copied verbatim, including a
 * `null` `canRemoveMembers` — the member sheet treats "not reported" as "no action", never as
 * permission.
 */
internal fun ChatChannel.toHeaderV2(
    accent: ThreadSourceV2,
    sourceName: String,
): ChatChannelHeaderV2 = ChatChannelHeaderV2(
    id = id,
    title = title.ifBlank { slug ?: id },
    description = description.orEmpty().chatPlainExcerptV2(160),
    membersCount = membersCount,
    muted = muted,
    direct = isDirect,
    accent = accent,
    sourceName = sourceName,
    canRemoveMembers = canRemoveMembers,
    isGroupDm = isGroupDm,
)

internal fun ChatChannel.toChannelV2(now: Long): ChatChannelV2 = ChatChannelV2(
    id = id,
    title = title.ifBlank { slug ?: id },
    description = description.orEmpty().chatPlainExcerptV2(160),
    unreadCount = unreadCount,
    mentionCount = mentionCount,
    muted = muted,
    starred = starred,
    direct = isDirect,
    membersCount = membersCount,
    lastActivityLabel = lastMessageAt?.let {
        relativeTimeLabelV2(now, it.toEpochMilliseconds())
    }.orEmpty(),
)

internal fun ChatMessagePage.toWindowV2(
    channelId: String,
    identity: ChatIdentityV2,
    now: Long,
): ChatMessageWindowV2 = ChatMessageWindowV2(
    messages = messages.map { it.toMessageV2(channelId, identity, now) },
    canLoadPast = canLoadMorePast,
    canLoadFuture = canLoadMoreFuture,
    lastReadMessageId = lastReadMessageId,
)

internal fun ChatMessage.toMessageV2(
    channelId: String,
    identity: ChatIdentityV2,
    now: Long,
): ChatMessageV2 {
    val resolvedChannelId = channelId.ifBlank { this.channelId }
    return ChatMessageV2(
        id = id,
        channelId = resolvedChannelId.ifBlank { this.channelId },
        authorId = userId,
        authorName = name?.takeIf { it.isNotBlank() } ?: username.ifBlank { userId },
        body = message,
        timeLabel = relativeTimeLabelV2(now, createdAt.toEpochMilliseconds()),
        createdAtMs = createdAt.toEpochMilliseconds(),
        own = identity.owns(userId, username),
        edited = edited || editedAt != null,
        deleted = isDeleted,
        reactions = reactions.map { it.toV2() },
        threadId = threadId,
        replyToId = inReplyToId,
        pinned = pinned,
        uploadIds = uploadIds,
        bookmarked = bookmarked,
        bookmarkId = bookmarkId,
        availableFlagKeys = availableFlagKeys,
    )
}

internal fun ChatMessageReaction.toV2(): ChatReactionV2 = ChatReactionV2(
    emoji = emoji,
    count = count,
    reacted = reacted,
)

internal fun ChatThread.toThreadV2(now: Long): ChatThreadV2 = ChatThreadV2(
    id = id,
    channelId = channelId,
    title = title?.takeIf { it.isNotBlank() } ?: "线程 $id",
    replyCount = replyCount,
    lastReplyLabel = lastReplyAt?.let {
        relativeTimeLabelV2(now, it.toEpochMilliseconds())
    }.orEmpty(),
    originalMessageId = originalMessageId,
    participants = participantUsernames,
)

internal fun ChatPin.toPinV2(
    channelId: String,
    identity: ChatIdentityV2,
    now: Long,
): ChatPinV2? {
    val mapped = message.toMessageV2(channelId, identity, now)
    return ChatPinV2(
        message = mapped.copy(pinned = true),
        pinnedBy = pinnedByUsername,
        pinnedAtLabel = pinnedAt?.let {
            relativeTimeLabelV2(now, it.toEpochMilliseconds())
        }.orEmpty(),
        excerpt = excerpt?.takeIf { it.isNotBlank() } ?: mapped.excerpt,
    )
}

internal fun ChatDraft.toSnapshotV2(): ChatDraftSnapshotV2 = ChatDraftSnapshotV2(
    message = message,
    replyToMessageId = replyToMessageId,
    threadId = threadId,
    uploadIds = uploadIds,
)

internal fun ChatMember.toMemberV2(): ChatMemberV2 = ChatMemberV2(
    userId = userId,
    username = username,
    name = name,
    following = following,
    muted = muted,
)

internal fun ChatIdentityV2.owns(userId: String, username: String): Boolean {
    if (username.isNotBlank() && username in usernames) return true
    if (userId.isNotBlank() && userId in userIds) return true
    return false
}

internal fun ChatPmFolderV2.toDomain(): PrivateMessageFolder = when (this) {
    ChatPmFolderV2.Inbox -> PrivateMessageFolder.Inbox
    ChatPmFolderV2.Sent -> PrivateMessageFolder.Sent
    ChatPmFolderV2.Archive -> PrivateMessageFolder.Archive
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

internal fun Topic.toPrivateMessageV2(now: Long): ChatPrivateMessageV2 = ChatPrivateMessageV2(
    sourceId = sourceId,
    topicId = id,
    title = chatTitleOfV2(),
    excerpt = (summary?.takeIf { it.isNotBlank() } ?: content).chatPlainExcerptV2(),
    authorName = author.name,
    replyCount = commentCount,
    lastActivityLabel = relativeTimeLabelV2(
        now,
        lastReplyAt ?: createdAt.toEpochMilliseconds(),
    ),
    accent = SourceIdentityTableV2.accentFor(sourceId),
)

internal fun Topic.chatTitleOfV2(): String = title?.takeIf { it.isNotBlank() }
    ?: content.lineSequence().firstOrNull()?.trim().orEmpty().take(80)
        .ifBlank { "私信 $id" }

internal fun String.chatPlainExcerptV2(limit: Int = 160): String =
    replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(limit)
