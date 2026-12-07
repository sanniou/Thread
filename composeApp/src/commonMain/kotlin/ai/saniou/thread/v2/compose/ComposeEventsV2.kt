package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [ComposeReducerV2]. */
sealed interface ComposeEventV2 {
    data class SourcesLoaded(
        val sources: List<ComposeSourceV2>,
        val preferredSourceId: String? = null,
        val preferredChannelId: String? = null,
    ) : ComposeEventV2

    data class SourcesFailed(val message: String) : ComposeEventV2

    data class SelectSource(val sourceId: String) : ComposeEventV2

    data class ChannelsLoaded(
        val sourceId: String,
        val groups: List<ComposeChannelGroupV2>,
    ) : ComposeEventV2

    data class ChannelsFailed(val sourceId: String, val message: String) : ComposeEventV2

    data class SelectChannel(val channelId: String) : ComposeEventV2

    data object RefreshChannels : ComposeEventV2

    data class TitleChanged(val title: String) : ComposeEventV2

    data class BodyChanged(val body: String) : ComposeEventV2

    /** Per-post watermark toggle; the reducer refuses it for a source without the field. */
    data class WaterChanged(val water: Boolean) : ComposeEventV2

    /** 原图: upload the original instead of a re-compressed copy. */
    data class OriginalChanged(val original: Boolean) : ComposeEventV2

    /** Optional anonymous display name (`name_show` / NMB `name`). */
    data class AuthorChanged(val name: String) : ComposeEventV2

    /** Full-height editor without losing the buffer. */
    data object ToggleFullscreen : ComposeEventV2

    /** The one-time risk notice was accepted for this composer session. */
    data object WarningConfirmed : ComposeEventV2

    data object WarningDismissed : ComposeEventV2

    /** Library read from the local phrase store on open. */
    data class PhrasesLoaded(val library: ComposerPhraseLibraryV2) : ComposeEventV2

    /** A local phrase edit; the store persists it and the grid re-renders immediately. */
    data class PhrasesChanged(val library: ComposerPhraseLibraryV2) : ComposeEventV2

    /** `@` token changed in the field; the store debounces one real user search. */
    data class PeopleQueryChanged(val query: String) : ComposeEventV2

    data class PeopleLoaded(
        val query: String,
        val people: List<ComposerPersonV2>,
        val failure: String? = null,
    ) : ComposeEventV2

    /** `#` token changed in the field. */
    data class TagQueryChanged(val query: String) : ComposeEventV2

    data class TagSuggestionsLoaded(
        val query: String,
        val tags: List<String>,
        val failure: String? = null,
    ) : ComposeEventV2

    data object OpenDraftList : ComposeEventV2

    data object CloseDraftList : ComposeEventV2

    data class DraftListLoaded(val records: List<ComposeDraftRecordV2>) : ComposeEventV2

    data class DraftListFailed(val message: String) : ComposeEventV2

    /** Resume one stored draft into this form (source/channel switch included when known). */
    data class DraftRestored(val record: ComposeDraftRecordV2) : ComposeEventV2

    /** Delete one stored draft from the manager. */
    data class DraftDeleted(val sourceId: String, val channelId: String) : ComposeEventV2

    /** Rendered preview toggle; never mutates the draft text, attachment or poll. */
    data object TogglePreview : ComposeEventV2

    /** Adds an empty poll or removes the poll entirely. */
    data object TogglePoll : ComposeEventV2

    data class PollQuestionChanged(val question: String) : ComposeEventV2

    data class PollOptionChanged(val index: Int, val text: String) : ComposeEventV2

    data object PollOptionAdded : ComposeEventV2

    data class PollOptionRemoved(val index: Int) : ComposeEventV2

    data class PollMultipleChoiceChanged(val multiple: Boolean) : ComposeEventV2

    /** Days until close; null keeps the poll open indefinitely. */
    data class PollDurationChanged(val days: Int?) : ComposeEventV2

    /** Minimum choices; ignored by the reducer unless the poll is multiple-choice. */
    data class PollMinChanged(val min: Int?) : ComposeEventV2

    data class PollMaxChanged(val max: Int?) : ComposeEventV2

    data class PollChartChanged(val chartType: PollChartType) : ComposeEventV2

    /** A stored draft for the current source/channel; only applied while the form is blank. */
    data class DraftLoaded(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraftV2,
    ) : ComposeEventV2

    /** Explicit restore of [ComposeStateV2.pendingDraft]. */
    data object DraftRestoreAccepted : ComposeEventV2

    /** Explicit discard: drops the prompt and deletes the stored copy. */
    data object DraftRestoreDeclined : ComposeEventV2

    data object DraftSaveStarted : ComposeEventV2

    data object DraftSaved : ComposeEventV2

    data class DraftSaveFailed(val message: String) : ComposeEventV2

    /** Explicit "清除草稿": clears the form and deletes the persisted copy. */
    data object ClearDraft : ComposeEventV2

    data object PickAttachment : ComposeEventV2

    /** Audio/video picker; only offered where the source accepts media. */
    data object PickMedia : ComposeEventV2

    data class AttachmentPicked(val attachment: PostAttachment) : ComposeEventV2

    /** Removes the chip at [index]; a removed failed file unblocks submit again. */
    data class AttachmentRemoved(val index: Int) : ComposeEventV2

    /** Clears the sticky failure on one chip so the next submit re-attempts the post. */
    data class AttachmentRetried(val index: Int) : ComposeEventV2

    data object AttachmentNoticeDismissed : ComposeEventV2

    data class AttachmentPickFailed(val message: String) : ComposeEventV2

    data object Submit : ComposeEventV2

    /** Real upload byte progress; ignored when it belongs to an older submit attempt. */
    data class AttachmentUploadProgress(
        val attemptId: Long,
        val uploadedBytes: Long,
        val totalBytes: Long,
    ) : ComposeEventV2

    /** [attemptId] 0 is a legacy/test event and applies to the current attempt. */
    data class SubmitSucceeded(
        val result: ComposeResultV2,
        val attemptId: Long = 0,
    ) : ComposeEventV2

    data class SubmitFailed(
        val message: String,
        val attemptId: Long = 0,
    ) : ComposeEventV2

    /**
     * Pre-send mention validation rejected the draft.
     *
     * Kept separate from [SubmitFailed] because nothing was sent: the text stays, no
     * attachment is blamed, and the message names the unknown handles.
     */
    data class MentionsRejected(
        val attemptId: Long,
        val names: List<String>,
    ) : ComposeEventV2

    /** Back/cancel intent: asks for confirmation when there is unsaved input. */
    data object CancelRequested : ComposeEventV2

    data object DiscardConfirmed : ComposeEventV2

    data object DiscardDismissed : ComposeEventV2

    /** Retry the failed read: sources when the catalog is empty, channels otherwise. */
    data object Retry : ComposeEventV2
}

/** One-shot side effects executed by [ComposeStoreV2]; the reducer stays pure. */
sealed interface ComposeEffectV2 {
    data object LoadSources : ComposeEffectV2

    data class LoadChannels(val sourceId: String) : ComposeEffectV2

    data class RefreshChannels(val sourceId: String) : ComposeEffectV2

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
    ) : ComposeEffectV2

    /** Debounced by the store (800 ms); an empty payload discards the stored copy. */
    data class PersistDraft(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraftV2,
    ) : ComposeEffectV2

    data class DiscardDraft(
        val sourceId: String,
        val channelId: String,
    ) : ComposeEffectV2

    data object PickAttachment : ComposeEffectV2

    /** Audio/video picker; the same list, with the media marker on the wire. */
    data object PickMedia : ComposeEffectV2

    data object LoadPhrases : ComposeEffectV2

    data class SavePhrases(val library: ComposerPhraseLibraryV2) : ComposeEffectV2

    data class SearchPeople(val sourceId: String, val query: String) : ComposeEffectV2

    data class SearchTags(val sourceId: String, val query: String) : ComposeEffectV2

    data object LoadDraftList : ComposeEffectV2

    data class DeleteDraftRecord(val sourceId: String, val channelId: String) : ComposeEffectV2

    /** Success: the host opens the created topic (or goes back when [result] has no id). */
    data class Finished(val result: ComposeResultV2) : ComposeEffectV2

    /** Cancel/discard: the host pops the Compose route. */
    data object Cancelled : ComposeEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ComposeReductionV2(
    val state: ComposeStateV2,
    val effects: List<ComposeEffectV2> = emptyList(),
)

