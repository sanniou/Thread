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
    val memberActions: ChatMemberActionsStateV2 = ChatMemberActionsStateV2(),
    val threadDetail: ChatThreadDetailStateV2 = ChatThreadDetailStateV2(),
    val flagDialog: ChatFlagDialogStateV2 = ChatFlagDialogStateV2(),
    /** Message ids with a bookmark write in flight; the menu action is disabled meanwhile. */
    val bookmarkPendingIds: Set<String> = emptySet(),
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

/**
 * Thread detail overlay: the selected thread, its replies and the local read bookkeeping.
 *
 * The server has no thread-read read route: `GET /threads` returns no per-thread read flag, only
 * `PUT .../read` exists. [readIds] therefore records writes this session performed and never
 * claims a thread was read because it was opened without a successful `PUT`.
 */
@Immutable
data class ChatThreadDetailStateV2(
    val openThreadId: String? = null,
    val messages: List<ChatMessageV2> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val readIds: Set<String> = emptySet(),
    val readPendingId: String? = null,
    val readError: String? = null,
) {
    fun isRead(threadId: String): Boolean = threadId in readIds
}

/** Compose-flag sheet: the target, the server's reasons and the submit state. */
@Immutable
data class ChatFlagDialogStateV2(
    val messageId: String? = null,
    val reasons: List<ChatFlagReasonV2> = emptyList(),
    val loading: Boolean = false,
    val loadError: String? = null,
    val selectedReasonId: Int? = null,
    val note: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
) {
    val isOpen: Boolean get() = messageId != null
}

/** Add-member form and the remove confirmation inside the member sheet. */
@Immutable
data class ChatMemberActionsStateV2(
    val addOpen: Boolean = false,
    val addText: String = "",
    val adding: Boolean = false,
    val pendingRemoveId: String? = null,
    val removingId: String? = null,
    /** Group-DM rename form; the channel title is the only field the reference lets members set. */
    val renameOpen: Boolean = false,
    val renameText: String = "",
    val renaming: Boolean = false,
    val error: String? = null,
) {
    val addUsernames: List<String>
        get() = addText
            .split(',', '，', ';', '；', ' ', '\n')
            .map { it.trim().removePrefix("@") }
            .filter { it.isNotBlank() }
            .distinct()
}
