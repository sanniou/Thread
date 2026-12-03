@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.chat.ChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember
import ai.saniou.thread.domain.model.chat.ChatMessage
import ai.saniou.thread.domain.model.chat.ChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatMessagePage
import ai.saniou.thread.domain.model.chat.ChatMessageReaction
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatPin
import ai.saniou.thread.domain.model.chat.ChatReactionAction
import ai.saniou.thread.domain.model.chat.ChatThread
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.chat.ChatChannelHeaderV2
import ai.saniou.thread.v2.chat.ChatChannelV2
import ai.saniou.thread.v2.chat.ChatConversationDependenciesV2
import ai.saniou.thread.v2.chat.ChatDraftSnapshotV2
import ai.saniou.thread.v2.chat.ChatListDependenciesV2
import ai.saniou.thread.v2.chat.ChatListStateV2
import ai.saniou.thread.v2.chat.ChatMemberV2
import ai.saniou.thread.v2.chat.ChatMessageDirectionV2
import ai.saniou.thread.v2.chat.ChatMessageV2
import ai.saniou.thread.v2.chat.ChatMessageWindowV2
import ai.saniou.thread.v2.chat.ChatNotificationLevelV2
import ai.saniou.thread.v2.chat.ChatPinV2
import ai.saniou.thread.v2.chat.ChatPmFolderV2
import ai.saniou.thread.v2.chat.ChatPrivateMessagePageV2
import ai.saniou.thread.v2.chat.ChatPrivateMessageV2
import ai.saniou.thread.v2.chat.ChatReactionActionV2
import ai.saniou.thread.v2.chat.ChatReactionV2
import ai.saniou.thread.v2.chat.ChatThreadV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * Production adapters from `ChatConnector`/`PrivateMessageConnector` to the two
 * v2 Chat ports. No fake rows: every channel, message, thread, pin, member, draft
 * and private-message topic comes from the selected source's connector, and a
 * missing connector is a loud failure.
 *
 * Honest limitations of the committed domain layer (not hidden by this adapter):
 * - there is no typing/presence model and no upload staging beyond the ids a
 *   source already returns; the composer sends no reply-target id because
 *   `ChatConnector.sendMessage` has no such parameter;
 * - the connector exposes no "current chat user", so [ChatMessageV2.own] is
 *   derived from the stored account (`uid`/`alias`/`id`). When an account alias
 *   is only a note, own-message actions stay hidden — a safe false negative, the
 *   same convention the v2 profile adapter uses for `isCurrentUser`;
 * - private-message participant management (add/remove recipients after
 *   creation) has no connector method; only compose and archive are wired.
 */
private const val CHAT_BROWSE_LIMIT = 25
private const val CHAT_HEADER_BROWSE_LIMIT = 50
private const val CHAT_SEARCH_LIMIT = 20
private const val CHAT_MEMBER_LIMIT = 50

class DomainChatDependenciesV2(
    private val sourceId: String,
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val accountRepository: AccountRepository? = null,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val onOpenChannel: (ChatChannelV2) -> Unit = {},
    private val onOpenPrivateMessage: (ChatPrivateMessageV2) -> Unit = {},
    private val onCopyText: (String) -> Unit = {},
) : ChatListDependenciesV2, ChatConversationDependenciesV2 {

    private val sourceName: String
        get() = sourceRepository.getSource(sourceId)?.name ?: sourceId

    private val accent: ai.saniou.coreui.v2.theme.ThreadSourceV2
        get() = SourceIdentityTableV2.accentFor(sourceId)

    private var identity: ChatIdentityV2? = null
    private val channelCache = mutableMapOf<String, ChatChannelHeaderV2>()

    /** Initial state for the Chat destination list, so the store starts scoped. */
    fun initialState(): ChatListStateV2 = ChatListStateV2(
        sourceId = sourceId,
        sourceName = sourceName,
        accent = accent,
        privateMessagesSupported = registry.privateMessages(sourceId) != null,
    )

    /* --------------------------------------------------------------------- */
    /* Chat list                                                             */
    /* --------------------------------------------------------------------- */

    override suspend fun loadChannels(): Result<List<ChatChannelV2>> = chat().flatMap { connector ->
        connector.getChannels().map { channels ->
            val now = nowMs()
            channels.map { it.toChannelV2(now) }
        }
    }

    override suspend fun browseChannels(filter: String?): Result<List<ChatChannelV2>> =
        chat().flatMap { connector ->
            connector.browseChannels(filter = filter, offset = 0, limit = CHAT_BROWSE_LIMIT).map { channels ->
                channels.map { it.toChannelV2(nowMs()) }
            }
        }

    override suspend fun join(channelId: String): Result<Unit> =
        chat().flatMap { it.join(channelId) }

    override suspend fun leave(channelId: String): Result<Unit> =
        chat().flatMap { it.leave(channelId) }

    override suspend fun loadPrivateMessages(
        folder: ChatPmFolderV2,
        page: Int,
    ): Result<ChatPrivateMessagePageV2> {
        val connector = privateMessages()
            ?: return Result.failure(UnsupportedOperationException("来源「$sourceName」未接入站内信"))
        return connector.list(folder.toDomain(), page).map { result ->
            result.toPrivateMessagePageV2(nowMs())
        }
    }

    override suspend fun composePrivateMessage(
        recipients: List<String>,
        title: String,
        body: String,
    ): Result<String?> {
        val connector = privateMessages()
            ?: return Result.failure(UnsupportedOperationException("来源「$sourceName」未接入站内信"))
        return connector.compose(recipients, title, body).map { it.topicId }
    }

    override suspend fun archivePrivateMessage(topicId: String, archive: Boolean): Result<Unit> {
        val connector = privateMessages()
            ?: return Result.failure(UnsupportedOperationException("来源「$sourceName」未接入站内信"))
        return connector.archive(topicId, archive)
    }

    override fun openChannel(channel: ChatChannelV2) = onOpenChannel(channel)

    override fun openPrivateMessage(message: ChatPrivateMessageV2) =
        onOpenPrivateMessage(message)

    /* --------------------------------------------------------------------- */
    /* Conversation                                                          */
    /* --------------------------------------------------------------------- */

    override suspend fun channel(channelId: String): Result<ChatChannelHeaderV2?> {
        channelCache[channelId]?.let { return Result.success(it) }
        val connector = chat().getOrElse { return Result.failure(it) }
        val joined = connector.getChannels().getOrElse { return Result.failure(it) }
        val match = joined.firstOrNull { it.id == channelId }
            ?: connector.browseChannels(
                filter = null,
                offset = 0,
                limit = CHAT_HEADER_BROWSE_LIMIT,
            )
                .getOrNull()
                ?.firstOrNull { it.id == channelId }
            ?: return Result.success(null)
        val header = match.toHeaderV2()
        channelCache[channelId] = header
        return Result.success(header)
    }

    override suspend fun messages(
        channelId: String,
        direction: ChatMessageDirectionV2?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessageWindowV2> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        return connector.getMessages(
            channelId = channelId,
            direction = direction?.toDomain(),
            targetMessageId = targetMessageId,
            fetchFromLastRead = fetchFromLastRead,
        ).map { page ->
            page.toWindowV2(channelId, currentIdentity, nowMs())
        }
    }

    override suspend fun sendMessage(
        channelId: String,
        text: String,
        threadId: String?,
    ): Result<String> = chat().flatMap { connector ->
        connector.sendMessage(
            channelId = channelId,
            message = text,
            threadId = threadId,
            uploadIds = emptyList(),
        )
    }

    override suspend fun editMessage(
        channelId: String,
        messageId: String,
        text: String,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.editMessage(
            channelId = channelId,
            messageId = messageId,
            message = text,
            uploadIds = emptyList(),
        )
    }

    override suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit> =
        chat().flatMap { it.deleteMessage(channelId, messageId) }

    override suspend fun restoreMessage(channelId: String, messageId: String): Result<Unit> =
        chat().flatMap { it.restoreMessage(channelId, messageId) }

    override suspend fun react(
        channelId: String,
        messageId: String,
        emoji: String,
        action: ChatReactionActionV2,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.react(
            channelId = channelId,
            messageId = messageId,
            emoji = emoji,
            action = if (action == ChatReactionActionV2.Add) {
                ChatReactionAction.Add
            } else {
                ChatReactionAction.Remove
            },
        )
    }

    override suspend fun threads(channelId: String): Result<List<ChatThreadV2>> =
        chat().flatMap { connector ->
            connector.getThreads(channelId).map { threads ->
                threads.map { it.toThreadV2(nowMs()) }
            }
        }

    override suspend fun pins(channelId: String): Result<List<ChatPinV2>> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        val now = nowMs()
        return connector.getPins(channelId).map { pins ->
            pins.mapNotNull { it.toPinV2(channelId, currentIdentity, now) }
        }
    }

    override suspend fun pin(channelId: String, messageId: String): Result<Unit> =
        chat().flatMap { it.pin(channelId, messageId) }

    override suspend fun unpin(channelId: String, messageId: String): Result<Unit> =
        chat().flatMap { it.unpin(channelId, messageId) }

    override suspend fun markPinsRead(channelId: String): Result<Unit> =
        chat().flatMap { it.markPinsRead(channelId) }

    override suspend fun draft(
        channelId: String,
        threadId: String?,
    ): Result<ChatDraftSnapshotV2?> = chat().flatMap { connector ->
        connector.getDraft(channelId, threadId).map { draft -> draft?.toSnapshotV2() }
    }

    override suspend fun saveDraft(
        channelId: String,
        snapshot: ChatDraftSnapshotV2,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.saveDraft(
            ChatDraft(
                channelId = channelId,
                threadId = snapshot.threadId,
                message = snapshot.message,
                uploadIds = snapshot.uploadIds,
                replyToMessageId = snapshot.replyToMessageId,
                editing = false,
            ),
        )
    }

    override suspend fun setNotificationLevel(
        channelId: String,
        level: ChatNotificationLevelV2,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.setNotificationLevel(channelId, level.toDomain())
    }

    override suspend fun search(
        channelId: String,
        query: String,
    ): Result<List<ChatMessageV2>> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        val now = nowMs()
        return connector.search(query, channelId, offset = 0, limit = CHAT_SEARCH_LIMIT).map { page ->
            page.messages.map { it.toMessageV2(channelId, currentIdentity, now) }
        }
    }

    override suspend fun members(
        channelId: String,
        query: String?,
    ): Result<List<ChatMemberV2>> = chat().flatMap { connector ->
        connector.getMembers(
            channelId = channelId,
            offset = 0,
            limit = CHAT_MEMBER_LIMIT,
            username = query,
        ).map { members -> members.map { it.toMemberV2() } }
    }

    override fun copyText(text: String) = onCopyText(text)

    /* --------------------------------------------------------------------- */
    /* Internal                                                              */
    /* --------------------------------------------------------------------- */

    private fun chat(): Result<ChatConnector> {
        val connector = registry.chat(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源「$sourceName」未接入聊天"),
            )
        return Result.success(connector)
    }

    private fun privateMessages() = registry.privateMessages(sourceId)

    private fun ChatChannel.toHeaderV2(): ChatChannelHeaderV2 = ChatChannelHeaderV2(
        id = id,
        title = title.ifBlank { slug ?: id },
        description = description.orEmpty().plainExcerptV2(160),
        membersCount = membersCount,
        muted = muted,
        direct = isDirect,
        accent = accent,
        sourceName = sourceName,
    )

    private suspend fun identity(): ChatIdentityV2 {
        identity?.let { return it }
        val accounts = runCatching {
            accountRepository?.getCurrentAccounts()?.first().orEmpty()
                .filter { it.sourceId == sourceId }
        }.getOrDefault(emptyList())
        val account = accounts.firstOrNull { it.isCurrent } ?: accounts.firstOrNull()
        val resolved = account.toIdentityV2()
        identity = resolved
        return resolved
    }
}

/** Best-effort identity for own-message gating; empty when the source exposes no account. */
private data class ChatIdentityV2(
    val usernames: Set<String> = emptySet(),
    val userIds: Set<String> = emptySet(),
)

private fun Account?.toIdentityV2(): ChatIdentityV2 {
    if (this == null) return ChatIdentityV2()
    return ChatIdentityV2(
        usernames = listOfNotNull(alias, uid).map { it.trim() }.filter { it.isNotBlank() }.toSet(),
        userIds = listOfNotNull(uid, id).map { it.trim() }.filter { it.isNotBlank() }.toSet(),
    )
}

private fun ChatChannel.toChannelV2(now: Long): ChatChannelV2 = ChatChannelV2(
    id = id,
    title = title.ifBlank { slug ?: id },
    description = description.orEmpty().plainExcerptV2(160),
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

private fun ChatMessagePage.toWindowV2(
    channelId: String,
    identity: ChatIdentityV2,
    now: Long,
): ChatMessageWindowV2 = ChatMessageWindowV2(
    messages = messages.map { it.toMessageV2(channelId, identity, now) },
    canLoadPast = canLoadMorePast,
    canLoadFuture = canLoadMoreFuture,
    lastReadMessageId = lastReadMessageId,
)

private fun ChatMessage.toMessageV2(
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
    )
}

private fun ChatMessageReaction.toV2(): ChatReactionV2 = ChatReactionV2(
    emoji = emoji,
    count = count,
    reacted = reacted,
)

private fun ChatThread.toThreadV2(now: Long): ChatThreadV2 = ChatThreadV2(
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

private fun ChatPin.toPinV2(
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

private fun ChatDraft.toSnapshotV2(): ChatDraftSnapshotV2 = ChatDraftSnapshotV2(
    message = message,
    replyToMessageId = replyToMessageId,
    threadId = threadId,
    uploadIds = uploadIds,
)

private fun ChatMember.toMemberV2(): ChatMemberV2 = ChatMemberV2(
    userId = userId,
    username = username,
    name = name,
    following = following,
    muted = muted,
)

private fun ChatIdentityV2.owns(userId: String, username: String): Boolean {
    if (username.isNotBlank() && username in usernames) return true
    if (userId.isNotBlank() && userId in userIds) return true
    return false
}

private fun ChatPmFolderV2.toDomain(): PrivateMessageFolder = when (this) {
    ChatPmFolderV2.Inbox -> PrivateMessageFolder.Inbox
    ChatPmFolderV2.Sent -> PrivateMessageFolder.Sent
    ChatPmFolderV2.Archive -> PrivateMessageFolder.Archive
}

private fun ChatMessageDirectionV2.toDomain(): ChatMessageDirection = when (this) {
    ChatMessageDirectionV2.Past -> ChatMessageDirection.Past
    ChatMessageDirectionV2.Future -> ChatMessageDirection.Future
}

private fun ChatNotificationLevelV2.toDomain(): ChatNotificationLevel = when (this) {
    ChatNotificationLevelV2.Normal -> ChatNotificationLevel.Normal
    ChatNotificationLevelV2.Mention -> ChatNotificationLevel.Mention
    ChatNotificationLevelV2.Always -> ChatNotificationLevel.Always
    ChatNotificationLevelV2.Muted -> ChatNotificationLevel.Muted
}

private fun PagedResult<Topic>.toPrivateMessagePageV2(now: Long): ChatPrivateMessagePageV2 =
    ChatPrivateMessagePageV2(
        items = data.map { it.toPrivateMessageV2(now) },
        hasMore = nextCursor != null,
    )

private fun Topic.toPrivateMessageV2(now: Long): ChatPrivateMessageV2 = ChatPrivateMessageV2(
    sourceId = sourceId,
    topicId = id,
    title = titleOf(),
    excerpt = (summary?.takeIf { it.isNotBlank() } ?: content).plainExcerptV2(),
    authorName = author.name,
    replyCount = commentCount,
    lastActivityLabel = relativeTimeLabelV2(
        now,
        lastReplyAt ?: createdAt.toEpochMilliseconds(),
    ),
    accent = SourceIdentityTableV2.accentFor(sourceId),
)

private fun Topic.titleOf(): String = title?.takeIf { it.isNotBlank() }
    ?: content.lineSequence().firstOrNull()?.trim().orEmpty().take(80)
        .ifBlank { "私信 $id" }

private fun String.plainExcerptV2(limit: Int = 160): String =
    replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(limit)

/** Kotlin's [Result] has no `flatMap`; keep the adapter chains readable. */
private inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> =
    fold(onSuccess = transform, onFailure = { Result.failure(it) })
