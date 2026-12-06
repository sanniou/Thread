package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.PagedResult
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
import ai.saniou.thread.domain.model.chat.PmParticipant
import ai.saniou.thread.domain.model.chat.ChatUpload
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.repository.PostResult

/**
 * Discourse-style chat surface: channels, message windows, threads, pins, drafts, members and
 * per-channel notification settings.
 *
 * Every method has a default "unsupported" failure so a source only overrides what it can
 * honestly serve; [SourceConformance] still requires a connector whenever
 * [ai.saniou.thread.domain.model.SourceCapabilities.supportsChat] is advertised.
 */
interface ChatConnector : SourceConnector {
    /**
     * `true` only when [uploadAttachment] is backed by a real server upload. A source that
     * cannot upload must leave this false so the composer hides the picker instead of
     * failing after the user chose a file.
     */
    val supportsAttachments: Boolean get() = false

    /**
     * `true` only when [sendTyping]/[typingUsers] are backed by a real presence endpoint.
     * The composer shows a typing line only for sources that answer this; no client-side
     * animation ever stands in for server data.
     */
    val supportsTypingPresence: Boolean get() = false

    /**
     * `true` only for a source whose AI-summary endpoint really exists (Discourse with the
     * `discourse-ai` plugin). The endpoint is not advertised by any site capability flag, so
     * this stays a per-connector claim: a site that lacks the plugin answers 403/404 and
     * [summarizeChannel] fails honestly — it never returns an empty summary as success.
     */
    val supportsAiSummary: Boolean get() = false

    /** Channels the current user follows, plus DM conversations. */
    suspend fun getChannels(): Result<List<ChatChannel>> =
        unsupported("chat channels")

    /** Browse public channels, optionally filtered by a search term. */
    suspend fun browseChannels(
        filter: String? = null,
        offset: Int = 0,
        limit: Int = 25,
    ): Result<List<ChatChannel>> = unsupported("chat channel browsing")

    /**
     * One message window. [direction] pages past/future from [targetMessageId];
     * [fetchFromLastRead] anchors the window at the server-side last-read position.
     */
    suspend fun getMessages(
        channelId: String,
        direction: ChatMessageDirection? = null,
        targetMessageId: String? = null,
        fetchFromLastRead: Boolean = false,
    ): Result<ChatMessagePage> = unsupported("chat message windows")

    /** Send a message, optionally into a thread and with staged upload ids. */
    suspend fun sendMessage(
        channelId: String,
        message: String,
        threadId: String? = null,
        uploadIds: List<String> = emptyList(),
    ): Result<String> = unsupported("sending chat messages")

    suspend fun editMessage(
        channelId: String,
        messageId: String,
        message: String,
        uploadIds: List<String> = emptyList(),
    ): Result<Unit> = unsupported("editing chat messages")

    suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit> =
        unsupported("deleting chat messages")

    suspend fun restoreMessage(channelId: String, messageId: String): Result<Unit> =
        unsupported("restoring chat messages")

    suspend fun react(
        channelId: String,
        messageId: String,
        emoji: String,
        action: ChatReactionAction = ChatReactionAction.Add,
    ): Result<Unit> = unsupported("chat message reactions")

    suspend fun getThreads(channelId: String): Result<List<ChatThread>> =
        unsupported("chat threads")

    /**
     * One window of a thread's replies
     * (`GET /chat/api/channels/{channelId}/threads/{threadId}/messages`).
     *
     * The thread window is separate from [getMessages]: the channel route has no thread filter,
     * so a thread view that reused it would show the main channel instead of the replies.
     */
    suspend fun getThreadMessages(
        channelId: String,
        threadId: String,
        direction: ChatMessageDirection? = null,
        targetMessageId: String? = null,
        fetchFromLastRead: Boolean = false,
    ): Result<ChatMessagePage> = unsupported("chat thread messages")

    /**
     * Mark one thread read up to its latest message
     * (`PUT /chat/api/channels/{channelId}/threads/{threadId}/read`).
     *
     * A failure is a real failure: callers surface the server's message instead of assuming the
     * badge cleared.
     */
    suspend fun markThreadRead(channelId: String, threadId: String): Result<Unit> =
        unsupported("chat thread read state")

    suspend fun getPins(channelId: String): Result<List<ChatPin>> =
        unsupported("pinned chat messages")

    suspend fun pin(channelId: String, messageId: String): Result<Unit> =
        unsupported("pinning chat messages")

    suspend fun unpin(channelId: String, messageId: String): Result<Unit> =
        unsupported("unpinning chat messages")

    suspend fun markPinsRead(channelId: String): Result<Unit> =
        unsupported("marking chat pins read")

    /** Server draft for [channelId] (and [threadId] when set); `null` when none exists. */
    suspend fun getDraft(channelId: String, threadId: String? = null): Result<ChatDraft?> =
        unsupported("chat drafts")

    suspend fun saveDraft(draft: ChatDraft): Result<Unit> =
        unsupported("chat drafts")

    suspend fun setNotificationLevel(
        channelId: String,
        level: ChatNotificationLevel,
    ): Result<Unit> = unsupported("chat notification settings")

    suspend fun search(
        query: String,
        channelId: String? = null,
        offset: Int = 0,
        limit: Int = 20,
    ): Result<ChatSearchPage> = unsupported("chat search")

    suspend fun getMembers(
        channelId: String,
        offset: Int = 0,
        limit: Int = 50,
        username: String? = null,
    ): Result<List<ChatMember>> = unsupported("chat channel members")

    suspend fun join(channelId: String): Result<Unit> = unsupported("joining chat channels")

    suspend fun leave(channelId: String): Result<Unit> = unsupported("leaving chat channels")

    /**
     * Add users to a channel (`POST /chat/api/channels/{channelId}/memberships`, form
     * `usernames`). Failures carry the server's validation text (DM participant cap, recipient
     * privacy setting) and are shown verbatim.
     */
    suspend fun addMembers(channelId: String, usernames: List<String>): Result<Unit> =
        unsupported("adding chat channel members")

    /**
     * Remove one member (`DELETE /chat/api/channels/{channelId}/memberships/{userId}`).
     *
     * The endpoint is permission-gated server-side by `can_remove_members`; the UI must only
     * offer it when the channel payload reported that flag as true.
     */
    suspend fun removeMember(channelId: String, userId: String): Result<Unit> =
        unsupported("removing chat channel members")

    /**
     * Rename a channel (`PUT /chat/api/channels/{channelId}`, body `{name}`).
     *
     * The reference offers this for group DMs (any participant) and for public channels
     * (moderators); the server enforces both, so the UI only needs [ChatChannel.isGroupDm] to
     * decide whether to show the action.
     */
    suspend fun renameChannel(channelId: String, name: String): Result<Unit> =
        unsupported("renaming chat channels")

    /**
     * Create a direct-message channel (`POST /chat/api/direct-message-channels`).
     *
     * The server turns this into a group DM when [usernames] has more than one entry or [name]
     * is non-blank; that is the reference client's only "create a group" path
     * (`CFluxDo/lib/services/discourse/_chat.dart:36-63`, `lib/pages/chat/new_chat_sheet.dart:24-40`).
     * Returns the created channel's id.
     */
    suspend fun createDirectMessageChannel(
        usernames: List<String>,
        name: String? = null,
    ): Result<String> = unsupported("creating direct-message channels")

    /**
     * Flag reasons the site offers (`GET /post_action_types.json`).
     *
     * Chat flags take a `flag_type_id` from this taxonomy; the per-message `available_flags`
     * name keys are used to filter the list for one message. The picker never invents an id.
     */
    suspend fun flagReasons(): Result<List<PostFlagReason>> =
        unsupported("chat flag reasons")

    suspend fun flag(
        channelId: String,
        messageId: String,
        flagTypeId: Int,
        message: String? = null,
    ): Result<Unit> = unsupported("flagging chat messages")

    /**
     * Bookmark one chat message (`POST /bookmarks.json`, form `bookmarkable_id` +
     * `bookmarkable_type=Chat::Message`). Returns the server bookmark id, which is persisted
     * locally by the connector so unbookmarking survives a restart.
     */
    suspend fun bookmarkMessage(channelId: String, messageId: String): Result<String> =
        unsupported("bookmarking chat messages")

    /**
     * Remove a chat-message bookmark (`DELETE /bookmarks/{id}.json`).
     *
     * [bookmarkId] is the id the message payload or a previous [bookmarkMessage] returned; when
     * it is `null` the connector must resolve the id from its local map or the server's bookmark
     * list and fail honestly if neither knows it — never delete a guessed id.
     */
    suspend fun unbookmarkMessage(
        channelId: String,
        messageId: String,
        bookmarkId: String? = null,
    ): Result<Unit> = unsupported("removing chat message bookmarks")

    /**
     * Stage one attachment for a chat message. The returned [ChatUpload.id] travels in
     * `sendMessage(..., uploadIds)` / `editMessage(..., uploadIds)`; the file is *not*
     * embedded as Markdown because chat renders uploads from the id list.
     *
     * [onProgress] carries measured byte counters only. A connector that cannot measure
     * them simply never calls it (the UI then stays honestly indeterminate).
     */
    suspend fun uploadAttachment(
        channelId: String,
        attachment: PostAttachment,
        onProgress: (UploadProgress) -> Unit = {},
    ): Result<ChatUpload> = unsupported("chat uploads")

    /** Mark the current user as typing/not typing in a channel (or thread). */
    suspend fun sendTyping(
        channelId: String,
        threadId: String? = null,
        typing: Boolean = true,
    ): Result<Unit> = unsupported("chat typing presence")

    /** Usernames the server currently reports as typing in this channel/thread. */
    suspend fun typingUsers(
        channelId: String,
        threadId: String? = null,
    ): Result<List<String>> = unsupported("chat typing presence")

    /**
     * Ask the server to summarise the last [sinceHours] hours of [channelId].
     *
     * [sinceHours] is part of the wire contract, not a UI preference: the plugin accepts only
     * 1/3/6/12/24/72/168 and rejects anything else, so a connector must validate before sending.
     * The call is slow (an LLM runs server-side) and rate-limited; callers show progress instead
     * of a dead button. An empty result is a failure, never a blank summary.
     */
    suspend fun summarizeChannel(
        channelId: String,
        sinceHours: Int,
    ): Result<String> = unsupported("chat AI summaries")

    private fun <T> unsupported(action: String): Result<T> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not support $action"),
    )
}

/**
 * Discourse private-message mailboxes. Messages are regular topics with
 * `archetype=private_message`, so the list returns the shared [Topic] model.
 */
interface PrivateMessageConnector : SourceConnector {
    /**
     * `true` only when a PM topic's recipient set can be read **and** changed through real
     * endpoints. The reader hides the participants sheet for every other source.
     */
    val supportsParticipantManagement: Boolean get() = false

    suspend fun list(
        folder: PrivateMessageFolder = PrivateMessageFolder.Inbox,
        page: Int = 0,
    ): Result<PagedResult<Topic>> = unsupported("private messages")

    /** Create a PM topic addressed to [targetRecipients] (usernames). */
    suspend fun compose(
        targetRecipients: List<String>,
        title: String,
        body: String,
        /** Stable Discourse draft key (`new_private_message_<ts>`), when the caller has one. */
        draftKey: String? = null,
    ): Result<PostResult> = unsupported("composing private messages")

    /** Move a PM topic to the archive ([archive] = true) or back to the inbox. */
    suspend fun archive(topicId: String, archive: Boolean): Result<Unit> =
        unsupported("archiving private messages")

    /**
     * Username the source considers the current account, or `null` when it exposes none.
     * Compose uses it only to reject a PM addressed to the sender; it never fills recipients.
     */
    suspend fun currentUsername(): Result<String?> = unsupported("private-message identity")

    /** Current recipient set (`details.allowed_users` plus the acting user). */
    suspend fun participants(topicId: String): Result<List<PmParticipant>> =
        unsupported("private-message participants")

    /** Invite [username] into an existing PM topic. */
    suspend fun addParticipant(topicId: String, username: String): Result<Unit> =
        unsupported("adding private-message participants")

    /** Remove [username] from a PM topic. */
    suspend fun removeParticipant(topicId: String, username: String): Result<Unit> =
        unsupported("removing private-message participants")

    private fun <T> unsupported(action: String): Result<T> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not support $action"),
    )
}
