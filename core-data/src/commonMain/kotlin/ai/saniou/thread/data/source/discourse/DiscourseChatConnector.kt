package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.DiscourseChatSummarySinceHours
import ai.saniou.thread.data.source.discourse.remote.DiscourseChatSummaryTimeoutMillis
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatChannelUpdateRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreateDirectMessageChannelRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatDraftRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatEditMessageRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatFlagRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatNotificationsSettings
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatNotificationsSettingsRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatReactionRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseChatSendMessageRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUploadResponse
import ai.saniou.thread.data.cache.ChatBookmarkIdStore
import ai.saniou.thread.data.source.discourse.remote.dto.toDiscourseDraftData
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.chat.ChatChannel
import ai.saniou.thread.domain.model.chat.ChatDraft
import ai.saniou.thread.domain.model.chat.ChatMember
import ai.saniou.thread.domain.model.chat.ChatMessageDirection
import ai.saniou.thread.domain.model.chat.ChatMessagePage
import ai.saniou.thread.domain.model.chat.ChatNotificationLevel
import ai.saniou.thread.domain.model.chat.ChatPin
import ai.saniou.thread.domain.model.chat.ChatReactionAction
import ai.saniou.thread.domain.model.chat.ChatSearchPage
import ai.saniou.thread.domain.model.chat.ChatThread
import ai.saniou.thread.domain.model.chat.ChatUpload
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.source.ChatConnector
import ai.saniou.thread.network.HttpStatusException
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlin.random.Random
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Discourse chat plugin connector.
 *
 * Routes are split between the structured `/chat/api` API and two legacy verbs that still live
 * at `/chat/{channelId}` (send and react); both shapes are pinned by contract tests.
 */
class DiscourseChatConnector internal constructor(
    private val context: DiscourseConnectorContext,
    /** When present, chat uploads report real Ktor byte progress; otherwise Ktorfit uploads. */
    private val streamingUploader: DiscourseStreamingUploader? = null,
    /** Persists `(sourceId, channelId, messageId) -> bookmarkId` across restarts. */
    chatBookmarkIdStore: ChatBookmarkIdStore? = null,
) : ChatConnector {
    private val bookmarks = DiscourseChatBookmarkClient(context, chatBookmarkIdStore)
    override val sourceId: String get() = context.sourceId

    override val supportsAttachments: Boolean get() = true

    /** Chat typing rides the core presence plugin, which the chat plugin registers channels for. */
    override val supportsTypingPresence: Boolean get() = true

    /**
     * Discourse ships AI summaries through the optional `discourse-ai` plugin. No site flag
     * advertises it, so the entry point exists whenever the factory wired the route; a site
     * without the plugin fails [summarizeChannel] with the plugin-unavailable message instead
     * of pretending the feature works.
     */
    override val supportsAiSummary: Boolean get() = context.chatAi != null

    /** Stable per-connector client id; presence is keyed by `(user, client_id)`. */
    private val presenceClientId: String =
        "thread-" + Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16)

    override suspend fun getChannels(): Result<List<ChatChannel>> =
        discourseCall { context.api.getChatChannels() }.map { response ->
            val tracking = response.tracking.channelTracking
            response.publicChannels.map { it.toDomain(tracking) } +
                response.directMessageChannels.map { it.toDomain(tracking) }
        }

    override suspend fun browseChannels(
        filter: String?,
        offset: Int,
        limit: Int,
    ): Result<List<ChatChannel>> = discourseCall {
        context.api.browseChatChannels(
            filter = filter,
            offset = offset,
            limit = limit,
            status = BROWSE_STATUS_OPEN,
        )
    }.map { response -> response.channels.map { it.toDomain() } }

    override suspend fun getMessages(
        channelId: String,
        direction: ChatMessageDirection?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessagePage> = discourseCall {
        context.api.getChatMessages(
            channelId = channelId,
            direction = direction?.wireValue,
            targetMessageId = targetMessageId,
            fetchFromLastRead = fetchFromLastRead.takeIf { it },
        )
    }.map { response ->
        val channelTracking = response.tracking.channelTracking[channelId]
        val messages = response.messages.map { it.toDomain(context.baseUrl, channelId) }
        messages.forEach { bookmarks.rememberFromMessage(channelId, it) }
        ChatMessagePage(
            messages = messages,
            canLoadMore = response.meta.canLoadMorePast || response.meta.canLoadMoreFuture,
            lastReadMessageId = response.tracking.lastReadMessageId
                ?: channelTracking?.lastReadMessageId,
            canLoadMorePast = response.meta.canLoadMorePast,
            canLoadMoreFuture = response.meta.canLoadMoreFuture,
        )
    }

    override suspend fun sendMessage(
        channelId: String,
        message: String,
        threadId: String?,
        uploadIds: List<String>,
    ): Result<String> = discourseCall {
        context.api.sendChatMessage(
            channelId = channelId,
            request = DiscourseChatSendMessageRequest(
                message = message,
                threadId = threadId?.toLongOrNull(),
                uploadIds = uploadIds.numericIds(),
            ),
        )
    }.map { response ->
        response.messageId
            ?: throw IllegalStateException("Discourse did not return the sent message id")
    }

    override suspend fun editMessage(
        channelId: String,
        messageId: String,
        message: String,
        uploadIds: List<String>,
    ): Result<Unit> = discourseCall {
        context.api.editChatMessage(
            channelId = channelId,
            messageId = messageId,
            request = DiscourseChatEditMessageRequest(
                message = message,
                uploadIds = uploadIds.numericIds(),
            ),
        )
    }.map { }

    override suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit> =
        discourseCall { context.api.deleteChatMessage(channelId, messageId) }.map { }

    override suspend fun restoreMessage(channelId: String, messageId: String): Result<Unit> =
        discourseCall { context.api.restoreChatMessage(channelId, messageId) }.map { }

    override suspend fun react(
        channelId: String,
        messageId: String,
        emoji: String,
        action: ChatReactionAction,
    ): Result<Unit> = discourseCall {
        context.api.reactToChatMessage(
            channelId = channelId,
            messageId = messageId,
            request = DiscourseChatReactionRequest(
                emoji = emoji,
                reactAction = action.wireValue,
            ),
        )
    }.map { }

    override suspend fun getThreads(channelId: String): Result<List<ChatThread>> =
        discourseCall { context.api.getChatThreads(channelId) }.map { response ->
            response.threads.map { it.toDomain(channelId) }
        }

    override suspend fun getThreadMessages(
        channelId: String,
        threadId: String,
        direction: ChatMessageDirection?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessagePage> = discourseCall {
        context.api.getChatThreadMessages(
            channelId = channelId,
            threadId = threadId,
            direction = direction?.wireValue,
            targetMessageId = targetMessageId,
            fetchFromLastRead = fetchFromLastRead.takeIf { it },
        )
    }.map { response ->
        val messages = response.messages.map { it.toDomain(context.baseUrl, channelId) }
        messages.forEach { bookmarks.rememberFromMessage(channelId, it) }
        ChatMessagePage(
            messages = messages,
            canLoadMore = response.meta.canLoadMorePast || response.meta.canLoadMoreFuture,
            lastReadMessageId = response.tracking.lastReadMessageId,
            canLoadMorePast = response.meta.canLoadMorePast,
            canLoadMoreFuture = response.meta.canLoadMoreFuture,
        )
    }

    override suspend fun markThreadRead(
        channelId: String,
        threadId: String,
    ): Result<Unit> = discourseCall {
        context.api.markChatThreadRead(channelId, threadId)
    }.map { }

    override suspend fun getPins(channelId: String): Result<List<ChatPin>> =
        discourseCall { context.api.getChatPins(channelId) }.map { response ->
            response.pinnedMessages.mapNotNull { it.toDomain(context.baseUrl, channelId) }
        }

    override suspend fun pin(channelId: String, messageId: String): Result<Unit> =
        discourseCall { context.api.pinChatMessage(channelId, messageId) }.map { }

    override suspend fun unpin(channelId: String, messageId: String): Result<Unit> =
        discourseCall { context.api.unpinChatMessage(channelId, messageId) }.map { }

    override suspend fun markPinsRead(channelId: String): Result<Unit> =
        discourseCall { context.api.markChatPinsRead(channelId) }.map { }

    /**
     * Discourse exposes the current user's chat drafts through `/session/current.json`
     * (`current_user.chat_drafts`), not through a per-channel GET route.
     */
    override suspend fun getDraft(channelId: String, threadId: String?): Result<ChatDraft?> =
        discourseCall { context.api.getCurrentSession() }.map { session ->
            session.currentUser?.chatDrafts.orEmpty()
                .firstOrNull { it.channelId == channelId && it.threadId == threadId }
                ?.toDomain()
        }

    override suspend fun saveDraft(draft: ChatDraft): Result<Unit> = discourseCall {
        val request = DiscourseChatDraftRequest(data = draft.toDiscourseDraftData())
        val threadId = draft.threadId
        if (threadId != null) {
            context.api.saveChatThreadDraft(draft.channelId, threadId, request)
        } else {
            context.api.saveChatDraft(draft.channelId, request)
        }
    }.map { }

    override suspend fun setNotificationLevel(
        channelId: String,
        level: ChatNotificationLevel,
    ): Result<Unit> = discourseCall {
        context.api.updateChatNotificationsSettings(
            channelId = channelId,
            request = DiscourseChatNotificationsSettingsRequest(
                notificationsSettings = DiscourseChatNotificationsSettings(
                    muted = level == ChatNotificationLevel.Muted,
                    notificationLevel = level.wireValue,
                ),
            ),
        )
    }.map { }

    override suspend fun search(
        query: String,
        channelId: String?,
        offset: Int,
        limit: Int,
    ): Result<ChatSearchPage> = discourseCall {
        context.api.searchChatMessages(
            query = query,
            channelId = channelId,
            offset = offset,
            limit = limit,
        )
    }.map { response ->
        ChatSearchPage(
            messages = response.messages.map {
                it.toDomain(context.baseUrl, channelId.orEmpty())
            },
            hasMore = response.meta.hasMore,
        )
    }

    override suspend fun getMembers(
        channelId: String,
        offset: Int,
        limit: Int,
        username: String?,
    ): Result<List<ChatMember>> = discourseCall {
        context.api.getChatChannelMembers(
            channelId = channelId,
            offset = offset,
            limit = limit,
            username = username,
        )
    }.map { response ->
        response.memberships.mapNotNull { it.toDomain(context.baseUrl) }
    }

    override suspend fun join(channelId: String): Result<Unit> =
        discourseCall { context.api.joinChatChannel(channelId) }.map { }

    override suspend fun leave(channelId: String): Result<Unit> =
        discourseCall { context.api.leaveChatChannel(channelId) }.map { }

    override suspend fun addMembers(
        channelId: String,
        usernames: List<String>,
    ): Result<Unit> {
        val cleaned = usernames.map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() }
            .distinct()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("请填写要添加的用户名"))
        }
        return discourseCall {
            context.api.addChatChannelMembers(channelId, cleaned)
        }.map { }
    }

    override suspend fun removeMember(channelId: String, userId: String): Result<Unit> {
        if (userId.isBlank()) {
            return Result.failure(IllegalArgumentException("缺少要移除的成员 id"))
        }
        return discourseCall {
            context.api.removeChatChannelMember(channelId, userId)
        }.map { }
    }

    override suspend fun renameChannel(channelId: String, name: String): Result<Unit> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("频道名称不能为空"))
        }
        return discourseCall {
            context.api.updateChatChannel(
                channelId = channelId,
                request = DiscourseChatChannelUpdateRequest(name = trimmed),
            )
        }.map { }
    }

    override suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> = discourseCall {
        context.api.flagChatMessage(
            channelId = channelId,
            messageId = messageId,
            request = DiscourseChatFlagRequest(
                flagTypeId = flagTypeId,
                message = message?.trim()?.takeIf(String::isNotBlank),
            ),
        )
    }.map { }

    override suspend fun createDirectMessageChannel(
        usernames: List<String>,
        name: String?,
    ): Result<String> {
        val cleaned = usernames
            .map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("请填写至少一位收件人"))
        }
        return discourseCall {
            context.api.createDirectMessageChannel(
                DiscourseCreateDirectMessageChannelRequest(
                    targetUsernames = cleaned,
                    name = name?.trim()?.takeIf(String::isNotBlank),
                ),
            )
        }.mapCatching { response ->
            val channel = response.channel
                ?: error("服务器没有返回新会话")
            channel.id.takeIf(String::isNotBlank) ?: error("服务器没有返回会话 id")
        }
    }

    override suspend fun flagReasons(): Result<List<PostFlagReason>> =
        discourseCall { context.api.getPostActionTypes() }.map { response ->
            response.postActionTypes.filter { it.isFlag }.map { it.toDomain() }
        }

    override suspend fun bookmarkMessage(
        channelId: String,
        messageId: String,
    ): Result<String> = bookmarks.bookmark(channelId, messageId)

    override suspend fun unbookmarkMessage(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> = bookmarks.unbookmark(channelId, messageId, bookmarkId)

    override suspend fun uploadAttachment(
        channelId: String,
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): Result<ChatUpload> = try {
        val response = streamingUploader?.upload(
            attachment = attachment,
            onProgress = onProgress,
            uploadType = CHAT_UPLOAD_TYPE,
        ) ?: uploadThroughKtorfit(attachment)
        Result.success(response.toChatUpload())
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun sendTyping(
        channelId: String,
        threadId: String?,
        typing: Boolean,
    ): Result<Unit> {
        val channel = presenceChannel(channelId, threadId)
        return discourseCall {
            context.api.updatePresence(
                clientId = presenceClientId,
                presentChannels = listOf(channel).takeIf { typing },
                leaveChannels = listOf(channel).takeIf { !typing },
            )
        }.map { }
    }

    override suspend fun typingUsers(
        channelId: String,
        threadId: String?,
    ): Result<List<String>> = discourseCall {
        context.api.getPresence(listOf(presenceChannel(channelId, threadId)))
    }.map { states ->
        states[presenceChannel(channelId, threadId)]?.users.orEmpty()
            .map { it.username }
            .filter { it.isNotBlank() }
    }

    private suspend fun uploadThroughKtorfit(attachment: PostAttachment): DiscourseUploadResponse {
        require(attachment.bytes.isNotEmpty()) { "附件不能为空" }
        require(attachment.bytes.size <= MAX_UPLOAD_BYTES) { "Discourse 附件不能超过 20 MB" }
        val parts = formData {
            append(
                key = "file",
                value = attachment.bytes,
                headers = Headers.build {
                    append(HttpHeaders.ContentType, attachment.contentType)
                    append(HttpHeaders.ContentDisposition, "filename=\"${attachment.fileName}\"")
                },
            )
        }
        return context.api.upload(uploadType = CHAT_UPLOAD_TYPE, parts = parts).let { result ->
            when (result) {
                is ai.saniou.thread.network.SaniouResult.Success -> result.data
                is ai.saniou.thread.network.SaniouResult.Error -> throw result.ex
            }
        }
    }

    private fun presenceChannel(channelId: String, threadId: String?): String =
        if (threadId == null) {
            "/chat-reply/$channelId"
        } else {
            "/chat-reply/$channelId/thread/$threadId"
        }

    /**
     * `POST /discourse-ai/summarization/channels/{id}?since=`.
     *
     * Three honest refusals before the wire, one honest failure after it:
     * - a non-numeric channel id or a `since` outside the plugin's allow-list never leaves the
     *   client (the plugin would reject them, and the allow-list is part of the contract);
     * - 403/404 mean the site has no `discourse-ai` plugin (or it is disabled for this user), so
     *   the message says that instead of echoing a raw status;
     * - a blank `summary` is a failure: a summariser that answered nothing did not summarise.
     *
     * The request itself is bounded by a 120 s client-side timeout, matching the reference client,
     * because the plugin runs an LLM call and the app's default client sets no timeout at all.
     */
    override suspend fun summarizeChannel(
        channelId: String,
        sinceHours: Int,
    ): Result<String> {
        val api = context.chatAi ?: return Result.failure(
            UnsupportedOperationException("该站点未启用 discourse-ai 总结"),
        )
        val numericChannelId = channelId.toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("频道 id 必须是数字：$channelId"))
        if (sinceHours !in DiscourseChatSummarySinceHours) {
            return Result.failure(
                IllegalArgumentException(
                    "总结时间范围只能是 ${DiscourseChatSummarySinceHours.sorted().joinToString("/")} 小时，收到 $sinceHours",
                ),
            )
        }
        val result = try {
            withTimeoutOrNull(DiscourseChatSummaryTimeoutMillis) {
                discourseCall { api.summarizeChannel(numericChannelId, sinceHours) }
            } ?: Result.failure(
                IllegalStateException("总结请求超时（${DiscourseChatSummaryTimeoutMillis / 1000} 秒）"),
            )
        } catch (error: Exception) {
            Result.failure(error)
        }
        return result.fold(
            onSuccess = { dto ->
                val summary = dto.summary?.trim().orEmpty()
                if (summary.isEmpty()) {
                    Result.failure(IllegalStateException("总结接口没有返回内容"))
                } else {
                    Result.success(summary)
                }
            },
            onFailure = { error ->
                Result.failure(
                    if (error.isPluginUnavailable()) {
                        val status = (error as HttpStatusException).statusCode
                        IllegalStateException("该站点未启用 discourse-ai 总结（HTTP $status）")
                    } else {
                        error
                    },
                )
            },
        )
    }

    private fun DiscourseUploadResponse.toChatUpload(): ChatUpload = ChatUpload(
        id = id.toString(),
        url = url,
        shortUrl = shortUrl,
        fileName = originalFilename,
        contentType = contentType,
        sizeBytes = filesize,
    )

    private companion object {
        const val BROWSE_STATUS_OPEN = "open"
        const val CHAT_UPLOAD_TYPE = "chat"
        const val MAX_UPLOAD_BYTES = 20 * 1024 * 1024
    }
}

private fun List<String>.numericIds(): List<Long> = mapNotNull { it.toLongOrNull() }
