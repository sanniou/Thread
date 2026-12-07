package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.v2.compose.ComposePollV2
import ai.saniou.thread.v2.compose.ComposerPersonV2
import ai.saniou.thread.v2.compose.ComposerPhraseLibraryV2
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.paging.PageToken

sealed interface ThreadEventV2 {
    data object DismissBookmarkUpdate : ThreadEventV2
    data object UpdateBookmarkFloor : ThreadEventV2
    data object BookmarkFloorUpdated : ThreadEventV2
    data class BookmarkFloorUpdateFailed(val message: String? = null) : ThreadEventV2

    /** Sets the informational banner without touching the loaded posts. */
    data class ShowBanner(val message: String) : ThreadEventV2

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

    // ---- Roving post cursor (J/K, Home/End) ----
    /** Move the reading cursor by [delta] floors and scroll to it. */
    data class FocusAdjacentPost(val delta: Int) : ThreadEventV2
    data object FocusFirstPost : ThreadEventV2
    data object FocusLastPost : ThreadEventV2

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

    // --- 平铺 / 树形（嵌套话题插件） -----------------------------------------------------------
    /** Switch the reading stream; a source without the plugin ignores it. */
    data class SetViewMode(val mode: ThreadViewModeV2) : ThreadEventV2

    /** Toggle the desktop source/editor reading chrome. */
    data object ToggleSourceMode : ThreadEventV2

    /** Ask for the next page of tree roots using the opaque token the previous page returned. */
    data object LoadMoreNestedRoots : ThreadEventV2

    data object RetryNestedRoots : ThreadEventV2

    data class NestedRootsLoaded(
        val page: NestedRootsPageV2,
        val append: Boolean = false,
    ) : ThreadEventV2

    data class NestedRootsFailed(val message: String) : ThreadEventV2

    /** 展开一个节点：请求它的第一页直接子回复（插件 `depth = 1`）。 */
    data class ExpandNestedNode(
        val postId: String,
        /** false leaves the node expanded with an explicit 「读取回复」 row. */
        val loadChildren: Boolean = true,
    ) : ThreadEventV2

    /** 折叠一个节点：丢弃它的整棵已加载子树，不保留旧行。 */
    data class CollapseNestedNode(val postId: String) : ThreadEventV2

    data class LoadMoreNestedChildren(val postId: String) : ThreadEventV2

    data class RetryNestedChildren(val postId: String) : ThreadEventV2

    data class NestedChildrenLoaded(
        val postId: String,
        val page: NestedChildrenPageV2,
        val append: Boolean = false,
    ) : ThreadEventV2

    data class NestedChildrenFailed(
        val postId: String,
        val message: String? = null,
    ) : ThreadEventV2

    /** 从 [postNumber] 进入时取祖先链（`getNestedContext`）。 */
    data class OpenNestedContext(val postNumber: Long) : ThreadEventV2

    data class NestedContextLoaded(val context: NestedContextPageV2) : ThreadEventV2

    data class NestedContextFailed(val message: String? = null) : ThreadEventV2

    data object DismissNestedContext : ThreadEventV2

    // --- 话题内搜索（`TopicSearchConnector`） ---------------------------------------------------
    data class TopicSearchChanged(val text: String) : ThreadEventV2

    data object SubmitTopicSearch : ThreadEventV2

    /** 清空搜索，回到普通楼层流。 */
    data object ClearTopicSearch : ThreadEventV2

    data object LoadMoreTopicSearchHits : ThreadEventV2

    data class TopicSearchLoaded(
        /** The term this page belongs to; a result for an older term is dropped. */
        val term: String,
        val page: TopicSearchPageV2,
        val append: Boolean = false,
    ) : ThreadEventV2

    data class TopicSearchFailed(val term: String, val message: String? = null) : ThreadEventV2

    /** 点击一条命中：走既有跳楼路径，并回到平铺流。 */
    data class OpenTopicSearchHit(val hit: TopicSearchHitV2) : ThreadEventV2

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

    // --- 关注级别 / 标记未读（`TopicTrackingConnector`） ---------------------------------------
    /** 打开关注级别 sheet；只有来源声明了 tracking 时才改变状态。 */
    data object OpenWatchSheet : ThreadEventV2

    data object DismissWatchSheet : ThreadEventV2

    /** 提交一个关注级别；sheet 保持打开直到服务器答复。 */
    data class SetWatchLevel(val level: ThreadWatchLevelV2) : ThreadEventV2

    /** 服务器接受了新的关注级别。 */
    data class WatchLevelSettled(val level: ThreadWatchLevelV2) : ThreadEventV2

    /** 服务器拒绝了关注级别；sheet 留在原处并显示原因。 */
    data class WatchLevelFailed(val message: String? = null) : ThreadEventV2

    /**
     * 标记本主题未读（回到“新话题”状态）。
     *
     * Discourse's `timings` reset; the local list marker is cleared by the store so the
     * topic shows as unread in the feed without a second round trip.
     */
    data object MarkTopicUnread : ThreadEventV2

    data class MarkTopicUnreadSettled(val all: Boolean) : ThreadEventV2

    data class MarkTopicUnreadFailed(val message: String? = null) : ThreadEventV2
    data class CopyPostLink(val postId: String) : ThreadEventV2

    /**
     * Copy the body of one 楼中楼 / nested reply.
     *
     * A sub-post has no permalink of its own on every source, so the long-press menu copies the
     * content the server actually delivered (the reference's 复制内容) instead of inventing a
     * `#floor` link for a row that carries none. [postId] names the parent so the lookup also
     * works when the server page replaced the inline preview.
     */
    data class CopyNestedReplyText(
        val postId: String,
        val replyId: String,
    ) : ThreadEventV2
    data class SharePost(val postId: String) : ThreadEventV2
    data class ReportPost(val postId: String) : ThreadEventV2
    data class BlockAuthor(val postId: String) : ThreadEventV2

    /**
     * The local block rule could not be written. Unlike a silent menu close, the
     * reader is told the rule did not take effect.
     */
    data class BlockAuthorFailed(val message: String? = null) : ThreadEventV2

    /** The rule was persisted; the replies it hides disappear on the next load. */
    data class BlockAuthorSucceeded(val authorId: String, val authorName: String) : ThreadEventV2
    data class EditPost(val postId: String) : ThreadEventV2
    data class RequestDeletePost(val postId: String) : ThreadEventV2
    data class ConfirmDeletePost(val postId: String) : ThreadEventV2
    data object DismissDelete : ThreadEventV2
    data class DeleteSettled(val postId: String, val message: String? = null) : ThreadEventV2

    // --- 恢复已删除楼层 (`can_recover`) -------------------------------------------------------
    /**
     * Restore a floor the server flagged as deleted.
     *
     * Also the 撤销 action of the delete toast: a delete the server accepted is undone by the
     * same call, so the two paths share one event instead of two half-implementations.
     */
    data class RecoverPost(val postId: String) : ThreadEventV2
    data class RecoverSettled(val postId: String, val message: String? = null) : ThreadEventV2

    data object StartReply : ThreadEventV2
    data class ReplyTo(val postId: String) : ThreadEventV2
    data class Quote(val postId: String) : ThreadEventV2
    data object ExpandComposer : ThreadEventV2
    data object CollapseComposer : ThreadEventV2
    data object OpenAttachments : ThreadEventV2

    /** Audio/video picker; only offered where the source accepts media. */
    data object OpenMedia : ThreadEventV2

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

    /** Removes one file; the index is the list position the chip was rendered at. */
    data class AttachmentRemoved(val index: Int) : ThreadEventV2

    /** Clears the sticky failure on one chip so the next send re-attempts the post. */
    data class AttachmentRetried(val index: Int) : ThreadEventV2

    /** Per-post watermark toggle. */
    data class ComposerWaterChanged(val water: Boolean) : ThreadEventV2

    /** Anonymous display name typed into the dock's author field. */
    data class ComposerAuthorChanged(val name: String) : ThreadEventV2

    /** Adds a poll, or replaces the current one (the builder sends the whole edited poll). */
    data class ComposerPollChanged(val poll: ComposePollV2?) : ThreadEventV2

    data object ToggleComposerPreview : ThreadEventV2

    data object ToggleComposerFullscreen : ThreadEventV2

    /** The risk notice was accepted for this composer session. */
    data object ComposerWarningConfirmed : ThreadEventV2

    data object ComposerWarningDismissed : ThreadEventV2

    /** Local phrase library read on open / edited in the panel. */
    data class ComposerPhrasesLoaded(val library: ComposerPhraseLibraryV2) : ThreadEventV2

    data class ComposerPhrasesChanged(val library: ComposerPhraseLibraryV2) : ThreadEventV2

    /** `@` token changed in the field. */
    data class ComposerPeopleQueryChanged(val query: String) : ThreadEventV2

    data class ComposerPeopleLoaded(
        val query: String,
        val people: List<ComposerPersonV2>,
        val failure: String? = null,
    ) : ThreadEventV2

    /** `#` token changed in the field. */
    data class ComposerTagQueryChanged(val query: String) : ThreadEventV2

    data class ComposerTagSuggestionsLoaded(
        val query: String,
        val tags: List<String>,
        val failure: String? = null,
    ) : ThreadEventV2
    data object SendReply : ThreadEventV2
    data class SendSucceeded(val post: ThreadPostV2? = null) : ThreadEventV2
    data class SendFailed(val message: String) : ThreadEventV2

    /** Server accepted an edit; the row body is replaced locally with [text]. */
    data class EditSucceeded(val postId: String, val text: String) : ThreadEventV2

    /** Server rejected the edit; the draft text stays in the composer. */
    data class EditFailed(val message: String) : ThreadEventV2

    data object DismissComposerError : ThreadEventV2

    data class MarkRead(val postIds: Set<String>) : ThreadEventV2

    // --- assign (`discourse-assign`) ----------------------------------------------------------
    /** 认领话题（指派给当前用户）。只有负载 `can_assign` 为 true 时才可达。 */
    data object ClaimTopic : ThreadEventV2

    /** 取消当前话题的指派。 */
    data object ReleaseTopic : ThreadEventV2

    data class AssignmentSettled(val assignedTo: String?) : ThreadEventV2

    data class AssignmentFailed(val message: String? = null) : ThreadEventV2

    // --- policy (`discourse-policy`) ---------------------------------------------------------
    /** 接受/撤销本楼的约定；方向由当前状态决定。 */
    data class TogglePolicy(val postId: String) : ThreadEventV2

    data class PolicySettled(val postId: String, val accepted: Boolean) : ThreadEventV2

    data class PolicyFailed(val postId: String, val message: String? = null) : ThreadEventV2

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

    /** Open the reaction palette for [postId] (long-press on the like button). */
    data class OpenReactionPalette(val postId: String) : ThreadEventV2

    data object DismissReactionPalette : ThreadEventV2

    /** Load and show who gave each reaction on [postId]. */
    data class OpenReactionUsers(val postId: String) : ThreadEventV2

    data object DismissReactionUsers : ThreadEventV2

    data class ReactionUsersLoaded(
        val postId: String,
        val groups: List<ThreadReactionUsersGroupV2>,
    ) : ThreadEventV2

    data class ReactionUsersFailed(val postId: String, val message: String? = null) : ThreadEventV2

    /**
     * Tieba 踩 on one floor (`opAgree agree_type=5`).
     *
     * A one-shot action, not a toggle: the connector has no “un-dislike” route, so the state
     * is only marked after the server accepted the call.
     */
    data class DownvotePost(val postId: String) : ThreadEventV2

    data class PostDownvoted(val postId: String) : ThreadEventV2

    data class PostDownvoteFailed(val postId: String, val message: String? = null) : ThreadEventV2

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

    // --- topic vote (`discourse-topic-voting`) ------------------------------------------------
    /** Upvote the topic, or withdraw when the reader already voted. */
    data object VoteTopic : ThreadEventV2

    /** The plugin's own `vote_count` after the mutation. */
    data class TopicVoteSettled(val vote: ThreadTopicVoteV2) : ThreadEventV2

    data class TopicVoteFailed(
        val previous: ThreadTopicVoteV2?,
        val message: String? = null,
    ) : ThreadEventV2

    /** Open the readers who voted on the topic (`GET /voting/who`). */
    data object OpenTopicVoters : ThreadEventV2

    data object DismissTopicVoters : ThreadEventV2

    data class TopicVotersLoaded(
        val voters: List<ThreadVotedUserV2>,
        val total: Long,
    ) : ThreadEventV2

    data class TopicVotersFailed(val message: String? = null) : ThreadEventV2

    /** Open the voters of one Q&A answer (`GET /post_voting/voters`). */
    data class OpenQaVoters(val postId: String) : ThreadEventV2

    data object DismissQaVoters : ThreadEventV2

    data class QaVotersLoaded(
        val postId: String,
        val voters: List<ThreadQaVoterV2>,
        val total: Long,
    ) : ThreadEventV2

    data class QaVotersFailed(val postId: String, val message: String? = null) : ThreadEventV2

    // --- Q&A comments (`discourse-post-voting`) ------------------------------------------------
    /** Expand or collapse the comments under one answer; expanding loads the first page. */
    data class ToggleQaComments(val postId: String) : ThreadEventV2

    data class QaCommentsLoaded(
        val postId: String,
        val comments: List<ThreadQaCommentV2>,
        val append: Boolean = false,
        val hasMore: Boolean = false,
    ) : ThreadEventV2

    data class QaCommentsFailed(val postId: String, val message: String? = null) : ThreadEventV2

    /** Ask for the next batch, keyed by the last real comment id. */
    data class LoadMoreQaComments(val postId: String) : ThreadEventV2

    data class QaCommentDraftChanged(val text: String) : ThreadEventV2

    data class SubmitQaComment(val postId: String) : ThreadEventV2

    data class QaCommentCreated(val postId: String, val comment: ThreadQaCommentV2) : ThreadEventV2

    data class QaCommentCreateFailed(val postId: String, val message: String? = null) :
        ThreadEventV2

    /** Like / unlike one Q&A comment; the plugin has no dislike on comments. */
    data class VoteQaComment(
        val postId: String,
        val commentId: Long,
        val vote: Boolean,
    ) : ThreadEventV2

    data class QaCommentVoteFailed(
        val postId: String,
        val commentId: Long,
        val message: String? = null,
    ) : ThreadEventV2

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

    /** 更新收藏: move the stored bookmark to the newest loaded floor. */
    data class UpdateBookmarkFloor(
        val bookmarkId: String,
        val topicId: String,
        val sourceId: String,
        val floor: Long,
        val postId: String?,
    ) : ThreadEffectV2

    /** Fetch one page of 楼中楼; [cursor] null starts at the source's first page. */
    data class LoadNestedReplies(
        val topicId: String,
        val postId: String,
        val cursor: String? = null,
        val append: Boolean = false,
    ) : ThreadEffectV2

    /** 树形根节点页；[token] null 从第一页开始，[append] 表示继续已加载的根。 */
    data class LoadNestedRoots(
        val topicId: String,
        val sort: String,
        val token: PageToken? = null,
        val append: Boolean = false,
    ) : ThreadEffectV2

    /** 一个节点的子回复页；[depth] 是插件相对深度（1 = 直接子回复）。 */
    data class LoadNestedChildren(
        val topicId: String,
        val postId: String,
        val postNumber: Long,
        val depth: Int,
        val sort: String,
        val token: PageToken? = null,
        val append: Boolean = false,
    ) : ThreadEffectV2

    data class LoadNestedContext(
        val topicId: String,
        val postNumber: Long,
        val sort: String,
    ) : ThreadEffectV2

    /** 丢弃进行中的树形请求（切回平铺时），结果不会再写回状态。 */
    data object CancelNestedLoads : ThreadEffectV2

    /** 本主题内搜索；[term] 是提交时的关键词，用于丢弃过期的结果。 */
    data class SearchInTopic(
        val topicId: String,
        val term: String,
        val token: PageToken? = null,
        val append: Boolean = false,
    ) : ThreadEffectV2
    data class SaveDraft(val topicId: String, val text: String) : ThreadEffectV2
    data class DiscardDraft(val topicId: String) : ThreadEffectV2
    data class SendReply(val draft: ReplyDraftV2) : ThreadEffectV2
    data class SetLike(val topicId: String, val postId: String, val liked: Boolean) : ThreadEffectV2
    data class SetSaved(val postId: String, val saved: Boolean) : ThreadEffectV2
    data class CopyText(val text: String) : ThreadEffectV2
    data class ShareThread(val title: String, val link: String) : ThreadEffectV2

    /**
     * Open [url] in the platform browser (在浏览器打开 / 查看原帖).
     *
     * The port is fire-and-forget, so the UI never claims the browser opened; the only
     * refusal it can report is the blank URL, and the reducer already refuses that.
     */
    data class OpenExternal(val url: String) : ThreadEffectV2

    /** 写入关注级别（`TopicTrackingConnector.setNotificationLevel`）。 */
    data class SetWatchLevel(
        val sourceId: String,
        val topicId: String,
        val level: ThreadWatchLevelV2,
    ) : ThreadEffectV2

    /** 标记未读：服务器侧重置已读位置，并清掉本地访问时间。 */
    data class MarkTopicUnread(
        val sourceId: String,
        val topicId: String,
    ) : ThreadEffectV2
    data class ReportPost(val postId: String) : ThreadEffectV2
    data class DeletePost(val postId: String) : ThreadEffectV2
    /** `PostActionConnector.recoverPost`; a source without the endpoint fails honestly. */
    data class RecoverPost(val postId: String) : ThreadEffectV2
    data class BlockAuthor(val authorId: String, val authorName: String) : ThreadEffectV2
    data class EditPost(
        val topicId: String,
        val postId: String,
        val text: String,
    ) : ThreadEffectV2
    data object PickAttachment : ThreadEffectV2

    data object PickMedia : ThreadEffectV2

    data object LoadComposerPhrases : ThreadEffectV2

    data class SaveComposerPhrases(val library: ComposerPhraseLibraryV2) : ThreadEffectV2

    data class SearchComposerPeople(val sourceId: String, val query: String) : ThreadEffectV2

    data class SearchComposerTags(val sourceId: String, val query: String) : ThreadEffectV2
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

    /** Load the who-reacted groups of one post. */
    data class LoadReactionUsers(val topicId: String, val postId: String) : ThreadEffectV2

    /** Tieba 踩 one floor; the ack carries no count, so the reader only marks the action. */
    data class SetPostDownvote(val topicId: String, val postId: String) : ThreadEffectV2

    /** Cast/withdraw the topic upvote; [voted] is the desired state, not the old one. */
    data class SetTopicVote(
        val topicId: String,
        val voted: Boolean,
        val previous: ThreadTopicVoteV2? = null,
    ) : ThreadEffectV2

    /** Load the topic's voter list (`GET /voting/who`). */
    data class LoadTopicVoters(val topicId: String) : ThreadEffectV2

    /** Load one Q&A answer's voters (`GET /post_voting/voters?post_id=`). */
    data class LoadQaVoters(val topicId: String, val postId: String) : ThreadEffectV2

    /** Load one page of Q&A comments; [lastCommentId] 0 starts at the first page. */
    data class LoadQaComments(
        val topicId: String,
        val postId: String,
        val lastCommentId: Long,
        val append: Boolean,
    ) : ThreadEffectV2

    /** Create one Q&A comment with the reader's raw markdown. */
    data class CreateQaComment(
        val topicId: String,
        val postId: String,
        val raw: String,
    ) : ThreadEffectV2

    /** Like / unlike one Q&A comment. */
    data class VoteQaComment(
        val topicId: String,
        val postId: String,
        val commentId: Long,
        val vote: Boolean,
    ) : ThreadEffectV2

    /** 认领话题；成功后本地把指派人记成当前用户。 */
    data class ClaimTopic(val topicId: String) : ThreadEffectV2

    /** 取消指派。 */
    data class ReleaseTopic(val topicId: String) : ThreadEffectV2

    /** 接受或撤销 [postId] 的约定。 */
    data class SetPolicy(
        val topicId: String,
        val postId: String,
        val accepted: Boolean,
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
