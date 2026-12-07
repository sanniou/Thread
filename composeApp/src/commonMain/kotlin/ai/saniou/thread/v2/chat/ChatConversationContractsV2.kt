package ai.saniou.thread.v2.chat

import androidx.compose.runtime.Immutable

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

    /** Open the real thread view; loading the replies and marking the thread read are separate. */
    data class OpenThread(val threadId: String) : ChatConversationEventV2
    data object CloseThread : ChatConversationEventV2
    data class ThreadMessagesLoaded(
        val threadId: String,
        val window: ChatMessageWindowV2,
    ) : ChatConversationEventV2
    data class ThreadMessagesFailed(val threadId: String, val message: String) :
        ChatConversationEventV2

    data class MarkThreadRead(val threadId: String) : ChatConversationEventV2
    data class ThreadReadSettled(val threadId: String) : ChatConversationEventV2
    data class ThreadReadFailed(val threadId: String, val message: String) :
        ChatConversationEventV2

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

    data object ToggleAddMembers : ChatConversationEventV2
    data class AddMembersTextChanged(val value: String) : ChatConversationEventV2
    data object SubmitAddMembers : ChatConversationEventV2
    data class MembersAdded(val usernames: List<String>) : ChatConversationEventV2
    data class MembersAddFailed(val message: String) : ChatConversationEventV2
    data class RequestRemoveMember(val userId: String) : ChatConversationEventV2
    data object CancelRemoveMember : ChatConversationEventV2
    data object ConfirmRemoveMember : ChatConversationEventV2
    data class MemberRemoved(val userId: String) : ChatConversationEventV2
    data class MemberRemoveFailed(val message: String) : ChatConversationEventV2

    /** Group-DM rename (`PUT /chat/api/channels/{id}`); only offered for a group DM. */
    data object ToggleRename : ChatConversationEventV2
    data class RenameTextChanged(val value: String) : ChatConversationEventV2
    data object SubmitRename : ChatConversationEventV2
    data class RenameSettled(val name: String) : ChatConversationEventV2
    data class RenameFailed(val message: String) : ChatConversationEventV2

    data class OpenFlag(val messageId: String) : ChatConversationEventV2
    data object CloseFlag : ChatConversationEventV2
    data class FlagReasonSelected(val id: Int) : ChatConversationEventV2
    data class FlagNoteChanged(val value: String) : ChatConversationEventV2
    data object SubmitFlag : ChatConversationEventV2
    data class FlagReasonsLoaded(val reasons: List<ChatFlagReasonV2>) : ChatConversationEventV2
    data class FlagReasonsFailed(val message: String) : ChatConversationEventV2
    data class FlagSettled(val messageId: String) : ChatConversationEventV2
    data class FlagFailed(val messageId: String, val message: String) : ChatConversationEventV2

    data class ToggleBookmark(val messageId: String) : ChatConversationEventV2
    data class BookmarkSettled(
        val messageId: String,
        val bookmarkId: String?,
    ) : ChatConversationEventV2

    data class BookmarkFailed(val messageId: String, val message: String) :
        ChatConversationEventV2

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

    /** The clipboard accepted the text; the store emits it only after the port says so. */
    data object Copied : ChatConversationEventV2

    /** The clipboard did not take the text; [message] is the platform's own reason. */
    data class CopyFailed(val message: String? = null) : ChatConversationEventV2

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
    data class LoadThreadMessages(val threadId: String) : ChatConversationEffectV2
    data class MarkThreadRead(val threadId: String) : ChatConversationEffectV2
    data class AddMembers(val usernames: List<String>) : ChatConversationEffectV2
    data class RemoveMember(val userId: String) : ChatConversationEffectV2
    data class RenameChannel(val name: String) : ChatConversationEffectV2

    data object LoadFlagReasons : ChatConversationEffectV2
    data class Flag(
        val messageId: String,
        val flagTypeId: Int,
        val note: String?,
    ) : ChatConversationEffectV2

    data class Bookmark(val messageId: String) : ChatConversationEffectV2
    data class Unbookmark(val messageId: String, val bookmarkId: String?) :
        ChatConversationEffectV2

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
