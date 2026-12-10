package ai.saniou.thread.feature.compose

import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [ComposeReducer]. */
sealed interface ComposeEvent {
    data class SourcesLoaded(
        val sources: List<ComposeSource>,
        val preferredSourceId: String? = null,
        val preferredChannelId: String? = null,
    ) : ComposeEvent

    data class SourcesFailed(val message: String) : ComposeEvent

    data class SelectSource(val sourceId: String) : ComposeEvent

    data class ChannelsLoaded(
        val sourceId: String,
        val groups: List<ComposeChannelGroup>,
    ) : ComposeEvent

    data class ChannelsFailed(val sourceId: String, val message: String) : ComposeEvent

    data class SelectChannel(val channelId: String) : ComposeEvent

    data object RefreshChannels : ComposeEvent

    data class TitleChanged(val title: String) : ComposeEvent

    data class BodyChanged(val body: String) : ComposeEvent

    /** Per-post watermark toggle; the reducer refuses it for a source without the field. */
    data class WaterChanged(val water: Boolean) : ComposeEvent

    /** 原图: upload the original instead of a re-compressed copy. */
    data class OriginalChanged(val original: Boolean) : ComposeEvent

    /** Optional anonymous display name (`name_show` / NMB `name`). */
    data class AuthorChanged(val name: String) : ComposeEvent

    /** Full-height editor without losing the buffer. */
    data object ToggleFullscreen : ComposeEvent

    /** The one-time risk notice was accepted for this composer session. */
    data object WarningConfirmed : ComposeEvent

    data object WarningDismissed : ComposeEvent

    /** Library read from the local phrase store on open. */
    data class PhrasesLoaded(val library: ComposerPhraseLibrary) : ComposeEvent

    /** A local phrase edit; the store persists it and the grid re-renders immediately. */
    data class PhrasesChanged(val library: ComposerPhraseLibrary) : ComposeEvent

    /** `@` token changed in the field; the store debounces one real user search. */
    data class PeopleQueryChanged(val query: String) : ComposeEvent

    data class PeopleLoaded(
        val query: String,
        val people: List<ComposerPerson>,
        val failure: String? = null,
    ) : ComposeEvent

    /** `#` token changed in the field. */
    data class TagQueryChanged(val query: String) : ComposeEvent

    data class TagSuggestionsLoaded(
        val query: String,
        val tags: List<String>,
        val failure: String? = null,
    ) : ComposeEvent

    data object OpenDraftList : ComposeEvent

    data object CloseDraftList : ComposeEvent

    data class DraftListLoaded(val records: List<ComposeDraftRecord>) : ComposeEvent

    data class DraftListFailed(val message: String) : ComposeEvent

    /** Resume one stored draft into this form (source/channel switch included when known). */
    data class DraftRestored(val record: ComposeDraftRecord) : ComposeEvent

    /** Delete one stored draft from the manager. */
    data class DraftDeleted(val sourceId: String, val channelId: String) : ComposeEvent

    /** Rendered preview toggle; never mutates the draft text, attachment or poll. */
    data object TogglePreview : ComposeEvent

    /** Adds an empty poll or removes the poll entirely. */
    data object TogglePoll : ComposeEvent

    data class PollQuestionChanged(val question: String) : ComposeEvent

    data class PollOptionChanged(val index: Int, val text: String) : ComposeEvent

    data object PollOptionAdded : ComposeEvent

    data class PollOptionRemoved(val index: Int) : ComposeEvent

    data class PollMultipleChoiceChanged(val multiple: Boolean) : ComposeEvent

    /** Days until close; null keeps the poll open indefinitely. */
    data class PollDurationChanged(val days: Int?) : ComposeEvent

    /** Minimum choices; ignored by the reducer unless the poll is multiple-choice. */
    data class PollMinChanged(val min: Int?) : ComposeEvent

    data class PollMaxChanged(val max: Int?) : ComposeEvent

    data class PollChartChanged(val chartType: PollChartType) : ComposeEvent

    /** A stored draft for the current source/channel; only applied while the form is blank. */
    data class DraftLoaded(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraft,
        /** Server-backed drafts say so in the restore prompt; local-only keeps null/Local. */
        val origin: ComposeDraftOrigin? = null,
    ) : ComposeEvent

    /** Explicit restore of [ComposeState.pendingDraft]. */
    data object DraftRestoreAccepted : ComposeEvent

    /** Explicit discard: drops the prompt and deletes the stored copy. */
    data object DraftRestoreDeclined : ComposeEvent

    data object DraftSaveStarted : ComposeEvent

    data object DraftSaved : ComposeEvent

    data class DraftSaveFailed(val message: String) : ComposeEvent

    /** The server advanced the draft sequence (HTTP 409); nothing is overwritten yet. */
    data class DraftConflictDetected(val conflict: ComposeDraftConflict) : ComposeEvent

    /** 保留本地: force-save the local text over the server draft. */
    data object DraftConflictKeepLocal : ComposeEvent

    /** 用服务器: adopt the server text, keeping client-only attachments/poll. */
    data object DraftConflictUseServer : ComposeEvent

    /** 合并: take the server side of fields the local edit did not change, then force-save. */
    data object DraftConflictMerge : ComposeEvent

    /** 取消: keep the local text and stop retrying until the next edit. */
    data object DraftConflictDismissed : ComposeEvent

    /** Explicit "清除草稿": clears the form and deletes the persisted copy. */
    data object ClearDraft : ComposeEvent

    data object PickAttachment : ComposeEvent

    /** Audio/video picker; only offered where the source accepts media. */
    data object PickMedia : ComposeEvent

    data class AttachmentPicked(val attachment: PostAttachment) : ComposeEvent

    /** Removes the chip at [index]; a removed failed file unblocks submit again. */
    data class AttachmentRemoved(val index: Int) : ComposeEvent

    /** Clears the sticky failure on one chip so the next submit re-attempts the post. */
    data class AttachmentRetried(val index: Int) : ComposeEvent

    data object AttachmentNoticeDismissed : ComposeEvent

    data class AttachmentPickFailed(val message: String) : ComposeEvent

    data object Submit : ComposeEvent

    /** Real upload byte progress; ignored when it belongs to an older submit attempt. */
    data class AttachmentUploadProgress(
        val attemptId: Long,
        val uploadedBytes: Long,
        val totalBytes: Long,
    ) : ComposeEvent

    /** [attemptId] 0 is a legacy/test event and applies to the current attempt. */
    data class SubmitSucceeded(
        val result: ComposeResult,
        val attemptId: Long = 0,
    ) : ComposeEvent

    data class SubmitFailed(
        val message: String,
        val attemptId: Long = 0,
    ) : ComposeEvent

    /**
     * Pre-send mention validation rejected the draft.
     *
     * Kept separate from [SubmitFailed] because nothing was sent: the text stays, no
     * attachment is blamed, and the message names the unknown handles.
     */
    data class MentionsRejected(
        val attemptId: Long,
        val names: List<String>,
    ) : ComposeEvent

    /** Back/cancel intent: asks for confirmation when there is unsaved input. */
    data object CancelRequested : ComposeEvent

    data object DiscardConfirmed : ComposeEvent

    data object DiscardDismissed : ComposeEvent

    /** Retry the failed read: sources when the catalog is empty, channels otherwise. */
    data object Retry : ComposeEvent
}

/** One-shot side effects executed by [ComposeStore]; the reducer stays pure. */
sealed interface ComposeEffect {
    data object LoadSources : ComposeEffect

    data class LoadChannels(val sourceId: String) : ComposeEffect

    data class RefreshChannels(val sourceId: String) : ComposeEffect

    data class Submit(
        val sourceId: String,
        val channelId: String,
        val title: String,
        val body: String,
        /** Ordered files; an empty list means a text-only post. */
        val attachments: List<PostAttachment> = emptyList(),
        val poll: PostPollDraft? = null,
        /** Per-post watermark; forwarded to `PostDraft.water`. */
        val water: Boolean = false,
        /** Per-post 原图; forwarded to `PostDraft.original` (Tieba `saveOrigin`). */
        val original: Boolean = false,
        /** Anonymous display name; blank means the signed-in account. */
        val authorName: String = "",
    ) : ComposeEffect

    /** Force-save after 保留本地 / 合并; [remoteSequence] is the sequence seen in the conflict. */
    data class SaveDraftForced(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraft,
        val remoteSequence: Int,
    ) : ComposeEffect

    /** Write the adopted server text locally and advance the sequence; no server write. */
    data class AdoptRemoteDraft(
        val sourceId: String,
        val channelId: String,
        val remote: ComposeDraft,
        val remoteSequence: Int,
    ) : ComposeEffect

    /** Debounced by the store (800 ms); an empty payload discards the stored copy. */
    data class PersistDraft(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraft,
    ) : ComposeEffect

    data class DiscardDraft(
        val sourceId: String,
        val channelId: String,
    ) : ComposeEffect

    data object PickAttachment : ComposeEffect

    /** Audio/video picker; the same list, with the media marker on the wire. */
    data object PickMedia : ComposeEffect

    data object LoadPhrases : ComposeEffect

    data class SavePhrases(val library: ComposerPhraseLibrary) : ComposeEffect

    data class SearchPeople(val sourceId: String, val query: String) : ComposeEffect

    data class SearchTags(val sourceId: String, val query: String) : ComposeEffect

    data object LoadDraftList : ComposeEffect

    data class DeleteDraftRecord(val sourceId: String, val channelId: String) : ComposeEffect

    /** Success: the host opens the created topic (or goes back when [result] has no id). */
    data class Finished(val result: ComposeResult) : ComposeEffect

    /** Cancel/discard: the host pops the Compose route. */
    data object Cancelled : ComposeEffect
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ComposeReduction(
    val state: ComposeState,
    val effects: List<ComposeEffect> = emptyList(),
)

