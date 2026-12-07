@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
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
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.chat.ChatChannelHeaderV2
import ai.saniou.thread.v2.chat.ChatChannelV2
import ai.saniou.thread.v2.chat.ChatConversationDependenciesV2
import ai.saniou.thread.v2.chat.ChatDraftSnapshotV2
import ai.saniou.thread.v2.chat.ChatFlagReasonV2
import ai.saniou.thread.v2.chat.ChatListDependenciesV2
import ai.saniou.thread.v2.chat.ChatListStateV2
import ai.saniou.thread.v2.chat.ChatMemberV2
import ai.saniou.thread.v2.chat.ChatMessageDirectionV2
import ai.saniou.thread.v2.chat.ChatMessageV2
import ai.saniou.thread.v2.chat.ChatMessageWindowV2
import ai.saniou.thread.v2.chat.ChatNotificationLevelV2
import ai.saniou.thread.v2.chat.ChatPinV2
import ai.saniou.thread.v2.chat.ChatPmFolderV2
import ai.saniou.thread.v2.chat.ChatUploadV2
import ai.saniou.thread.v2.chat.ChatPrivateMessagePageV2
import ai.saniou.thread.v2.chat.ChatPrivateMessageV2
import ai.saniou.thread.v2.chat.ChatReactionActionV2
import ai.saniou.thread.v2.chat.ChatReactionV2
import ai.saniou.thread.v2.chat.ChatThreadV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * Production adapters from `ChatConnector`/`PrivateMessageConnector` to the two
 * v2 Chat ports. No fake rows: every channel, message, thread, pin, member, draft
 * and private-message topic comes from the selected source's connector, and a
 * missing connector is a loud failure.
 *
 * Honest limitations of the committed domain layer (not hidden by this adapter):
 * - chat uploads and typing/presence exist only where the connector advertises
 *   them (Discourse today); the composer hides both controls for other sources.
 *   Presence answers are filtered against the stored account, so the current user
 *   never appears in their own typing line;
 * - the composer sends no reply-target id because `ChatConnector.sendMessage`
 *   has no such parameter;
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

class DomainChatDependenciesV2(
    private val sourceId: String,
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val accountRepository: AccountRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val onOpenChannel: (ChatChannelV2) -> Unit = {},
    private val onOpenPrivateMessage: (ChatPrivateMessageV2) -> Unit = {},
    private val onCopyText: ((String) -> Unit)? = null,
) : ChatListDependenciesV2, ChatConversationDependenciesV2 {

    private val sourceName: String
        get() = sourceRepository.getSource(sourceId)?.name ?: sourceId

    /** Private-message reads, split into their own file; same connector, same loud failures. */
    private val pmReads = DomainChatPmReadsV2(
        connector = { registry.privateMessages(sourceId) },
        sourceId = sourceId,
        sourceName = { sourceName },
        nowMs = nowMs,
    )

    private val accent: ai.saniou.coreui.v2.theme.ThreadSourceV2
        get() = SourceIdentityTableV2.accentFor(sourceId)

    private var identity: ChatIdentityV2? = null
    private val channelCache = mutableMapOf<String, ChatChannelHeaderV2>()

    override val supportsAttachments: Boolean
        get() = attachmentPicker != null &&
            registry.chat(sourceId)?.supportsAttachments == true

    override val supportsTypingPresence: Boolean
        get() = registry.chat(sourceId)?.supportsTypingPresence == true

    /**
     * The endpoint is not advertised by any site capability flag, so the connector's own claim
     * is the only gate: Discourse wires the route and the failure path proves a site without the
     * plugin. Every other source leaves [ChatConnector.supportsAiSummary] false.
     */
    override val supportsAiSummary: Boolean
        get() = registry.chat(sourceId)?.supportsAiSummary == true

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

    override suspend fun createDirectMessageChannel(
        usernames: List<String>,
        name: String?,
    ): Result<String> = chat().flatMap { it.createDirectMessageChannel(usernames, name) }

    override suspend fun loadPrivateMessages(
        folder: ChatPmFolderV2,
        anchor: PageAnchor,
    ): Result<ChatPrivateMessagePageV2> = pmReads.list(folder, anchor)

    override suspend fun composePrivateMessage(
        recipients: List<String>,
        title: String,
        body: String,
        draftKey: String?,
    ): Result<String?> = pmReads.compose(recipients, title, body, draftKey)

    override suspend fun currentUsername(): String? = pmReads.currentUsername()

    override suspend fun archivePrivateMessage(topicId: String, archive: Boolean): Result<Unit> =
        pmReads.archive(topicId, archive)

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
        val header = match.toHeaderV2(accent = accent, sourceName = sourceName)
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
        uploadIds: List<String>,
    ): Result<String> = chat().flatMap { connector ->
        connector.sendMessage(
            channelId = channelId,
            message = text,
            threadId = threadId,
            uploadIds = uploadIds,
        )
    }

    override suspend fun editMessage(
        channelId: String,
        messageId: String,
        text: String,
        uploadIds: List<String>,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.editMessage(
            channelId = channelId,
            messageId = messageId,
            message = text,
            uploadIds = uploadIds,
        )
    }

    override suspend fun pickAttachment(): PostAttachment? =
        runCatching { attachmentPicker?.pickImage() }.getOrNull()

    override suspend fun uploadAttachment(
        channelId: String,
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): Result<ChatUploadV2> = chat().flatMap { connector ->
        if (!connector.supportsAttachments) {
            return@flatMap Result.failure(
                UnsupportedOperationException("来源「$sourceName」不支持聊天附件"),
            )
        }
        connector.uploadAttachment(channelId, attachment, onProgress).map { upload ->
            ChatUploadV2(
                id = upload.id,
                url = upload.url,
                fileName = upload.fileName.ifBlank { attachment.fileName },
            )
        }
    }

    override suspend fun sendTyping(
        channelId: String,
        threadId: String?,
        typing: Boolean,
    ): Result<Unit> = chat().flatMap { it.sendTyping(channelId, threadId, typing) }

    override suspend fun typingUsers(
        channelId: String,
        threadId: String?,
    ): Result<List<String>> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        return connector.typingUsers(channelId, threadId).map { users ->
            users.filterNot { currentIdentity.owns("", it) }.distinct()
        }
    }

    override suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit> =
        chat().flatMap { it.deleteMessage(channelId, messageId) }

    override suspend fun summarizeChannel(
        channelId: String,
        sinceHours: Int,
    ): Result<String> = chat().flatMap { connector ->
        if (!connector.supportsAiSummary) {
            return@flatMap Result.failure(
                UnsupportedOperationException("来源「$sourceName」未启用 AI 总结"),
            )
        }
        connector.summarizeChannel(channelId, sinceHours)
    }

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

    override suspend fun threadMessages(
        channelId: String,
        threadId: String,
    ): Result<ChatMessageWindowV2> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        return connector.getThreadMessages(channelId, threadId).map { page ->
            page.toWindowV2(channelId, currentIdentity, nowMs())
        }
    }

    override suspend fun markThreadRead(channelId: String, threadId: String): Result<Unit> =
        chat().flatMap { it.markThreadRead(channelId, threadId) }

    override suspend fun renameChannel(channelId: String, name: String): Result<Unit> =
        chat().flatMap { DomainChatModerationV2.renameChannel(it, channelId, name) }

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

    override suspend fun addMembers(
        channelId: String,
        usernames: List<String>,
    ): Result<Unit> = chat().flatMap { DomainChatModerationV2.addMembers(it, channelId, usernames) }

    override suspend fun removeMember(channelId: String, userId: String): Result<Unit> =
        chat().flatMap { DomainChatModerationV2.removeMember(it, channelId, userId) }

    override suspend fun flagReasons(): Result<List<ChatFlagReasonV2>> =
        chat().flatMap { DomainChatModerationV2.flagReasons(it) }

    override suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> = chat().flatMap {
        DomainChatModerationV2.flag(it, channelId, messageId, flagTypeId, message)
    }

    override suspend fun bookmark(channelId: String, messageId: String): Result<String> =
        chat().flatMap { DomainChatModerationV2.bookmark(it, channelId, messageId) }

    override suspend fun unbookmark(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> = chat().flatMap {
        DomainChatModerationV2.unbookmark(it, channelId, messageId, bookmarkId)
    }

    override suspend fun members(
        channelId: String,
        query: String?,
    ): Result<List<ChatMemberV2>> =
        chat().flatMap { DomainChatModerationV2.members(it, channelId, query) }

    // A throwing platform port becomes a reported failure, never a silent success. The
    // lambdas are platform callbacks (AWT clipboard, desktop share, `xdg-open`), so this
    // is the boundary where an exception has to be turned into a `Result`. A host that
    // never passed a clipboard fails here instead of claiming the text was copied.
    override fun copyText(text: String): Result<Unit> {
        val copy = onCopyText
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(text) }
    }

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

/** Kotlin's [Result] has no `flatMap`; keep the adapter chains readable. */
private inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> =
    fold(onSuccess = transform, onFailure = { Result.failure(it) })
