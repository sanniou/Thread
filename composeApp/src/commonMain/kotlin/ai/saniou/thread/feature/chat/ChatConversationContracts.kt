package ai.saniou.thread.feature.chat

import androidx.compose.runtime.Immutable

/** Every conversation mutation flows through [ChatConversationReducer]. */
sealed interface ChatConversationEvent {
    data object Start : ChatConversationEvent
    data object Retry : ChatConversationEvent

    data class ChannelLoaded(val channel: ChatChannelHeader?) : ChatConversationEvent
    data class ChannelFailed(val message: String) : ChatConversationEvent

    data class MessagesLoaded(
        val window: ChatMessageWindow,
        val mode: ChatWindowMode,
    ) : ChatConversationEvent

    data class MessagesFailed(
        val message: String,
        val mode: ChatWindowMode,
    ) : ChatConversationEvent

    data object LoadPast : ChatConversationEvent
    data object LoadFuture : ChatConversationEvent
    data object JumpToLastRead : ChatConversationEvent
    data class JumpToMessage(val messageId: String) : ChatConversationEvent

    data class ComposerChanged(val text: String) : ChatConversationEvent
    data object ClearThreadTarget : ChatConversationEvent

    /** Ask the host to open the platform picker; the picked file arrives as [AttachmentChosen]. */
    data object PickAttachment : ChatConversationEvent
    data class AttachmentChosen(
        val localId: String,
        val fileName: String,
        val sizeBytes: Long,
    ) : ChatConversationEvent
    data class AttachmentUploadProgress(
        val localId: String,
        val fraction: Float?,
    ) : ChatConversationEvent
    data class AttachmentUploaded(
        val localId: String,
        val upload: ChatUpload,
    ) : ChatConversationEvent
    data class AttachmentUploadFailed(
        val localId: String,
        val message: String,
    ) : ChatConversationEvent
    data class RemoveAttachment(val localId: String) : ChatConversationEvent
    data class AttachmentPickFailed(val message: String) : ChatConversationEvent

    data class TypingUsersLoaded(val usernames: List<String>) : ChatConversationEvent
    data class StartEdit(val messageId: String) : ChatConversationEvent
    data object CancelEdit : ChatConversationEvent

    data object Send : ChatConversationEvent
    data class SendSucceeded(
        val pendingId: String,
        val messageId: String,
    ) : ChatConversationEvent

    data class SendFailed(val pendingId: String, val message: String) : ChatConversationEvent
    data object RetryFailedSend : ChatConversationEvent
    data object DiscardFailedSend : ChatConversationEvent

    data class EditSucceeded(val messageId: String) : ChatConversationEvent
    data class EditFailed(val message: String) : ChatConversationEvent

    data class DraftLoaded(val snapshot: ChatDraftSnapshot?) : ChatConversationEvent
    data class ThreadDraftLoaded(
        val threadId: String,
        val snapshot: ChatDraftSnapshot?,
    ) : ChatConversationEvent

    data class DraftFailed(val message: String) : ChatConversationEvent

    data class SetNotificationLevel(val level: ChatNotificationLevelV2) : ChatConversationEvent
    data class NotificationLevelFailed(
        val previous: ChatNotificationLevelV2,
        val message: String,
    ) : ChatConversationEvent

    data object ToggleThreadPanel : ChatConversationEvent
    data object ReloadThreads : ChatConversationEvent
    data class ThreadsLoaded(val threads: List<ChatThreadV2>) : ChatConversationEvent
    data class ThreadsFailed(val message: String) : ChatConversationEvent
    data class ReplyInThread(val threadId: String, val title: String) : ChatConversationEvent

    /** Open the real thread view; loading the replies and marking the thread read are separate. */
    data class OpenThread(val threadId: String) : ChatConversationEvent
    data object CloseThread : ChatConversationEvent
    data class ThreadMessagesLoaded(
        val threadId: String,
        val window: ChatMessageWindow,
    ) : ChatConversationEvent
    data class ThreadMessagesFailed(val threadId: String, val message: String) :
        ChatConversationEvent

    data class MarkThreadRead(val threadId: String) : ChatConversationEvent
    data class ThreadReadSettled(val threadId: String) : ChatConversationEvent
    data class ThreadReadFailed(val threadId: String, val message: String) :
        ChatConversationEvent

    data object TogglePins : ChatConversationEvent
    data object ReloadPins : ChatConversationEvent
    data class PinsLoaded(val pins: List<ChatPinV2>) : ChatConversationEvent
    data class PinsFailed(val message: String) : ChatConversationEvent
    data class TogglePin(val messageId: String) : ChatConversationEvent
    data class PinSettled(val messageId: String, val pinned: Boolean) : ChatConversationEvent
    data class PinFailed(
        val messageId: String,
        val previous: Boolean,
        val message: String,
    ) : ChatConversationEvent

    data object ToggleMembers : ChatConversationEvent
    data class MembersQueryChanged(val value: String) : ChatConversationEvent
    data object SubmitMembersQuery : ChatConversationEvent
    data class MembersLoaded(val members: List<ChatMemberV2>) : ChatConversationEvent
    data class MembersFailed(val message: String) : ChatConversationEvent

    data object ToggleAddMembers : ChatConversationEvent
    data class AddMembersTextChanged(val value: String) : ChatConversationEvent
    data object SubmitAddMembers : ChatConversationEvent
    data class MembersAdded(val usernames: List<String>) : ChatConversationEvent
    data class MembersAddFailed(val message: String) : ChatConversationEvent
    data class RequestRemoveMember(val userId: String) : ChatConversationEvent
    data object CancelRemoveMember : ChatConversationEvent
    data object ConfirmRemoveMember : ChatConversationEvent
    data class MemberRemoved(val userId: String) : ChatConversationEvent
    data class MemberRemoveFailed(val message: String) : ChatConversationEvent

    /** Group-DM rename (`PUT /chat/api/channels/{id}`); only offered for a group DM. */
    data object ToggleRename : ChatConversationEvent
    data class RenameTextChanged(val value: String) : ChatConversationEvent
    data object SubmitRename : ChatConversationEvent
    data class RenameSettled(val name: String) : ChatConversationEvent
    data class RenameFailed(val message: String) : ChatConversationEvent

    data class OpenFlag(val messageId: String) : ChatConversationEvent
    data object CloseFlag : ChatConversationEvent
    data class FlagReasonSelected(val id: Int) : ChatConversationEvent
    data class FlagNoteChanged(val value: String) : ChatConversationEvent
    data object SubmitFlag : ChatConversationEvent
    data class FlagReasonsLoaded(val reasons: List<ChatFlagReason>) : ChatConversationEvent
    data class FlagReasonsFailed(val message: String) : ChatConversationEvent
    data class FlagSettled(val messageId: String) : ChatConversationEvent
    data class FlagFailed(val messageId: String, val message: String) : ChatConversationEvent

    data class ToggleBookmark(val messageId: String) : ChatConversationEvent
    data class BookmarkSettled(
        val messageId: String,
        val bookmarkId: String?,
    ) : ChatConversationEvent

    data class BookmarkFailed(val messageId: String, val message: String) :
        ChatConversationEvent

    data object ToggleSearch : ChatConversationEvent
    data object CloseSearch : ChatConversationEvent
    data class SearchQueryChanged(val value: String) : ChatConversationEvent
    data object SubmitSearch : ChatConversationEvent
    data class SearchLoaded(val results: List<ChatMessageV2>) : ChatConversationEvent
    data class SearchFailed(val message: String) : ChatConversationEvent
    data class OpenSearchResult(val messageId: String) : ChatConversationEvent

    data class ToggleReaction(
        val messageId: String,
        val emoji: String,
    ) : ChatConversationEvent

    data class ReactionFailed(
        val messageId: String,
        val emoji: String,
        val wasReacted: Boolean,
        val message: String,
    ) : ChatConversationEvent

    data class RequestDelete(val messageId: String) : ChatConversationEvent
    data object CancelDelete : ChatConversationEvent
    data object ConfirmDelete : ChatConversationEvent
    data class Deleted(val messageId: String) : ChatConversationEvent
    data class DeleteFailed(val message: String) : ChatConversationEvent

    data class RestoreMessage(val messageId: String) : ChatConversationEvent
    data class Restored(val messageId: String) : ChatConversationEvent
    data class RestoreFailed(val message: String) : ChatConversationEvent

    data class CopyMessage(val messageId: String) : ChatConversationEvent

    /** The clipboard accepted the text; the store emits it only after the port says so. */
    data object Copied : ChatConversationEvent

    /** The clipboard did not take the text; [message] is the platform's own reason. */
    data class CopyFailed(val message: String? = null) : ChatConversationEvent

    /** Open/close the AI-summary sheet; closing keeps the last summary for this window. */
    data object ToggleSummary : ChatConversationEvent

    /** Pick another window. The previous summary belongs to the old window and is dropped. */
    data class SummarySinceChanged(val sinceHours: Int) : ChatConversationEvent

    /** Ask the server to summarise; ignored while a run is in flight. */
    data object GenerateSummary : ChatConversationEvent
    data class SummaryLoaded(val summary: String) : ChatConversationEvent
    data class SummaryFailed(val message: String) : ChatConversationEvent

    /** Copy the current summary to the clipboard (no-op when there is none). */
    data object CopySummary : ChatConversationEvent
    data object SummaryCopied : ChatConversationEvent
    data object DismissBanner : ChatConversationEvent
}

/** One-shot side effects executed by [ChatConversationStore]. */
sealed interface ChatConversationEffect {
    data object LoadChannel : ChatConversationEffect
    data class LoadWindow(
        val direction: ChatMessageDirectionV2?,
        val targetMessageId: String?,
        val fetchFromLastRead: Boolean,
        val mode: ChatWindowMode,
    ) : ChatConversationEffect

    data class Send(
        val pendingId: String,
        val text: String,
        val threadId: String?,
        val uploadIds: List<String> = emptyList(),
    ) : ChatConversationEffect

    data class Edit(
        val messageId: String,
        val text: String,
        val uploadIds: List<String> = emptyList(),
    ) : ChatConversationEffect

    data object PickAttachment : ChatConversationEffect
    data class UploadAttachment(
        val localId: String,
        val attachment: ai.saniou.thread.domain.model.forum.PostAttachment,
    ) : ChatConversationEffect
    data class SendTyping(val typing: Boolean) : ChatConversationEffect
    data class Delete(val messageId: String) : ChatConversationEffect
    data class Restore(val messageId: String) : ChatConversationEffect
    data class React(
        val messageId: String,
        val emoji: String,
        val action: ChatReactionActionV2,
    ) : ChatConversationEffect

    data object LoadThreads : ChatConversationEffect
    data class LoadThreadMessages(val threadId: String) : ChatConversationEffect
    data class MarkThreadRead(val threadId: String) : ChatConversationEffect
    data class AddMembers(val usernames: List<String>) : ChatConversationEffect
    data class RemoveMember(val userId: String) : ChatConversationEffect
    data class RenameChannel(val name: String) : ChatConversationEffect

    data object LoadFlagReasons : ChatConversationEffect
    data class Flag(
        val messageId: String,
        val flagTypeId: Int,
        val note: String?,
    ) : ChatConversationEffect

    data class Bookmark(val messageId: String) : ChatConversationEffect
    data class Unbookmark(val messageId: String, val bookmarkId: String?) :
        ChatConversationEffect

    data object LoadPins : ChatConversationEffect
    data object MarkPinsRead : ChatConversationEffect
    data class Pin(val messageId: String) : ChatConversationEffect
    data class Unpin(val messageId: String) : ChatConversationEffect

    data object LoadDraft : ChatConversationEffect
    data class LoadThreadDraft(val threadId: String) : ChatConversationEffect

    /** Debounced by the store: it saves the current composer, not a payload captured earlier. */
    data object ScheduleDraftSave : ChatConversationEffect
    data class ClearThreadDraft(val threadId: String) : ChatConversationEffect

    data class SetNotificationLevel(
        val level: ChatNotificationLevelV2,
        val previous: ChatNotificationLevelV2,
    ) : ChatConversationEffect

    data class Search(val query: String) : ChatConversationEffect
    data class LoadMembers(val query: String?) : ChatConversationEffect
    data class CopyText(
        val text: String,
        /** A summary copy reports its own banner instead of "已复制消息". */
        val fromSummary: Boolean = false,
    ) : ChatConversationEffect

    /** One summarisation request for the window the user selected. */
    data class SummarizeChannel(val sinceHours: Int) : ChatConversationEffect
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ChatConversationReduction(
    val state: ChatConversationState,
    val effects: List<ChatConversationEffect> = emptyList(),
)
