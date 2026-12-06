package ai.saniou.thread.domain.model.chat

import kotlin.time.Instant

/**
 * One chat channel or direct-message conversation.
 *
 * [isDirect] distinguishes DM conversations from public/category channels; sources that only
 * expose one kind simply leave it at the default. Unread/mention counters are the server's
 * authoritative tracking values, not a client-side count.
 */
data class ChatChannel(
    val id: String,
    val title: String,
    val slug: String? = null,
    val description: String? = null,
    val unreadCount: Int = 0,
    val mentionCount: Int = 0,
    val muted: Boolean = false,
    val starred: Boolean = false,
    val isDirect: Boolean = false,
    /**
     * A direct message with more than two participants (`chatable.group`). Group DMs are the
     * only chat surface the reference client lets a member rename
     * (`CFluxDo/lib/pages/chat/chat_channel_info_page.dart:347-357`).
     */
    val isGroupDm: Boolean = false,
    val lastMessageAt: Instant? = null,
    val membersCount: Int? = null,
    /**
     * Server's `meta.can_remove_members` for this channel, or `null` when the payload did not
     * report the permission at all. `null` is not `false`: the member sheet hides the remove
     * action for both, but only `null` means "this response carried no permission flag".
     */
    val canRemoveMembers: Boolean? = null,
)

/** One aggregated emoji reaction on a chat message. */
data class ChatMessageReaction(
    val emoji: String,
    val count: Int = 0,
    val reacted: Boolean = false,
)

/**
 * One chat message.
 *
 * [userId]/[username] are denormalised because message rows must render even when the source
 * omits the nested user object (deleted or system messages). [editedAt] is only set when the
 * server exposes an edit timestamp; [edited] covers sources that only send a flag.
 */
data class ChatMessage(
    val id: String,
    val channelId: String,
    val userId: String,
    val username: String,
    val name: String? = null,
    val avatar: String? = null,
    val message: String,
    val createdAt: Instant,
    val editedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val threadId: String? = null,
    val uploadIds: List<String> = emptyList(),
    val reactions: List<ChatMessageReaction> = emptyList(),
    val edited: Boolean = false,
    val inReplyToId: String? = null,
    val pinned: Boolean = false,
    /**
     * Server bookmark id (`bookmark.id` in the message payload). `null` when the server did not
     * send one; [bookmarked] can still be true when only the boolean was reported.
     */
    val bookmarkId: String? = null,
    /** True when the server payload says this message is bookmarked (`bookmark` present). */
    val bookmarked: Boolean = false,
    /**
     * The server's `available_flags` name keys for this message. Empty means the server says
     * the current user cannot flag it, so the UI must not offer the action.
     */
    val availableFlagKeys: List<String> = emptyList(),
    /** The current user's existing flag status (`user_flag_status`), `null` when unreported. */
    val userFlagStatus: Int? = null,
) {
    val isDeleted: Boolean get() = deletedAt != null

    /** Flagging is a server permission, never inferred from the author or role. */
    val canFlag: Boolean get() = availableFlagKeys.isNotEmpty() && (userFlagStatus ?: 0) <= 0
}

/**
 * One page of messages plus the paging flags the server returned for it.
 *
 * [canLoadMore] is the generic direction-agnostic flag; the directional flags keep the exact
 * `can_load_more_past` / `can_load_more_future` information for connectors that support both.
 */
data class ChatMessagePage(
    val messages: List<ChatMessage> = emptyList(),
    val canLoadMore: Boolean = false,
    val lastReadMessageId: String? = null,
    val canLoadMorePast: Boolean = false,
    val canLoadMoreFuture: Boolean = false,
)

/** Messages returned by a chat search, with the server's continuation flag. */
data class ChatSearchPage(
    val messages: List<ChatMessage> = emptyList(),
    val hasMore: Boolean = false,
)

/** One message thread (reply chain) inside a channel. */
data class ChatThread(
    val id: String,
    val channelId: String,
    val title: String? = null,
    val replyCount: Int = 0,
    val lastReplyAt: Instant? = null,
    val originalMessageId: String? = null,
    val participantUsernames: List<String> = emptyList(),
)

/** One pinned message together with its pin metadata. */
data class ChatPin(
    val message: ChatMessage,
    val pinnedAt: Instant? = null,
    val pinnedByUsername: String? = null,
    val excerpt: String? = null,
)

/**
 * Server-side composer draft.
 *
 * [message] is the raw markdown source (not cooked HTML); [uploadIds] and [replyToMessageId]
 * carry the staged composer state so a reopened channel restores the same reply target.
 */
data class ChatDraft(
    val channelId: String,
    val threadId: String? = null,
    val message: String = "",
    val uploadIds: List<String> = emptyList(),
    val replyToMessageId: String? = null,
    val editing: Boolean = false,
) {
    val isEmpty: Boolean get() = message.isBlank() && uploadIds.isEmpty()
}

/** One channel member row. */
data class ChatMember(
    val userId: String,
    val username: String,
    val name: String? = null,
    val avatar: String? = null,
    val following: Boolean = false,
    val muted: Boolean = false,
)

/** Paging direction for [ai.saniou.thread.domain.source.ChatConnector.getMessages]. */
enum class ChatMessageDirection(val wireValue: String) {
    Past("past"),
    Future("future"),
}

/** Add/remove action for a message reaction. */
enum class ChatReactionAction(val wireValue: String) {
    Add("add"),
    Remove("remove"),
}

/** Per-channel notification level. */
enum class ChatNotificationLevel(val wireValue: String) {
    Normal("normal"),
    Mention("mention"),
    Always("always"),
    Muted("never"),
    ;

    companion object {
        fun fromWire(value: String?): ChatNotificationLevel? = when (value) {
            null, "" -> null
            "muted" -> Muted
            else -> entries.firstOrNull { it.wireValue == value }
        }
    }
}

/** Private-message mailbox folder. */
enum class PrivateMessageFolder(val pathSegment: String) {
    Inbox("private-messages"),
    Sent("private-messages-sent"),
    Archive("private-messages-archive"),
}

/**
 * One chat attachment the server created from `POST /uploads.json`.
 *
 * [id] is the numeric upload id that `ChatConnector.sendMessage`/`editMessage` take in
 * `uploadIds`; [url] is the real (relative or absolute) asset URL. Chat uploads are sent as
 * ids, never as Markdown, so the short URL is only kept for display/diagnostics.
 */
data class ChatUpload(
    val id: String,
    val url: String,
    val shortUrl: String? = null,
    val fileName: String = "",
    val contentType: String? = null,
    val sizeBytes: Long = 0,
)

/**
 * One recipient of a private-message topic.
 *
 * [username] is the stable key the invite/remove endpoints take; [userId] and [name] are
 * display metadata the server may omit.
 */
data class PmParticipant(
    val userId: String = "",
    val username: String,
    val name: String? = null,
) {
    init {
        require(username.isNotBlank()) { "Private-message participant needs a username" }
    }

    val displayName: String get() = name?.takeIf(String::isNotBlank) ?: username
}
