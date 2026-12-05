package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostVoting

sealed interface ThreadEventV2 {
    data class Loaded(
        val data: ThreadPageDataV2,
        val mode: ThreadPageLoadV2 = ThreadPageLoadV2.Refresh,
    ) : ThreadEventV2

    data class LoadFailed(
        val message: String,
        val mode: ThreadPageLoadV2 = ThreadPageLoadV2.Refresh,
        val staleToken: Boolean = false,
        val offline: Boolean = false,
    ) : ThreadEventV2

    data object Refresh : ThreadEventV2
    data object Retry : ThreadEventV2
    data object LoadNextPage : ThreadEventV2
    data object LoadPreviousPage : ThreadEventV2
    data class RetryPage(val page: Int) : ThreadEventV2

    /** Retry the failed earlier/later window edge. */
    data class RetryWindow(val earlier: Boolean) : ThreadEventV2

    data class AnchorChanged(val postId: String?) : ThreadEventV2

    data object JumpToFirstUnread : ThreadEventV2
    data object OpenJumpDialog : ThreadEventV2
    data class JumpInputChanged(val input: String) : ThreadEventV2
    data object SubmitJump : ThreadEventV2
    data class JumpToFloor(val input: String) : ThreadEventV2
    data object DismissJumpDialog : ThreadEventV2

    data object TogglePoOnly : ThreadEventV2
    data object ToggleReverse : ThreadEventV2
    data object ToggleNestedVisible : ThreadEventV2
    data class ToggleNested(val postId: String) : ThreadEventV2

    /** The reader asked for the full 楼中楼 of [postId] from the server. */
    data class LoadNestedReplies(val postId: String) : ThreadEventV2

    data class NestedRepliesLoaded(
        val postId: String,
        val page: NestedRepliesPageV2,
        /** True when this page was appended to the already loaded ones. */
        val append: Boolean = false,
    ) : ThreadEventV2

    data class NestedRepliesFailed(val postId: String, val message: String? = null) : ThreadEventV2
    data class ToggleBodyExpanded(val postId: String) : ThreadEventV2

    data class ToggleLike(val postId: String) : ThreadEventV2
    data class LikeSettled(val postId: String, val count: Long, val liked: Boolean) : ThreadEventV2
    data class LikeFailed(val postId: String, val message: String? = null) : ThreadEventV2

    data class ToggleSaved(val postId: String) : ThreadEventV2
    data class SaveFailed(val postId: String, val message: String? = null) : ThreadEventV2

    data class OpenMenu(val postId: String) : ThreadEventV2
    data object DismissMenu : ThreadEventV2

    data object ShareThread : ThreadEventV2
    data class CopyPostLink(val postId: String) : ThreadEventV2
    data class SharePost(val postId: String) : ThreadEventV2
    data class ReportPost(val postId: String) : ThreadEventV2
    data class BlockAuthor(val postId: String) : ThreadEventV2
    data class EditPost(val postId: String) : ThreadEventV2
    data class RequestDeletePost(val postId: String) : ThreadEventV2
    data class ConfirmDeletePost(val postId: String) : ThreadEventV2
    data object DismissDelete : ThreadEventV2
    data class DeleteSettled(val postId: String, val message: String? = null) : ThreadEventV2

    data object StartReply : ThreadEventV2
    data class ReplyTo(val postId: String) : ThreadEventV2
    data class Quote(val postId: String) : ThreadEventV2
    data object ExpandComposer : ThreadEventV2
    data object CollapseComposer : ThreadEventV2
    data object OpenAttachments : ThreadEventV2

    /** Open/close the in-dock emoji panel (page state, not a platform callback). */
    data object ToggleEmojiPicker : ThreadEventV2

    /** Leave edit mode without saving; the draft text is kept. */
    data object CancelEdit : ThreadEventV2

    data object ClearComposerTarget : ThreadEventV2
    data class DraftChanged(val text: String) : ThreadEventV2

    /** Stored reply text for this topic; the reducer applies it only to a blank composer. */
    data class DraftLoaded(val topicId: String, val text: String) : ThreadEventV2

    data object DraftPersisted : ThreadEventV2

    data object DraftSaveFailed : ThreadEventV2

    data class AttachmentPicked(val attachment: PostAttachment) : ThreadEventV2

    data object AttachmentRemoved : ThreadEventV2
    data object SendReply : ThreadEventV2
    data class SendSucceeded(val post: ThreadPostV2? = null) : ThreadEventV2
    data class SendFailed(val message: String) : ThreadEventV2

    /** Server accepted an edit; the row body is replaced locally with [text]. */
    data class EditSucceeded(val postId: String, val text: String) : ThreadEventV2

    /** Server rejected the edit; the draft text stays in the composer. */
    data class EditFailed(val message: String) : ThreadEventV2

    data object DismissComposerError : ThreadEventV2

    data class MarkRead(val postIds: Set<String>) : ThreadEventV2

    // --- polls -------------------------------------------------------------------------------
    /** Toggle one option in the local selection (optimistic; nothing is sent yet). */
    data class TogglePollOption(val postId: String, val optionId: String) : ThreadEventV2

    data class SubmitPollVote(val postId: String) : ThreadEventV2

    /** Server aggregate after a vote; replaces the optimistic selection. */
    data class PollVoteSettled(val postId: String, val poll: ThreadPollV2) : ThreadEventV2

    data class PollVoteFailed(val postId: String, val message: String? = null) : ThreadEventV2

    // --- reactions / solved answers -----------------------------------------------------------
    data class ToggleReaction(val postId: String, val reaction: String) : ThreadEventV2

    data class ReactionSettled(
        val postId: String,
        val reactions: List<ThreadReactionV2>,
        val mine: String?,
    ) : ThreadEventV2

    /** [previous] is the reaction the post had before the tap, so the rollback is exact. */
    data class ReactionFailed(
        val postId: String,
        val previous: String? = null,
        val message: String? = null,
    ) : ThreadEventV2

    /** Accept (or unaccept) this post as the topic's answer. */
    data class ToggleAcceptedAnswer(val postId: String) : ThreadEventV2

    data class AcceptedAnswerSettled(val postId: String, val accepted: Boolean) : ThreadEventV2

    data class AcceptedAnswerFailed(val postId: String, val message: String? = null) : ThreadEventV2

    // --- post voting (问答, `discourse-post-voting`) -------------------------------------------
    /**
     * Vote [postId] up (`1`) or down (`-1`); pressing the active direction withdraws the vote
     * (`post-voting-button.gjs`).
     */
    data class VotePost(val postId: String, val direction: Int) : ThreadEventV2

    /** The server's aggregate after a vote; replaces the optimistic value. */
    data class PostVoteSettled(val postId: String, val voting: PostVoting) : ThreadEventV2

    /** [previous] is the exact value before the tap, so the rollback is exact. */
    data class PostVoteFailed(
        val postId: String,
        val previous: PostVoting?,
        val message: String? = null,
    ) : ThreadEventV2

    /**
     * Choose the answer order of a Q&A topic: 票数 is the server default, 最新 is the same
     * request with `filter=activity` (the plugin's own 排序 nav). No-op on a non-Q&A topic.
     */
    data class SetVoteOrder(val order: ThreadOrderV2) : ThreadEventV2

    // --- boosts (`discourse-boosts`) ----------------------------------------------------------
    /** Open the boost composer for [postId]. The draft is per post, so this clears other drafts. */
    data class OpenBoostComposer(val postId: String) : ThreadEventV2

    data object DismissBoostComposer : ThreadEventV2

    data class BoostTextChanged(val text: String) : ThreadEventV2

    /** Submit the draft to the server. Nothing is written locally until the server answers. */
    data object SubmitBoost : ThreadEventV2

    /**
     * The server accepted the boost.
     *
     * [boost] is null when the response was the bare `{success:"OK"}` acknowledgement: the
     * reducer then closes the sheet and reports "待刷新" instead of inventing a row.
     */
    data class BoostSettled(
        val postId: String,
        val boost: ThreadBoostV2? = null,
    ) : ThreadEventV2

    data class BoostFailed(val message: String, val keepDraft: Boolean = true) : ThreadEventV2

    /** Open/close the action menu of one boost. */
    data class OpenBoostMenu(val ref: BoostRefV2) : ThreadEventV2

    data object DismissBoostMenu : ThreadEventV2

    data class RequestDeleteBoost(val ref: BoostRefV2) : ThreadEventV2

    data object DismissDeleteBoost : ThreadEventV2

    data class ConfirmDeleteBoost(val ref: BoostRefV2) : ThreadEventV2

    /** The server deleted the boost; the row is removed from state. */
    data class BoostDeleted(val ref: BoostRefV2) : ThreadEventV2

    data class BoostDeleteFailed(val ref: BoostRefV2, val message: String? = null) : ThreadEventV2

    data class OpenBoostFlag(val ref: BoostRefV2) : ThreadEventV2

    /**
     * The site's flag reasons for the open sheet.
     *
     * An empty list is a real answer (the source exposes none), not a failure: the sheet then
     * keeps submit disabled rather than sending a guessed `flag_type_id`.
     */
    data class BoostFlagReasonsLoaded(val reasons: List<ReportReasonV2>) : ThreadEventV2

    data object DismissBoostFlag : ThreadEventV2

    /** The reader chose a flag reason for a boost. */
    data class SubmitBoostFlag(
        val ref: BoostRefV2,
        val flagTypeId: Int,
        val message: String? = null,
    ) : ThreadEventV2

    /**
     * The server accepted the flag.
     *
     * [boost] is the freshly re-read row when the re-read succeeded; `null` means the flag was
     * accepted but the row could not be re-read, and the reducer then marks the row flagged
     * locally with the flag id it sent (the only fact the server confirmed).
     */
    data class BoostFlagSettled(
        val ref: BoostRefV2,
        val boost: ThreadBoostV2? = null,
        val flagTypeId: Int,
    ) : ThreadEventV2

    data class BoostFlagFailed(val ref: BoostRefV2, val message: String? = null) : ThreadEventV2
}

sealed interface ThreadEffectV2 {
    data class LoadPage(
        val request: ThreadRequestV2,
        val mode: ThreadPageLoadV2,
    ) : ThreadEffectV2

    data class ScrollToPost(val postId: String, val highlight: Boolean = true) : ThreadEffectV2

    /** Fetch one page of 楼中楼; [cursor] null starts at the source's first page. */
    data class LoadNestedReplies(
        val topicId: String,
        val postId: String,
        val cursor: String? = null,
        val append: Boolean = false,
    ) : ThreadEffectV2
    data class SaveDraft(val topicId: String, val text: String) : ThreadEffectV2
    data class DiscardDraft(val topicId: String) : ThreadEffectV2
    data class SendReply(val draft: ReplyDraftV2) : ThreadEffectV2
    data class SetLike(val topicId: String, val postId: String, val liked: Boolean) : ThreadEffectV2
    data class SetSaved(val postId: String, val saved: Boolean) : ThreadEffectV2
    data class CopyText(val text: String) : ThreadEffectV2
    data class ShareThread(val title: String, val link: String) : ThreadEffectV2
    data class ReportPost(val postId: String) : ThreadEffectV2
    data class DeletePost(val postId: String) : ThreadEffectV2
    data class BlockAuthor(val authorId: String, val authorName: String) : ThreadEffectV2
    data class EditPost(
        val topicId: String,
        val postId: String,
        val text: String,
    ) : ThreadEffectV2
    data object PickAttachment : ThreadEffectV2
    data class MarkRead(
        val sourceId: String,
        val topicId: String,
        val postIds: Set<String>,
    ) : ThreadEffectV2
    data class Notify(val message: String) : ThreadEffectV2
    data class VotePoll(
        val topicId: String,
        val postId: String,
        val pollName: String,
        val optionIds: List<String>,
    ) : ThreadEffectV2

    data class SetReaction(
        val topicId: String,
        val postId: String,
        val reaction: String,
        val previous: String? = null,
    ) : ThreadEffectV2

    data class SetAcceptedAnswer(
        val topicId: String,
        val postId: String,
        val accepted: Boolean,
    ) : ThreadEffectV2

    /**
     * Send one post vote (`direction` null = withdraw). [previous] travels with the effect so
     * a failure hands back the exact value instead of re-deriving it.
     */
    data class SetPostVote(
        val topicId: String,
        val postId: String,
        val direction: Int?,
        val previous: PostVoting?,
    ) : ThreadEffectV2

    // --- boosts ------------------------------------------------------------------------------
    /** Create a boost on [postId] with the composer's raw text. */
    data class CreateBoost(val postId: String, val raw: String) : ThreadEffectV2

    data class DeleteBoost(val postId: String, val boostId: String) : ThreadEffectV2

    data class FlagBoost(
        val postId: String,
        val boostId: String,
        val flagTypeId: Int,
        val message: String? = null,
    ) : ThreadEffectV2

    /** Fetch the site's own flag reasons for the boost flag sheet. */
    data object LoadBoostFlagReasons : ThreadEffectV2
}
