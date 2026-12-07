package ai.saniou.thread.v2.chat

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.UploadProgress

/**
 * The narrow port one chat conversation needs. The production adapter maps
 * `ChatConnector`; previews and tests supply fakes.
 *
 * Reply targeting is deliberately absent: `ChatConnector.sendMessage` accepts a
 * thread id but no `in_reply_to` id, so the composer cannot promise context the
 * committed connector would drop. Received messages still expose their real
 * `inReplyToId` for display.
 */
interface ChatConversationDependenciesV2 {
    /** Real upload capability of the selected source; false hides the picker. */
    val supportsAttachments: Boolean get() = false

    /** Real presence capability of the selected source; false hides the typing line. */
    val supportsTypingPresence: Boolean get() = false

    /**
     * Real AI-summary capability of the selected source; false hides the whole entry point so a
     * source without the plugin never renders a dead "AI 总结" button.
     */
    val supportsAiSummary: Boolean get() = false

    suspend fun channel(channelId: String): Result<ChatChannelHeaderV2?>

    suspend fun messages(
        channelId: String,
        direction: ChatMessageDirectionV2?,
        targetMessageId: String?,
        fetchFromLastRead: Boolean,
    ): Result<ChatMessageWindowV2>

    suspend fun sendMessage(
        channelId: String,
        text: String,
        threadId: String?,
        uploadIds: List<String> = emptyList(),
    ): Result<String>

    suspend fun editMessage(
        channelId: String,
        messageId: String,
        text: String,
        uploadIds: List<String> = emptyList(),
    ): Result<Unit>

    /** Platform file picker; null when unavailable or cancelled. */
    suspend fun pickAttachment(): PostAttachment? = null

    /**
     * Upload one staged chat attachment. [onProgress] must only receive measured bytes;
     * a connector that cannot measure them never calls it and the chip stays indeterminate.
     */
    suspend fun uploadAttachment(
        channelId: String,
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit,
    ): Result<ChatUploadV2> = Result.failure(
        UnsupportedOperationException("聊天附件上传尚未接入"),
    )

    suspend fun sendTyping(
        channelId: String,
        threadId: String?,
        typing: Boolean,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("聊天输入状态尚未接入"))

    suspend fun typingUsers(
        channelId: String,
        threadId: String?,
    ): Result<List<String>> = Result.failure(UnsupportedOperationException("聊天输入状态尚未接入"))

    /**
     * Summarise the last [sinceHours] hours of [channelId]. Only the plugin's windows are valid;
     * a connector rejects anything else instead of sending it.
     */
    suspend fun summarizeChannel(channelId: String, sinceHours: Int): Result<String> =
        Result.failure(UnsupportedOperationException("聊天 AI 总结尚未接入"))

    suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit>

    suspend fun restoreMessage(channelId: String, messageId: String): Result<Unit>

    suspend fun react(
        channelId: String,
        messageId: String,
        emoji: String,
        action: ChatReactionActionV2,
    ): Result<Unit>

    suspend fun threads(channelId: String): Result<List<ChatThreadV2>>

    /**
     * Replies inside one thread. The channel window has no thread filter, so a thread view uses
     * this separate read. Default fails honestly for a source without the endpoint.
     */
    suspend fun threadMessages(channelId: String, threadId: String): Result<ChatMessageWindowV2> =
        Result.failure(UnsupportedOperationException("消息线程读取尚未接入"))

    /** Mark one thread read; a failure is reported, never swallowed. */
    suspend fun markThreadRead(channelId: String, threadId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("消息线程已读尚未接入"))

    /**
     * Rename a channel. Only group DMs are offered by the sheet; the server still enforces who
     * may rename, and its error text is surfaced verbatim.
     */
    suspend fun renameChannel(channelId: String, name: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("频道改名尚未接入"))

    suspend fun pins(channelId: String): Result<List<ChatPinV2>>

    suspend fun pin(channelId: String, messageId: String): Result<Unit>

    suspend fun unpin(channelId: String, messageId: String): Result<Unit>

    suspend fun markPinsRead(channelId: String): Result<Unit>

    suspend fun draft(channelId: String, threadId: String?): Result<ChatDraftSnapshotV2?>

    suspend fun saveDraft(channelId: String, snapshot: ChatDraftSnapshotV2): Result<Unit>

    suspend fun setNotificationLevel(
        channelId: String,
        level: ChatNotificationLevelV2,
    ): Result<Unit>

    suspend fun search(channelId: String, query: String): Result<List<ChatMessageV2>>

    suspend fun members(channelId: String, query: String?): Result<List<ChatMemberV2>>

    /** Add usernames to the channel; the server's validation text surfaces unchanged. */
    suspend fun addMembers(channelId: String, usernames: List<String>): Result<Unit> =
        Result.failure(UnsupportedOperationException("添加频道成员尚未接入"))

    /** Remove one member; only offered when `canRemoveMembers` is true. */
    suspend fun removeMember(channelId: String, userId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("移除频道成员尚未接入"))

    /** Server flag reasons (`/post_action_types.json`), filtered by the message's own keys. */
    suspend fun flagReasons(): Result<List<ChatFlagReasonV2>> =
        Result.failure(UnsupportedOperationException("举报理由尚未接入"))

    /** Submit a chat-message flag; failures carry the server's 403/429 text. */
    suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String?,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("举报消息尚未接入"))

    /** Bookmark a message and return the server bookmark id. */
    suspend fun bookmark(channelId: String, messageId: String): Result<String> =
        Result.failure(UnsupportedOperationException("收藏消息尚未接入"))

    /** Remove a bookmark, resolving the id locally/server-side when [bookmarkId] is absent. */
    suspend fun unbookmark(
        channelId: String,
        messageId: String,
        bookmarkId: String?,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("取消收藏尚未接入"))

    /**
     * Clipboard write for a message body or a summary.
     *
     * A `Result` on purpose: the reducer cannot know whether the platform clipboard
     * accepted the text, and a page that says 「已复制」 while nothing was written is a
     * silent lie. The default fails so a host that never wired a clipboard says so.
     *
     * Failure is reported; success means the platform surface accepted the text.
     */
    fun copyText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /** Honest no-op port used by shell tests that never open a chat route. */
    companion object {
        val Empty: ChatConversationDependenciesV2 = object : ChatConversationDependenciesV2 {
            override suspend fun channel(channelId: String): Result<ChatChannelHeaderV2?> =
                Result.failure(UnsupportedOperationException("聊天尚未接入"))

            override suspend fun messages(
                channelId: String,
                direction: ChatMessageDirectionV2?,
                targetMessageId: String?,
                fetchFromLastRead: Boolean,
            ): Result<ChatMessageWindowV2> =
                Result.failure(UnsupportedOperationException("聊天消息尚未接入"))

            override suspend fun sendMessage(
                channelId: String,
                text: String,
                threadId: String?,
                uploadIds: List<String>,
            ): Result<String> =
                Result.failure(UnsupportedOperationException("发送聊天消息尚未接入"))

            override suspend fun editMessage(
                channelId: String,
                messageId: String,
                text: String,
                uploadIds: List<String>,
            ): Result<Unit> = Result.failure(UnsupportedOperationException("编辑消息尚未接入"))

            override suspend fun deleteMessage(
                channelId: String,
                messageId: String,
            ): Result<Unit> = Result.failure(UnsupportedOperationException("删除消息尚未接入"))

            override suspend fun restoreMessage(
                channelId: String,
                messageId: String,
            ): Result<Unit> = Result.failure(UnsupportedOperationException("恢复消息尚未接入"))

            override suspend fun react(
                channelId: String,
                messageId: String,
                emoji: String,
                action: ChatReactionActionV2,
            ): Result<Unit> = Result.failure(UnsupportedOperationException("表情回应尚未接入"))

            override suspend fun threads(channelId: String): Result<List<ChatThreadV2>> =
                Result.failure(UnsupportedOperationException("消息线程尚未接入"))

            override suspend fun renameChannel(
                channelId: String,
                name: String,
            ): Result<Unit> = Result.failure(UnsupportedOperationException("频道改名尚未接入"))

            override suspend fun pins(channelId: String): Result<List<ChatPinV2>> =
                Result.failure(UnsupportedOperationException("置顶消息尚未接入"))

            override suspend fun pin(channelId: String, messageId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("置顶消息尚未接入"))

            override suspend fun unpin(channelId: String, messageId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("取消置顶尚未接入"))

            override suspend fun markPinsRead(channelId: String): Result<Unit> =
                Result.failure(UnsupportedOperationException("置顶已读尚未接入"))

            override suspend fun draft(
                channelId: String,
                threadId: String?,
            ): Result<ChatDraftSnapshotV2?> =
                Result.failure(UnsupportedOperationException("聊天草稿尚未接入"))

            override suspend fun saveDraft(
                channelId: String,
                snapshot: ChatDraftSnapshotV2,
            ): Result<Unit> = Result.failure(UnsupportedOperationException("聊天草稿尚未接入"))

            override suspend fun setNotificationLevel(
                channelId: String,
                level: ChatNotificationLevelV2,
            ): Result<Unit> =
                Result.failure(UnsupportedOperationException("通知设置尚未接入"))

            override suspend fun search(
                channelId: String,
                query: String,
            ): Result<List<ChatMessageV2>> =
                Result.failure(UnsupportedOperationException("频道内搜索尚未接入"))

            override suspend fun members(
                channelId: String,
                query: String?,
            ): Result<List<ChatMemberV2>> =
                Result.failure(UnsupportedOperationException("频道成员尚未接入"))
        }
    }
}
