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
) {
    init {
        require(id.isNotBlank()) { "Chat message needs an id" }
        require(channelId.isNotBlank()) { "Chat message needs a channel id" }
    }

    val canEdit: Boolean get() = own && !pending && !deleted
    val canDelete: Boolean get() = own && !pending && !deleted
    val canRestore: Boolean get() = own && !pending && deleted
    val excerpt: String
        get() = body.replace(Regex("\\s+"), " ").trim().take(80)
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
    val sending: Boolean = false,
    val failed: ChatFailedSendV2? = null,
) {
    val canSend: Boolean get() = text.isNotBlank() && !sending
    val isEditing: Boolean get() = editingId != null
    val hasTarget: Boolean get() = threadId != null
}

/**
 * The one immutable state of a chat conversation.
 *
 * The message window is chronological. [canLoadPast]/[canLoadFuture] only ever
 * come from the server flags; no page is invented from a full-looking list.
 * [lastReadMessageId] is the server tracking value, and the marker is only shown
 * when that message is actually inside the loaded window.
 */
@Immutable
data class ChatConversationStateV2(
    val sourceId: String = "",
    val channelId: String = "",
    val sourceName: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Discourse,
    val phase: ChatConversationPhaseV2 = ChatConversationPhaseV2.Loading,
    val errorMessage: String? = null,
    val channel: ChatChannelHeaderV2? = null,
    val messages: List<ChatMessageV2> = emptyList(),
    val canLoadPast: Boolean = false,
    val canLoadFuture: Boolean = false,
    val loadingWindow: ChatWindowModeV2? = null,
    val lastReadMessageId: String? = null,
    val lastReadMarkerVisible: Boolean = false,
    val focusMessageId: String? = null,
    val composer: ChatComposerV2 = ChatComposerV2(),
    val notificationLevel: ChatNotificationLevelV2 = ChatNotificationLevelV2.Normal,
    val draftLoaded: Boolean = false,
    val draftRestored: Boolean = false,
    val threadPanelOpen: Boolean = false,
    val threads: List<ChatThreadV2> = emptyList(),
    val threadsLoading: Boolean = false,
    val threadsError: String? = null,
    val pinsOpen: Boolean = false,
    val pins: List<ChatPinV2> = emptyList(),
    val pinsLoading: Boolean = false,
    val pinsError: String? = null,
    val membersOpen: Boolean = false,
    val members: List<ChatMemberV2> = emptyList(),
    val membersLoading: Boolean = false,
    val membersError: String? = null,
    val membersQuery: String = "",
    val membersSearched: Boolean = false,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<ChatMessageV2> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchRan: Boolean = false,
    val confirmDeleteId: String? = null,
    val deleting: Boolean = false,
    val pendingSendSeq: Int = 0,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
) {
    init {
        require(pendingSendSeq >= 0) { "Pending send sequence must not be negative" }
    }

    val isInitialLoading: Boolean
        get() = phase == ChatConversationPhaseV2.Loading && messages.isEmpty()

    val isEmpty: Boolean
        get() = phase == ChatConversationPhaseV2.Ready && messages.isEmpty()

    val activeError: String?
        get() = errorMessage

    val lastReadIndex: Int
        get() = lastReadMessageId?.let { id ->
            messages.indexOfFirst { it.id == id }
        } ?: -1

    /** A marker before the very first row would be noise; require one row above. */
    val showsLastReadMarker: Boolean
        get() = lastReadMarkerVisible && lastReadIndex > 0

    val editingMessage: ChatMessageV2?
        get() = composer.editingId?.let(::message)

    val pendingDelete: ChatMessageV2?
        get() = confirmDeleteId?.let(::message)

    val canSend: Boolean
        get() = composer.canSend

    val isMuted: Boolean get() = notificationLevel.isMuted

    fun message(messageId: String): ChatMessageV2? =
        messages.firstOrNull { it.id == messageId }

    /** Empty-state reason; `null` while a window (or the initial skeleton) shows. */
    fun emptyReason(): ThreadEmptyReasonV2? = when {
        phase == ChatConversationPhaseV2.Error -> ThreadEmptyReasonV2.Error
        isEmpty -> ThreadEmptyReasonV2.NoContent
        else -> null
    }
}

/** Every conversation mutation flows through [ChatConversationReducerV2]. */
sealed interface ChatConversationEventV2 {
    data object Start : ChatConversationEventV2
    data object Retry : ChatConversationEventV2

    data class ChannelLoaded(val channel: ChatChannelHeaderV2?) : ChatConversationEventV2
    data class ChannelFailed(val message: String) : ChatConversationEventV2

    data class MessagesLoaded(
        val window: ChatMessageWindowV2,
        val mode: ChatWindowModeV2,
    ) : ChatConversationEventV2

    data class MessagesFailed(
        val message: String,
        val mode: ChatWindowModeV2,
    ) : ChatConversationEventV2

    data object LoadPast : ChatConversationEventV2
    data object LoadFuture : ChatConversationEventV2
    data object JumpToLastRead : ChatConversationEventV2
    data class JumpToMessage(val messageId: String) : ChatConversationEventV2

    data class ComposerChanged(val text: String) : ChatConversationEventV2
    data object ClearThreadTarget : ChatConversationEventV2
    data class StartEdit(val messageId: String) : ChatConversationEventV2
    data object CancelEdit : ChatConversationEventV2

    data object Send : ChatConversationEventV2
    data class SendSucceeded(
        val pendingId: String,
        val messageId: String,
    ) : ChatConversationEventV2

    data class SendFailed(val pendingId: String, val message: String) : ChatConversationEventV2
    data object RetryFailedSend : ChatConversationEventV2
    data object DiscardFailedSend : ChatConversationEventV2

    data class EditSucceeded(val messageId: String) : ChatConversationEventV2
    data class EditFailed(val message: String) : ChatConversationEventV2

    data class DraftLoaded(val snapshot: ChatDraftSnapshotV2?) : ChatConversationEventV2
    data class ThreadDraftLoaded(
        val threadId: String,
        val snapshot: ChatDraftSnapshotV2?,
    ) : ChatConversationEventV2

    data class DraftFailed(val message: String) : ChatConversationEventV2

    data class SetNotificationLevel(val level: ChatNotificationLevelV2) : ChatConversationEventV2
    data class NotificationLevelFailed(
        val previous: ChatNotificationLevelV2,
        val message: String,
    ) : ChatConversationEventV2

    data object ToggleThreadPanel : ChatConversationEventV2
    data object ReloadThreads : ChatConversationEventV2
    data class ThreadsLoaded(val threads: List<ChatThreadV2>) : ChatConversationEventV2
    data class ThreadsFailed(val message: String) : ChatConversationEventV2
    data class ReplyInThread(val threadId: String, val title: String) : ChatConversationEventV2

    data object TogglePins : ChatConversationEventV2
    data object ReloadPins : ChatConversationEventV2
    data class PinsLoaded(val pins: List<ChatPinV2>) : ChatConversationEventV2
    data class PinsFailed(val message: String) : ChatConversationEventV2
    data class TogglePin(val messageId: String) : ChatConversationEventV2
    data class PinSettled(val messageId: String, val pinned: Boolean) : ChatConversationEventV2
    data class PinFailed(
        val messageId: String,
        val previous: Boolean,
        val message: String,
    ) : ChatConversationEventV2

    data object ToggleMembers : ChatConversationEventV2
    data class MembersQueryChanged(val value: String) : ChatConversationEventV2
    data object SubmitMembersQuery : ChatConversationEventV2
    data class MembersLoaded(val members: List<ChatMemberV2>) : ChatConversationEventV2
    data class MembersFailed(val message: String) : ChatConversationEventV2

    data object ToggleSearch : ChatConversationEventV2
    data object CloseSearch : ChatConversationEventV2
    data class SearchQueryChanged(val value: String) : ChatConversationEventV2
    data object SubmitSearch : ChatConversationEventV2
    data class SearchLoaded(val results: List<ChatMessageV2>) : ChatConversationEventV2
    data class SearchFailed(val message: String) : ChatConversationEventV2
    data class OpenSearchResult(val messageId: String) : ChatConversationEventV2

    data class ToggleReaction(
        val messageId: String,
        val emoji: String,
    ) : ChatConversationEventV2

    data class ReactionFailed(
        val messageId: String,
        val emoji: String,
        val wasReacted: Boolean,
        val message: String,
    ) : ChatConversationEventV2

    data class RequestDelete(val messageId: String) : ChatConversationEventV2
    data object CancelDelete : ChatConversationEventV2
    data object ConfirmDelete : ChatConversationEventV2
    data class Deleted(val messageId: String) : ChatConversationEventV2
    data class DeleteFailed(val message: String) : ChatConversationEventV2

    data class RestoreMessage(val messageId: String) : ChatConversationEventV2
    data class Restored(val messageId: String) : ChatConversationEventV2
    data class RestoreFailed(val message: String) : ChatConversationEventV2

    data class CopyMessage(val messageId: String) : ChatConversationEventV2
    data object Copied : ChatConversationEventV2
    data object DismissBanner : ChatConversationEventV2
}

/** One-shot side effects executed by [ChatConversationStoreV2]. */
sealed interface ChatConversationEffectV2 {
    data object LoadChannel : ChatConversationEffectV2
    data class LoadWindow(
        val direction: ChatMessageDirectionV2?,
        val targetMessageId: String?,
        val fetchFromLastRead: Boolean,
        val mode: ChatWindowModeV2,
    ) : ChatConversationEffectV2

    data class Send(
        val pendingId: String,
        val text: String,
        val threadId: String?,
    ) : ChatConversationEffectV2

    data class Edit(val messageId: String, val text: String) : ChatConversationEffectV2
    data class Delete(val messageId: String) : ChatConversationEffectV2
    data class Restore(val messageId: String) : ChatConversationEffectV2
    data class React(
        val messageId: String,
        val emoji: String,
        val action: ChatReactionActionV2,
    ) : ChatConversationEffectV2

    data object LoadThreads : ChatConversationEffectV2
    data object LoadPins : ChatConversationEffectV2
    data object MarkPinsRead : ChatConversationEffectV2
    data class Pin(val messageId: String) : ChatConversationEffectV2
    data class Unpin(val messageId: String) : ChatConversationEffectV2

    data object LoadDraft : ChatConversationEffectV2
    data class LoadThreadDraft(val threadId: String) : ChatConversationEffectV2

    /** Debounced by the store: it saves the current composer, not a payload captured earlier. */
    data object ScheduleDraftSave : ChatConversationEffectV2
    data class ClearThreadDraft(val threadId: String) : ChatConversationEffectV2

    data class SetNotificationLevel(
        val level: ChatNotificationLevelV2,
        val previous: ChatNotificationLevelV2,
    ) : ChatConversationEffectV2

    data class Search(val query: String) : ChatConversationEffectV2
    data class LoadMembers(val query: String?) : ChatConversationEffectV2
    data class CopyText(val text: String) : ChatConversationEffectV2
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ChatConversationReductionV2(
    val state: ChatConversationStateV2,
    val effects: List<ChatConversationEffectV2> = emptyList(),
)
