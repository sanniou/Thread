package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable


/** Message paging direction, mirroring `ChatMessageDirection` without the domain enum. */
enum class ChatMessageDirectionV2 { Past, Future }

/** Reaction intent, mirroring `ChatReactionAction` without the domain enum. */
enum class ChatReactionActionV2 { Add, Remove }

/** Which read produced a window; the reducer uses it to merge or replace. */
enum class ChatWindowModeV2 { Initial, Past, Future, Jump }

enum class ChatConversationPhaseV2 { Loading, Ready, Error }

/** Per-channel notification setting as the header offers it. */
enum class ChatNotificationLevelV2(val label: String) {
    Normal("正常"),
    Mention("仅提及"),
    Always("始终"),
    Muted("静音"),
    ;

    val isMuted: Boolean get() = this == Muted
}

/** One aggregated emoji reaction. */
@Immutable
data class ChatReactionV2(
    val emoji: String,
    val count: Int = 0,
    val reacted: Boolean = false,
) {
    init {
        require(emoji.isNotBlank()) { "Reaction needs an emoji" }
        require(count >= 0) { "Reaction count must not be negative" }
    }
}

/**
 * One rendered chat message. [own] is decided by the adapter from the current
 * account identity; [pending] is a local optimistic row whose server id is not
 * known yet, so it can never be edited/deleted before the send settles.
 */
@Immutable
data class ChatMessageV2(
    val id: String,
    val channelId: String,
    val authorId: String = "",
    val authorName: String = "",
    val body: String = "",
    val timeLabel: String = "",
    val createdAtMs: Long = 0L,
    val own: Boolean = false,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val pending: Boolean = false,
    val reactions: List<ChatReactionV2> = emptyList(),
    val threadId: String? = null,
    val replyToId: String? = null,
    val pinned: Boolean = false,
    /** Server upload ids attached to this message (`chat` renders uploads from ids). */
    val uploadIds: List<String> = emptyList(),
    /** The server payload's `bookmark` state. `bookmarked` may be true without a known id. */
    val bookmarked: Boolean = false,
    val bookmarkId: String? = null,
    /** Server `available_flags` name keys; empty means the server denies flagging. */
    val availableFlagKeys: List<String> = emptyList(),
    /** Set after a successful submit so the same message cannot be flagged twice in-session. */
    val flagged: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "Chat message needs an id" }
        require(channelId.isNotBlank()) { "Chat message needs a channel id" }
    }

    val canEdit: Boolean get() = own && !pending && !deleted
    val canDelete: Boolean get() = own && !pending && !deleted
    val canRestore: Boolean get() = own && !pending && deleted
    /** The server's own flag permission for this message, never inferred from the author. */
    val canFlag: Boolean
        get() = availableFlagKeys.isNotEmpty() && !own && !pending && !deleted && !flagged
    val excerpt: String
        get() = body.replace(Regex("\\s+"), " ").trim().take(80)
    val attachmentLabel: String?
        get() = uploadIds.takeIf { it.isNotEmpty() }?.let { "附件 ×${it.size}" }
}

/**
 * One attachment inside the composer.
 *
 * [uploadId] is the server id `sendMessage`/`editMessage` carry; until it exists the
 * attachment is not sendable. [progressFraction] is `null` when the transport cannot
 * measure bytes — the chip then shows an honest indeterminate spinner, never a fake
 * percentage. [existing] marks an upload already attached to the message being edited,
 * so starting an edit can preserve it without re-uploading.
 */
@Immutable
data class ChatPendingAttachmentV2(
    val localId: String,
    val fileName: String,
    val sizeBytes: Long = 0,
    val uploadId: String? = null,
    val progressFraction: Float? = null,
    val uploading: Boolean = false,
    val failed: String? = null,
    val existing: Boolean = false,
) {
    init {
        require(localId.isNotBlank()) { "Attachment needs a local id" }
        require(fileName.isNotBlank()) { "Attachment needs a file name" }
    }

    val ready: Boolean get() = uploadId != null

    val sizeLabel: String
        get() = when {
            sizeBytes <= 0 -> ""
            sizeBytes < 1024 -> "$sizeBytes B"
            sizeBytes < 1024 * 1024 -> "${sizeBytes / 1024} KB"
            else -> "${sizeBytes / (1024 * 1024)} MB"
        }
}

/** One staged upload returned by the chat upload capability. */
@Immutable
data class ChatUploadV2(
    val id: String,
    val url: String,
    val fileName: String = "",
) {
    init {
        require(id.isNotBlank()) { "Chat upload needs an id" }
    }
}

/** One reply chain inside a channel plus its last-reply metadata. */
@Immutable
data class ChatThreadV2(
    val id: String,
    val channelId: String,
    val title: String,
    val replyCount: Int = 0,
    val lastReplyLabel: String = "",
    val originalMessageId: String? = null,
    val participants: List<String> = emptyList(),
) {
    init {
        require(id.isNotBlank()) { "Chat thread needs an id" }
        require(channelId.isNotBlank()) { "Chat thread needs a channel id" }
    }

    val metaLabel: String
        get() = listOf(
            if (replyCount > 0) "$replyCount 条回复" else "还没有回复",
            lastReplyLabel,
            participants.take(3).joinToString("、"),
        ).filter { it.isNotBlank() }.joinToString(" · ")
}

/** One pinned message with its pin metadata. */
@Immutable
data class ChatPinV2(
    val message: ChatMessageV2,
    val pinnedBy: String? = null,
    val pinnedAtLabel: String = "",
    val excerpt: String = "",
) {
    val metaLabel: String
        get() = listOf(
            pinnedBy?.let { "由 $it 置顶" }.orEmpty(),
            pinnedAtLabel,
        ).filter { it.isNotBlank() }.joinToString(" · ")
}

/**
 * One flag reason for a chat message.
 *
 * [nameKey] is matched against the message's `available_flags`; [label] is what the sheet shows.
 * The id comes from `/post_action_types.json` and is never fabricated.
 */
@Immutable
data class ChatFlagReasonV2(
    val id: Int,
    val nameKey: String,
    val label: String,
    val requireMessage: Boolean = false,
) {
    init {
        require(id > 0) { "Flag reason needs a server id" }
        require(label.isNotBlank()) { "Flag reason needs a label" }
    }
}

/** One channel member row. */
@Immutable
data class ChatMemberV2(
    val userId: String = "",
    val username: String,
    val name: String? = null,
    val following: Boolean = false,
    val muted: Boolean = false,
) {
    init {
        require(username.isNotBlank()) { "Chat member needs a username" }
    }

    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: username
}

/** Channel metadata shown in the conversation header. */
@Immutable
data class ChatChannelHeaderV2(
    val id: String,
    val title: String,
    val description: String = "",
    val membersCount: Int? = null,
    val muted: Boolean = false,
    val direct: Boolean = false,
    val accent: ThreadSourceV2 = ThreadSourceV2.Discourse,
    val sourceName: String = "",
    /**
     * Server `meta.can_remove_members`. `null` means the payload reported no permission flag at
     * all; the member sheet then hides removal (and says why in a comment) instead of guessing.
     */
    val canRemoveMembers: Boolean? = null,
    /**
     * A direct message with more than two participants (`chatable.group`). The reference only
     * offers channel rename on group DMs, so the members sheet gates the form on this.
     */
    val isGroupDm: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "Chat channel header needs an id" }
        require(title.isNotBlank()) { "Chat channel header needs a title" }
    }

    val metaLabel: String
        get() = listOf(
            sourceName,
            membersCount?.let { "$it 位成员" }.orEmpty(),
            if (direct) "私信会话" else "",
        ).filter { it.isNotBlank() }.joinToString(" · ")
}

/** One message window plus the server's own paging flags. */
@Immutable
data class ChatMessageWindowV2(
    val messages: List<ChatMessageV2> = emptyList(),
    val canLoadPast: Boolean = false,
    val canLoadFuture: Boolean = false,
    val lastReadMessageId: String? = null,
)

/** Draft value carried by the server composer endpoints. */
@Immutable
data class ChatDraftSnapshotV2(
    val message: String = "",
    val replyToMessageId: String? = null,
    val threadId: String? = null,
    val uploadIds: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = message.isBlank() && uploadIds.isEmpty()
}

/**
 * A send that failed; the text and its thread target are kept for retry.
 *
 * `ChatConnector.sendMessage` has no reply-target parameter, so the composer
 * never offers one: a "replying to" chip that the connector cannot send would be
 * a false claim. Messages still show the server's real `inReplyToId` when set.
 */
@Immutable
data class ChatFailedSendV2(
    val text: String,
    val threadId: String? = null,
    val threadTitle: String? = null,
    /** Already-uploaded ids kept with the retry so a failed send never loses its file. */
    val uploadIds: List<String> = emptyList(),
)

/**
 * Composer state. Edit mode reuses [text]; [editBackup] restores whatever the
 * user had typed before starting the edit, so cancelling never loses a draft.
 */
@Immutable
data class ChatComposerV2(
    val text: String = "",
    val threadId: String? = null,
    val threadTitle: String? = null,
    val editingId: String? = null,
    val editBackup: String = "",
    /** Attachments the composer held before the edit started; restored on cancel. */
    val editBackupAttachments: List<ChatPendingAttachmentV2> = emptyList(),
    val sending: Boolean = false,
    val failed: ChatFailedSendV2? = null,
    val attachments: List<ChatPendingAttachmentV2> = emptyList(),
) {
    /** True while any staged file is still uploading or failed. */
    val uploadingAttachments: Boolean
        get() = attachments.any { it.uploading || it.failed != null }

    /** Every attachment must have a server id; an upload in flight is never sendable. */
    val attachmentsReady: Boolean get() = attachments.all { it.ready }

    val canSend: Boolean
        get() = (text.isNotBlank() || attachments.isNotEmpty()) &&
            attachmentsReady &&
            !uploadingAttachments &&
            !sending

    val uploadIds: List<String> get() = attachments.mapNotNull { it.uploadId }

    val isEditing: Boolean get() = editingId != null
    val hasTarget: Boolean get() = threadId != null
}

