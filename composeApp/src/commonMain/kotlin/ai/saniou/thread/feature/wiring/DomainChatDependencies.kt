@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.chat.ChatChannel as DomainChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember as DomainChatMember
import ai.saniou.thread.domain.model.chat.ChatMessage as DomainChatMessage
import ai.saniou.thread.domain.model.chat.ChatMessageDirection as DomainChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatMessagePage
import ai.saniou.thread.domain.model.chat.ChatMessageReaction
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel as DomainChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatPin as DomainChatPin
import ai.saniou.thread.domain.model.chat.ChatReactionAction as DomainChatReactionAction
import ai.saniou.thread.domain.model.chat.ChatThread as DomainChatThread
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.forum.Account as DomainAccount
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.feature.chat.ChatChannelHeader
import ai.saniou.thread.feature.chat.ChatChannel
import ai.saniou.thread.feature.chat.ChatConversationDependencies
import ai.saniou.thread.feature.chat.ChatDraftSnapshot
import ai.saniou.thread.feature.chat.ChatFlagReason
import ai.saniou.thread.feature.chat.ChatListDependencies
import ai.saniou.thread.feature.chat.ChatListState
import ai.saniou.thread.feature.chat.ChatMember
import ai.saniou.thread.feature.chat.ChatMessageDirection
import ai.saniou.thread.feature.chat.ChatMessage
import ai.saniou.thread.feature.chat.ChatMessageWindow
import ai.saniou.thread.feature.chat.ChatNotificationLevel
import ai.saniou.thread.feature.chat.ChatPin
import ai.saniou.thread.feature.chat.ChatPmFolder
import ai.saniou.thread.feature.chat.ChatUpload
import ai.saniou.thread.feature.chat.ChatPrivateMessagePage
import ai.saniou.thread.feature.chat.ChatPrivateMessage
import ai.saniou.thread.feature.chat.ChatReactionAction
import ai.saniou.thread.feature.chat.ChatReaction
import ai.saniou.thread.feature.chat.ChatThread
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * Production adapters from `ChatConnector`/`PrivateMessageConnector` to the two
 * Chat ports. No fake rows: every channel, message, thread, pin, member, draft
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
 * - the connector exposes no "current chat user", so [ChatMessage.own] is
 *   derived from the stored account (`uid`/`alias`/`id`). When an account alias
 *   is only a note, own-message actions stay hidden — a safe false negative, the
 *   same convention the profile adapter uses for `isCurrentUser`;
 * - private-message participant management (add/remove recipients after
 *   creation) has no connector method; only compose and archive are wired.
 */
private const val CHAT_BROWSE_LIMIT = 25
private const val CHAT_HEADER_BROWSE_LIMIT = 50
private const val CHAT_SEARCH_LIMIT = 20

class DomainChatDependencies(
    private val sourceId: String,
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val accountRepository: AccountRepository? = null,
    private val attachmentPicker: AttachmentPicker? = null,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val onOpenChannel: (ChatChannel) -> Unit = {},
    private val onOpenPrivateMessage: (ChatPrivateMessage) -> Unit = {},
    private val onCopyText: ((String) -> Unit)? = null,
) : ChatListDependencies, ChatConversationDependencies {

    private val sourceName: String
        get() = sourceRepository.getSource(sourceId)?.name ?: sourceId

    /** Private-message reads, split into their own file; same connector, same loud failures. */
    private val pmReads = DomainChatPmReads(
        connector = { registry.privateMessages(sourceId) },
        sourceId = sourceId,
        sourceName = { sourceName },
        nowMs = nowMs,
    )

    private val accent: ai.saniou.coreui.components.theme.ThreadSource
        get() = SourceIdentityTable.accentFor(sourceId)

    private var identity: ChatIdentity? = null
    private val channelCache = mutableMapOf<String, ChatChannelHeader>()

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
    fun initialState(): ChatListState = ChatListState(
        sourceId = sourceId,
        sourceName = sourceName,
        accent = accent,
        privateMessagesSupported = registry.privateMessages(sourceId) != null,
    )

    /* --------------------------------------------------------------------- */
    /* Chat list                                                             */
    /* --------------------------------------------------------------------- */

    override suspend fun loadChannels(): Result<List<ChatChannel>> = chat().flatMap { connector ->
        connector.getChannels().map { channels ->
            val now = nowMs()
            channels.map { it.toChannel(now) }
        }
    }

    override suspend fun browseChannels(filter: String?): Result<List<ChatChannel>> =
        chat().flatMap { connector ->
            connector.browseChannels(filter = filter, offset = 0, limit = CHAT_BROWSE_LIMIT).map { channels ->
                channels.map { it.toChannel(nowMs()) }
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
        folder: ChatPmFolder,
        anchor: PageAnchor,
    ): Result<ChatPrivateMessagePage> = pmReads.list(folder, anchor)

    override suspend fun composePrivateMessage(
        recipients: List<String>,
        title: String,
        body: String,
        draftKey: String?,
    ): Result<String?> = pmReads.compose(recipients, title, body, draftKey)

    override suspend fun currentUsername(): String? = pmReads.currentUsername()

    override suspend fun archivePrivateMessage(topicId: String, archive: Boolean): Result<Unit> =
        pmReads.archive(topicId, archive)

    override fun openChannel(channel: ChatChannel) = onOpenChannel(channel)

    override fun openPrivateMessage(message: ChatPrivateMessage) =
        onOpenPrivateMessage(message)

    /* --------------------------------------------------------------------- */
    /* Conversation                                                          */
    /* --------------------------------------------------------------------- */

    override suspend fun channel(channelId: String): Result<ChatChannelHeader?> {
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
        val header = match.toHeader(accent = accent, sourceName = sourceName)
        channelCache[channelId] = header
        return Result.success(header)
    }

    override suspend fun messages(
        channelId: String,
        direction: ChatMessageDirection?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessageWindow> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        return connector.getMessages(
            channelId = channelId,
            direction = direction?.toDomain(),
            targetMessageId = targetMessageId,
            fetchFromLastRead = fetchFromLastRead,
        ).map { page ->
            page.toWindow(channelId, currentIdentity, nowMs())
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
    ): Result<ChatUpload> = chat().flatMap { connector ->
        if (!connector.supportsAttachments) {
            return@flatMap Result.failure(
                UnsupportedOperationException("来源「$sourceName」不支持聊天附件"),
            )
        }
        connector.uploadAttachment(channelId, attachment, onProgress).map { upload ->
            ChatUpload(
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
        action: ChatReactionAction,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.react(
            channelId = channelId,
            messageId = messageId,
            emoji = emoji,
            action = if (action == ChatReactionAction.Add) {
                DomainChatReactionAction.Add
            } else {
                DomainChatReactionAction.Remove
            },
        )
    }

    override suspend fun threads(channelId: String): Result<List<ChatThread>> =
        chat().flatMap { connector ->
            connector.getThreads(channelId).map { threads ->
                threads.map { it.toThread(nowMs()) }
            }
        }

    override suspend fun threadMessages(
        channelId: String,
        threadId: String,
    ): Result<ChatMessageWindow> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        return connector.getThreadMessages(channelId, threadId).map { page ->
            page.toWindow(channelId, currentIdentity, nowMs())
        }
    }

    override suspend fun markThreadRead(channelId: String, threadId: String): Result<Unit> =
        chat().flatMap { it.markThreadRead(channelId, threadId) }

    override suspend fun renameChannel(channelId: String, name: String): Result<Unit> =
        chat().flatMap { DomainChatModeration.renameChannel(it, channelId, name) }

    override suspend fun pins(channelId: String): Result<List<ChatPin>> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        val now = nowMs()
        return connector.getPins(channelId).map { pins ->
            pins.mapNotNull { it.toPin(channelId, currentIdentity, now) }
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
    ): Result<ChatDraftSnapshot?> = chat().flatMap { connector ->
        connector.getDraft(channelId, threadId).map { draft -> draft?.toSnapshot() }
    }

    override suspend fun saveDraft(
        channelId: String,
        snapshot: ChatDraftSnapshot,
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
        level: ChatNotificationLevel,
    ): Result<Unit> = chat().flatMap { connector ->
        connector.setNotificationLevel(channelId, level.toDomain())
    }

    override suspend fun search(
        channelId: String,
        query: String,
    ): Result<List<ChatMessage>> {
        val connector = chat().getOrElse { return Result.failure(it) }
        val currentIdentity = identity()
        val now = nowMs()
        return connector.search(query, channelId, offset = 0, limit = CHAT_SEARCH_LIMIT).map { page ->
            page.messages.map { it.toMessage(channelId, currentIdentity, now) }
        }
    }

    override suspend fun addMembers(
        channelId: String,
        usernames: List<String>,
    ): Result<Unit> = chat().flatMap { DomainChatModeration.addMembers(it, channelId, usernames) }

    override suspend fun removeMember(channelId: String, userId: String): Result<Unit> =
        chat().flatMap { DomainChatModeration.removeMember(it, channelId, userId) }

    override suspend fun flagReasons(): Result<List<ChatFlagReason>> =
        chat().flatMap { DomainChatModeration.flagReasons(it) }

    override suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> = chat().flatMap {
        DomainChatModeration.flag(it, channelId, messageId, flagTypeId, message)
    }

    override suspend fun bookmark(channelId: String, messageId: String): Result<String> =
        chat().flatMap { DomainChatModeration.bookmark(it, channelId, messageId) }

    override suspend fun unbookmark(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> = chat().flatMap {
        DomainChatModeration.unbookmark(it, channelId, messageId, bookmarkId)
    }

    override suspend fun members(
        channelId: String,
        query: String?,
    ): Result<List<ChatMember>> =
        chat().flatMap { DomainChatModeration.members(it, channelId, query) }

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

    private suspend fun identity(): ChatIdentity {
        identity?.let { return it }
        val accounts = runCatching {
            accountRepository?.getCurrentAccounts()?.first().orEmpty()
                .filter { it.sourceId == sourceId }
        }.getOrDefault(emptyList())
        val account = accounts.firstOrNull { it.isCurrent } ?: accounts.firstOrNull()
        val resolved = account.toIdentity()
        identity = resolved
        return resolved
    }
}

/** Kotlin's [Result] has no `flatMap`; keep the adapter chains readable. */
private inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> =
    fold(onSuccess = transform, onFailure = { Result.failure(it) })
