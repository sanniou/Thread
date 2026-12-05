package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable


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
    /** Mirrors `ChatConnector.supportsAttachments`; false hides the picker for this source. */
    val attachmentsSupported: Boolean = false,
    /** Mirrors `ChatConnector.supportsTypingPresence`; false hides the typing line. */
    val typingPresenceSupported: Boolean = false,
    /** Real usernames the server reports as typing right now. */
    val typingUsers: List<String> = emptyList(),
    /** Mirrors `ChatConnector.supportsAiSummary`; false hides the whole AI-summary entry point. */
    val aiSummarySupported: Boolean = false,
    /** The summary sheet is an overlay like the thread/pin/member panels. */
    val summaryOpen: Boolean = false,
    /** One of the plugin's accepted windows; changing it invalidates [summaryText]. */
    val summarySinceHours: Int = DEFAULT_SUMMARY_SINCE_HOURS,
    /** A summarisation request is in flight; the generate button is disabled meanwhile. */
    val summaryRunning: Boolean = false,
    /** The server's summary text; `null` until one arrives for the current window. */
    val summaryText: String? = null,
    /** Server or transport message for the last failed attempt; `null` when the last run succeeded. */
    val summaryError: String? = null,
) {
    init {
        require(pendingSendSeq >= 0) { "Pending send sequence must not be negative" }
        require(summarySinceHours in CHAT_SUMMARY_SINCE_HOURS) {
            "Summary window must be one of ${CHAT_SUMMARY_SINCE_HOURS.sorted()}, was $summarySinceHours"
        }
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

    /** One honest typing line; empty when nobody is typing or the source has no presence. */
    val typingLabel: String?
        get() = typingUsers.takeIf { it.isNotEmpty() }?.let { users ->
            val names = users.take(3).joinToString("、")
            if (users.size > 3) "$names 等 ${users.size} 人正在输入…" else "$names 正在输入…"
        }

    val isMuted: Boolean get() = notificationLevel.isMuted

    /** The generate button is usable only with a real plugin and no run in flight. */
    val canGenerateSummary: Boolean
        get() = aiSummarySupported && !summaryRunning

    /** A summary body exists for the currently selected window. */
    val hasSummary: Boolean get() = !summaryText.isNullOrBlank()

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

    /** Ask the host to open the platform picker; the picked file arrives as [AttachmentChosen]. */
    data object PickAttachment : ChatConversationEventV2
    data class AttachmentChosen(
        val localId: String,
        val fileName: String,
        val sizeBytes: Long,
    ) : ChatConversationEventV2
    data class AttachmentUploadProgress(
        val localId: String,
        val fraction: Float?,
    ) : ChatConversationEventV2
    data class AttachmentUploaded(
        val localId: String,
        val upload: ChatUploadV2,
    ) : ChatConversationEventV2
    data class AttachmentUploadFailed(
        val localId: String,
        val message: String,
    ) : ChatConversationEventV2
    data class RemoveAttachment(val localId: String) : ChatConversationEventV2
    data class AttachmentPickFailed(val message: String) : ChatConversationEventV2

    data class TypingUsersLoaded(val usernames: List<String>) : ChatConversationEventV2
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

    /** Open/close the AI-summary sheet; closing keeps the last summary for this window. */
    data object ToggleSummary : ChatConversationEventV2

    /** Pick another window. The previous summary belongs to the old window and is dropped. */
    data class SummarySinceChanged(val sinceHours: Int) : ChatConversationEventV2

    /** Ask the server to summarise; ignored while a run is in flight. */
    data object GenerateSummary : ChatConversationEventV2
    data class SummaryLoaded(val summary: String) : ChatConversationEventV2
    data class SummaryFailed(val message: String) : ChatConversationEventV2

    /** Copy the current summary to the clipboard (no-op when there is none). */
    data object CopySummary : ChatConversationEventV2
    data object SummaryCopied : ChatConversationEventV2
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
        val uploadIds: List<String> = emptyList(),
    ) : ChatConversationEffectV2

    data class Edit(
        val messageId: String,
        val text: String,
        val uploadIds: List<String> = emptyList(),
    ) : ChatConversationEffectV2

    data object PickAttachment : ChatConversationEffectV2
    data class UploadAttachment(
        val localId: String,
        val attachment: ai.saniou.thread.domain.model.forum.PostAttachment,
    ) : ChatConversationEffectV2
    data class SendTyping(val typing: Boolean) : ChatConversationEffectV2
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
    data class CopyText(
        val text: String,
        /** A summary copy reports its own banner instead of "已复制消息". */
        val fromSummary: Boolean = false,
    ) : ChatConversationEffectV2

    /** One summarisation request for the window the user selected. */
    data class SummarizeChannel(val sinceHours: Int) : ChatConversationEffectV2
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ChatConversationReductionV2(
    val state: ChatConversationStateV2,
    val effects: List<ChatConversationEffectV2> = emptyList(),
)
