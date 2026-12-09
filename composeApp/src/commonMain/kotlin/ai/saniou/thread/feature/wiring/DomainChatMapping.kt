@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.chat.ChatChannel as DomainChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember as DomainChatMember
import ai.saniou.thread.domain.model.chat.ChatMessage as DomainChatMessage
import ai.saniou.thread.domain.model.chat.ChatMessageDirection as DomainChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatMessagePage
import ai.saniou.thread.domain.model.chat.ChatMessageReaction
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel as DomainChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatPin as DomainChatPin
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.chat.ChatThread as DomainChatThread
import ai.saniou.thread.domain.model.forum.Account as DomainAccount
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.chat.ChatChannelHeader
import ai.saniou.thread.feature.chat.ChatChannel
import ai.saniou.thread.feature.chat.ChatDraftSnapshot
import ai.saniou.thread.feature.chat.ChatMember
import ai.saniou.thread.feature.chat.ChatMessageDirection
import ai.saniou.thread.feature.chat.ChatMessage
import ai.saniou.thread.feature.chat.ChatMessageWindow
import ai.saniou.thread.feature.chat.ChatNotificationLevel
import ai.saniou.thread.feature.chat.ChatPin
import ai.saniou.thread.feature.chat.ChatPmFolder
import ai.saniou.thread.feature.chat.ChatPrivateMessage
import ai.saniou.thread.feature.chat.ChatReactionAction
import ai.saniou.thread.feature.chat.ChatReaction
import ai.saniou.thread.feature.chat.ChatThread
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel

/** Best-effort identity for own-message gating; empty when the source exposes no account. */
internal data class ChatIdentity(
    val usernames: Set<String> = emptySet(),
    val userIds: Set<String> = emptySet(),
)

internal fun DomainAccount?.toIdentity(): ChatIdentity {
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
internal fun DomainChatChannel.toHeader(
    accent: ThreadSource,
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

internal fun DomainChatChannel.toChannel(now: Long): ChatChannel = ChatChannel(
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

internal fun DomainChatMessage.toMessage(
    channelId: String,
    identity: ChatIdentity,
    now: Long,
): ChatMessage {
    val resolvedChannelId = channelId.ifBlank { this.channelId }
    return ChatMessage(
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

internal fun DomainChatThread.toThread(now: Long): ChatThread = ChatThread(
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

internal fun DomainChatPin.toPin(
    channelId: String,
    identity: ChatIdentity,
    now: Long,
): ChatPin? {
    val mapped = message.toMessage(channelId, identity, now)
    return ChatPin(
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

internal fun DomainChatMember.toMember(): ChatMember = ChatMember(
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

internal fun ChatMessageDirection.toDomain(): DomainChatMessageDirection = when (this) {
    ChatMessageDirection.Past -> DomainChatMessageDirection.Past
    ChatMessageDirection.Future -> DomainChatMessageDirection.Future
}

internal fun ChatNotificationLevel.toDomain(): DomainChatNotificationLevel = when (this) {
    ChatNotificationLevel.Normal -> DomainChatNotificationLevel.Normal
    ChatNotificationLevel.Mention -> DomainChatNotificationLevel.Mention
    ChatNotificationLevel.Always -> DomainChatNotificationLevel.Always
    ChatNotificationLevel.Muted -> DomainChatNotificationLevel.Muted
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
