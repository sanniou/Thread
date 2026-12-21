package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.feature.compose.ComposePoll
import ai.saniou.thread.feature.compose.ComposerPerson
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.paging.PageToken

sealed interface ThreadEvent {
    data object DismissBookmarkUpdate : ThreadEvent
    data object UpdateBookmarkFloor : ThreadEvent
    data object BookmarkFloorUpdated : ThreadEvent
    data class BookmarkFloorUpdateFailed(val message: String? = null) : ThreadEvent

    /** Sets the informational banner without touching the loaded posts. */
    data class ShowBanner(val message: String) : ThreadEvent

    data class Loaded(
        val data: ThreadPageData,
        val mode: ThreadPageLoad = ThreadPageLoad.Refresh,
    ) : ThreadEvent

    data class LoadFailed(
        val message: String,
        val mode: ThreadPageLoad = ThreadPageLoad.Refresh,
        val staleToken: Boolean = false,
        val offline: Boolean = false,
    ) : ThreadEvent

    data object Refresh : ThreadEvent
    data object Retry : ThreadEvent
    data object LoadNextPage : ThreadEvent
    data object LoadPreviousPage : ThreadEvent
    data class RetryPage(val page: Int) : ThreadEvent

    /** Retry the failed earlier/later window edge. */
    data class RetryWindow(val earlier: Boolean) : ThreadEvent

    data class AnchorChanged(val postId: String?) : ThreadEvent

    // ---- Roving post cursor (J/K, Home/End) ----
    /** Move the reading cursor by [delta] floors and scroll to it. */
    data class FocusAdjacentPost(val delta: Int) : ThreadEvent
    /** Scroll to an already-loaded post by id (a resolved `>>No.N` quote). */
    data class RevealPost(val postId: String) : ThreadEvent
    data object FocusFirstPost : ThreadEvent
    data object FocusLastPost : ThreadEvent

    data object JumpToFirstUnread : ThreadEvent
    data object OpenJumpDialog : ThreadEvent
    data class JumpInputChanged(val input: String) : ThreadEvent
    data object SubmitJump : ThreadEvent
    data class JumpToFloor(val input: String) : ThreadEvent
    data object DismissJumpDialog : ThreadEvent

    data object TogglePoOnly : ThreadEvent
    data object ToggleReverse : ThreadEvent
    data object ToggleNestedVisible : ThreadEvent
    data class ToggleNested(val postId: String) : ThreadEvent

    // --- 平铺 / 树形（嵌套话题插件） -----------------------------------------------------------
    /** Switch the reading stream; a source without the plugin ignores it. */
    data class SetViewMode(val mode: ThreadViewMode) : ThreadEvent

    /** Toggle the desktop source/editor reading chrome. */
    data object ToggleSourceMode : ThreadEvent

    /** Ask for the next page of tree roots using the opaque token the previous page returned. */
    data object LoadMoreNestedRoots : ThreadEvent

    data object RetryNestedRoots : ThreadEvent

    data class NestedRootsLoaded(
        val page: NestedRootsPage,
        val append: Boolean = false,
    ) : ThreadEvent

    data class NestedRootsFailed(val message: String) : ThreadEvent

    /** 展开一个节点：请求它的第一页直接子回复（插件 `depth = 1`）。 */
    data class ExpandNestedNode(
        val postId: String,
        /** false leaves the node expanded with an explicit 「读取回复」 row. */
        val loadChildren: Boolean = true,
    ) : ThreadEvent

    /** 折叠一个节点：丢弃它的整棵已加载子树，不保留旧行。 */
    data class CollapseNestedNode(val postId: String) : ThreadEvent

    data class LoadMoreNestedChildren(val postId: String) : ThreadEvent

    data class RetryNestedChildren(val postId: String) : ThreadEvent

    data class NestedChildrenLoaded(
        val postId: String,
        val page: NestedChildrenPage,
        val append: Boolean = false,
    ) : ThreadEvent

    data class NestedChildrenFailed(
        val postId: String,
        val message: String? = null,
    ) : ThreadEvent

    /** 从 [postNumber] 进入时取祖先链（`getNestedContext`）。 */
    data class OpenNestedContext(val postNumber: Long) : ThreadEvent

    data class NestedContextLoaded(val context: NestedContextPage) : ThreadEvent

    data class NestedContextFailed(val message: String? = null) : ThreadEvent

    data object DismissNestedContext : ThreadEvent

    // --- 话题内搜索（`TopicSearchConnector`） ---------------------------------------------------
    data class TopicSearchChanged(val text: String) : ThreadEvent

    data object SubmitTopicSearch : ThreadEvent

    /** 清空搜索，回到普通楼层流。 */
    data object ClearTopicSearch : ThreadEvent

    data object LoadMoreTopicSearchHits : ThreadEvent

    data class TopicSearchLoaded(
        /** The term this page belongs to; a result for an older term is dropped. */
        val term: String,
        val page: TopicSearchPage,
        val append: Boolean = false,
    ) : ThreadEvent

    data class TopicSearchFailed(val term: String, val message: String? = null) : ThreadEvent

    /** 点击一条命中：走既有跳楼路径，并回到平铺流。 */
    data class OpenTopicSearchHit(val hit: TopicSearchHit) : ThreadEvent

    /** The reader asked for the full 楼中楼 of [postId] from the server. */
    data class LoadNestedReplies(val postId: String) : ThreadEvent

    data class NestedRepliesLoaded(
        val postId: String,
        val page: NestedRepliesPage,
        /** True when this page was appended to the already loaded ones. */
        val append: Boolean = false,
    ) : ThreadEvent

    data class NestedRepliesFailed(val postId: String, val message: String? = null) : ThreadEvent
    data class ToggleBodyExpanded(val postId: String) : ThreadEvent

    data class ToggleLike(val postId: String) : ThreadEvent
    data class LikeSettled(val postId: String, val count: Long, val liked: Boolean) : ThreadEvent
    data class LikeFailed(val postId: String, val message: String? = null) : ThreadEvent

    data class ToggleSaved(val postId: String) : ThreadEvent
    data class SaveFailed(val postId: String, val message: String? = null) : ThreadEvent

    /** 稍后读: stores this topic as a read-later pointer in the shelf. */
    data object SaveReadLater : ThreadEvent

    /** NMB cloud subscription of this topic was read or written. */
    data class SubscriptionLoaded(val subscribed: Boolean) : ThreadEvent
    data object ToggleSubscription : ThreadEvent
    data class SubscriptionSettled(val subscribed: Boolean) : ThreadEvent
    data class SubscriptionFailed(val message: String? = null) : ThreadEvent

    data class OpenMenu(val postId: String) : ThreadEvent
    data object DismissMenu : ThreadEvent

    data object ShareThread : ThreadEvent

    // --- 关注级别 / 标记未读（`TopicTrackingConnector`） ---------------------------------------
    /** 打开关注级别 sheet；只有来源声明了 tracking 时才改变状态。 */
    data object OpenWatchSheet : ThreadEvent

    data object DismissWatchSheet : ThreadEvent

    /** 提交一个关注级别；sheet 保持打开直到服务器答复。 */
    data class SetWatchLevel(val level: ThreadWatchLevel) : ThreadEvent

    /** 服务器接受了新的关注级别。 */
    data class WatchLevelSettled(val level: ThreadWatchLevel) : ThreadEvent

    /** 服务器拒绝了关注级别；sheet 留在原处并显示原因。 */
    data class WatchLevelFailed(val message: String? = null) : ThreadEvent

    /**
     * 标记本主题未读（回到“新话题”状态）。
     *
     * Discourse's `timings` reset; the local list marker is cleared by the store so the
     * topic shows as unread in the feed without a second round trip.
     */
    data object MarkTopicUnread : ThreadEvent

    data class MarkTopicUnreadSettled(val all: Boolean) : ThreadEvent

    data class MarkTopicUnreadFailed(val message: String? = null) : ThreadEvent
    data class CopyPostLink(val postId: String) : ThreadEvent

    /** 复制主题链接: the source-reported topic URL, never a constructed one. */
    data object CopyThreadLink : ThreadEvent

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
    ) : ThreadEvent

    /** 举报 one 楼中楼 through the source's own report path; hidden where it has none. */
    data class ReportNestedReply(
        val postId: String,
        val replyId: String,
    ) : ThreadEvent

    /** 点赞 / 取消赞 one 楼中楼; Tieba agrees sub-posts with `obj_type=2`. */
    data class ToggleNestedLike(
        val postId: String,
        val replyId: String,
    ) : ThreadEvent

    /** The nested like call failed; [postId] is the parent floor, [replyId] the sub-post. */
    data class NestedLikeFailed(
        val postId: String,
        val replyId: String,
        val message: String? = null,
    ) : ThreadEvent
    data class SharePost(val postId: String) : ThreadEvent
    data class ReportPost(val postId: String) : ThreadEvent

    /** The server's flag reasons arrived for the open report picker. */
    data class ReportReasonsLoaded(
        val postId: String,
        val reasons: List<ReportReason>,
        val failure: String? = null,
    ) : ThreadEvent

    /** The reader confirmed the picker with a reason (null = let the source choose). */
    data class SubmitReport(
        val postId: String,
        val reasonId: Int?,
        val message: String = "",
    ) : ThreadEvent

    /** The report call finished (a source that opens its own page does so in the store). */
    data class ReportSettled(val postId: String) : ThreadEvent

    /** The report call failed; the sheet stays open with the server's own message. */
    data class ReportFailed(val message: String? = null) : ThreadEvent

    data object DismissReport : ThreadEvent
    data class BlockAuthor(val postId: String) : ThreadEvent

    /** 屏蔽单楼: a POST-scoped local rule that hides exactly this floor. */
    data class BlockPost(val postId: String) : ThreadEvent

    /** The post-scoped rule was persisted; the floor turns into a placeholder on reload. */
    data class BlockPostSucceeded(val postId: String) : ThreadEvent
    data class BlockPostFailed(val message: String? = null) : ThreadEvent

    /**
     * The local block rule could not be written. Unlike a silent menu close, the
     * reader is told the rule did not take effect.
     */
    data class BlockAuthorFailed(val message: String? = null) : ThreadEvent

    /** The rule was persisted; the replies it hides disappear on the next load. */
    data class BlockAuthorSucceeded(val authorId: String, val authorName: String) : ThreadEvent
    data class EditPost(val postId: String) : ThreadEvent
    data class RequestDeletePost(val postId: String) : ThreadEvent
    data class ConfirmDeletePost(val postId: String) : ThreadEvent
    data object DismissDelete : ThreadEvent
    data class DeleteSettled(val postId: String, val message: String? = null) : ThreadEvent

    // --- 恢复已删除楼层 (`can_recover`) -------------------------------------------------------
    /**
     * Restore a floor the server flagged as deleted.
     *
     * Also the 撤销 action of the delete toast: a delete the server accepted is undone by the
     * same call, so the two paths share one event instead of two half-implementations.
     */
    data class RecoverPost(val postId: String) : ThreadEvent
    data class RecoverSettled(val postId: String, val message: String? = null) : ThreadEvent

    data object StartReply : ThreadEvent
    data class ReplyTo(val postId: String) : ThreadEvent
    data class Quote(val postId: String) : ThreadEvent
    data object ExpandComposer : ThreadEvent
    data object CollapseComposer : ThreadEvent
    data object OpenAttachments : ThreadEvent

    /** Audio/video picker; only offered where the source accepts media. */
    data object OpenMedia : ThreadEvent

    /** Open/close the in-dock emoji panel (page state, not a platform callback). */
    data object ToggleEmojiPicker : ThreadEvent

    /** Leave edit mode without saving; the draft text is kept. */
    data object CancelEdit : ThreadEvent

    data object ClearComposerTarget : ThreadEvent
    data class DraftChanged(val text: String) : ThreadEvent

    /** Stored reply text for this topic; the reducer applies it only to a blank composer. */
    data class DraftLoaded(val topicId: String, val text: String) : ThreadEvent

    data object DraftPersisted : ThreadEvent

    data object DraftSaveFailed : ThreadEvent

    data class AttachmentPicked(val attachment: PostAttachment) : ThreadEvent

    /** Removes one file; the index is the list position the chip was rendered at. */
    data class AttachmentRemoved(val index: Int) : ThreadEvent

    /** Clears the sticky failure on one chip so the next send re-attempts the post. */
    data class AttachmentRetried(val index: Int) : ThreadEvent

    /** Per-post watermark toggle. */
    data class ComposerWaterChanged(val water: Boolean) : ThreadEvent

    /** Per-post 原图 toggle; refused for a source without `saveOrigin`. */
    data class ComposerOriginalChanged(val original: Boolean) : ThreadEvent

    /** Anonymous display name typed into the dock's author field. */
    data class ComposerAuthorChanged(val name: String) : ThreadEvent

    /** 悄悄话开关；只有员工（服务端确认）才看得到这个控件。 */
    data class ComposerWhisperChanged(val whisper: Boolean) : ThreadEvent

    /** Adds a poll, or replaces the current one (the builder sends the whole edited poll). */
    data class ComposerPollChanged(val poll: ComposePoll?) : ThreadEvent

    data object ToggleComposerPreview : ThreadEvent

    data object ToggleComposerFullscreen : ThreadEvent

    /** The risk notice was accepted for this composer session. */
    data object ComposerWarningConfirmed : ThreadEvent

    data object ComposerWarningDismissed : ThreadEvent

    /** Local phrase library read on open / edited in the panel. */
    data class ComposerPhrasesLoaded(val library: ComposerPhraseLibrary) : ThreadEvent

    data class ComposerPhrasesChanged(val library: ComposerPhraseLibrary) : ThreadEvent

    /** `@` token changed in the field. */
    data class ComposerPeopleQueryChanged(val query: String) : ThreadEvent

    data class ComposerPeopleLoaded(
        val query: String,
        val people: List<ComposerPerson>,
        val failure: String? = null,
    ) : ThreadEvent

    /** `#` token changed in the field. */
    data class ComposerTagQueryChanged(val query: String) : ThreadEvent

    data class ComposerTagSuggestionsLoaded(
        val query: String,
        val tags: List<String>,
        val failure: String? = null,
    ) : ThreadEvent
    data object SendReply : ThreadEvent
    data class SendSucceeded(val post: ThreadPost? = null) : ThreadEvent
    data class SendFailed(val message: String) : ThreadEvent

    /** Server accepted an edit; the row body is replaced locally with [text]. */
    data class EditSucceeded(val postId: String, val text: String) : ThreadEvent

    /** Server rejected the edit; the draft text stays in the composer. */
    data class EditFailed(val message: String) : ThreadEvent

    data object DismissComposerError : ThreadEvent

    data class MarkRead(val postIds: Set<String>) : ThreadEvent

    // --- assign (`discourse-assign`) ----------------------------------------------------------
    /** 认领话题（指派给当前用户）。只有负载 `can_assign` 为 true 时才可达。 */
    data object ClaimTopic : ThreadEvent

    /** 取消当前话题的指派。 */
    data object ReleaseTopic : ThreadEvent

    data class AssignmentSettled(val assignedTo: String?) : ThreadEvent

    data class AssignmentFailed(val message: String? = null) : ThreadEvent

    // --- policy (`discourse-policy`) ---------------------------------------------------------
    /** 接受/撤销本楼的约定；方向由当前状态决定。 */
    data class TogglePolicy(val postId: String) : ThreadEvent

    data class PolicySettled(val postId: String, val accepted: Boolean) : ThreadEvent

    data class PolicyFailed(val postId: String, val message: String? = null) : ThreadEvent

    // --- polls -------------------------------------------------------------------------------
    /** Toggle one option in the local selection (optimistic; nothing is sent yet). */
    data class TogglePollOption(val postId: String, val optionId: String) : ThreadEvent

    data class SubmitPollVote(val postId: String) : ThreadEvent

    /** Server aggregate after a vote; replaces the optimistic selection. */
    data class PollVoteSettled(val postId: String, val poll: ThreadPoll) : ThreadEvent

    data class PollVoteFailed(val postId: String, val message: String? = null) : ThreadEvent

    // --- reactions / solved answers -----------------------------------------------------------
    data class ToggleReaction(val postId: String, val reaction: String) : ThreadEvent

    data class ReactionSettled(
        val postId: String,
        val reactions: List<ThreadReaction>,
        val mine: String?,
    ) : ThreadEvent

    /** [previous] is the reaction the post had before the tap, so the rollback is exact. */
    data class ReactionFailed(
        val postId: String,
        val previous: String? = null,
        val message: String? = null,
    ) : ThreadEvent

    /** Open the reaction palette for [postId] (long-press on the like button). */
    data class OpenReactionPalette(val postId: String) : ThreadEvent

    data object DismissReactionPalette : ThreadEvent

    /** Load and show who gave each reaction on [postId]. */
    data class OpenReactionUsers(val postId: String) : ThreadEvent

    data object DismissReactionUsers : ThreadEvent

    data class ReactionUsersLoaded(
        val postId: String,
        val groups: List<ThreadReactionUsersGroup>,
    ) : ThreadEvent

    data class ReactionUsersFailed(val postId: String, val message: String? = null) : ThreadEvent

    /**
     * Tieba 踩 on one floor (`opAgree agree_type=5`).
     *
     * A one-shot action, not a toggle: the connector has no “un-dislike” route, so the state
     * is only marked after the server accepted the call.
     */
    data class DownvotePost(val postId: String) : ThreadEvent

    data class PostDownvoted(val postId: String) : ThreadEvent

    data class PostDownvoteFailed(val postId: String, val message: String? = null) : ThreadEvent

    /** Accept (or unaccept) this post as the topic's answer. */
    data class ToggleAcceptedAnswer(val postId: String) : ThreadEvent

    data class AcceptedAnswerSettled(val postId: String, val accepted: Boolean) : ThreadEvent

    data class AcceptedAnswerFailed(val postId: String, val message: String? = null) : ThreadEvent

    // --- post voting (问答, `discourse-post-voting`) -------------------------------------------
    /**
     * Vote [postId] up (`1`) or down (`-1`); pressing the active direction withdraws the vote
     * (`post-voting-button.gjs`).
     */
    data class VotePost(val postId: String, val direction: Int) : ThreadEvent

    /** The server's aggregate after a vote; replaces the optimistic value. */
    data class PostVoteSettled(val postId: String, val voting: PostVoting) : ThreadEvent

    /** [previous] is the exact value before the tap, so the rollback is exact. */
    data class PostVoteFailed(
        val postId: String,
        val previous: PostVoting?,
        val message: String? = null,
    ) : ThreadEvent

    /**
     * Choose the answer order of a Q&A topic: 票数 is the server default, 最新 is the same
     * request with `filter=activity` (the plugin's own 排序 nav). No-op on a non-Q&A topic.
     */
    data class SetVoteOrder(val order: ThreadOrder) : ThreadEvent

    // --- topic vote (`discourse-topic-voting`) ------------------------------------------------
    /** Upvote the topic, or withdraw when the reader already voted. */
    data object VoteTopic : ThreadEvent

    /** The plugin's own `vote_count` after the mutation. */
    data class TopicVoteSettled(val vote: ThreadTopicVote) : ThreadEvent

    data class TopicVoteFailed(
        val previous: ThreadTopicVote?,
        val message: String? = null,
    ) : ThreadEvent

    /** Open the readers who voted on the topic (`GET /voting/who`). */
    data object OpenTopicVoters : ThreadEvent

    data object DismissTopicVoters : ThreadEvent

    data class TopicVotersLoaded(
        val voters: List<ThreadVotedUser>,
        val total: Long,
    ) : ThreadEvent

    data class TopicVotersFailed(val message: String? = null) : ThreadEvent

    /** Open the voters of one Q&A answer (`GET /post_voting/voters`). */
    data class OpenQaVoters(val postId: String) : ThreadEvent

    data object DismissQaVoters : ThreadEvent

    data class QaVotersLoaded(
        val postId: String,
        val voters: List<ThreadQaVoter>,
        val total: Long,
    ) : ThreadEvent

    data class QaVotersFailed(val postId: String, val message: String? = null) : ThreadEvent

    // --- Q&A comments (`discourse-post-voting`) ------------------------------------------------
    /** Expand or collapse the comments under one answer; expanding loads the first page. */
    data class ToggleQaComments(val postId: String) : ThreadEvent

    data class QaCommentsLoaded(
        val postId: String,
        val comments: List<ThreadQaComment>,
        val append: Boolean = false,
        val hasMore: Boolean = false,
    ) : ThreadEvent

    data class QaCommentsFailed(val postId: String, val message: String? = null) : ThreadEvent

    /** Ask for the next batch, keyed by the last real comment id. */
    data class LoadMoreQaComments(val postId: String) : ThreadEvent

    data class QaCommentDraftChanged(val text: String) : ThreadEvent

    data class SubmitQaComment(val postId: String) : ThreadEvent

    data class QaCommentCreated(val postId: String, val comment: ThreadQaComment) : ThreadEvent

    data class QaCommentCreateFailed(val postId: String, val message: String? = null) :
        ThreadEvent

    /** Like / unlike one Q&A comment; the plugin has no dislike on comments. */
    data class VoteQaComment(
        val postId: String,
        val commentId: Long,
        val vote: Boolean,
    ) : ThreadEvent

    data class QaCommentVoteFailed(
        val postId: String,
        val commentId: Long,
        val message: String? = null,
    ) : ThreadEvent

    // --- boosts (`discourse-boosts`) ----------------------------------------------------------
    /** Open the boost composer for [postId]. The draft is per post, so this clears other drafts. */
    data class OpenBoostComposer(val postId: String) : ThreadEvent

    data object DismissBoostComposer : ThreadEvent

    data class BoostTextChanged(val text: String) : ThreadEvent

    /** Submit the draft to the server. Nothing is written locally until the server answers. */
    data object SubmitBoost : ThreadEvent

    /**
     * The server accepted the boost.
     *
     * [boost] is null when the response was the bare `{success:"OK"}` acknowledgement: the
     * reducer then closes the sheet and reports "待刷新" instead of inventing a row.
     */
    data class BoostSettled(
        val postId: String,
        val boost: ThreadBoost? = null,
    ) : ThreadEvent

    data class BoostFailed(val message: String, val keepDraft: Boolean = true) : ThreadEvent

    /** Open/close the action menu of one boost. */
    data class OpenBoostMenu(val ref: BoostRef) : ThreadEvent

    data object DismissBoostMenu : ThreadEvent

    data class RequestDeleteBoost(val ref: BoostRef) : ThreadEvent

    data object DismissDeleteBoost : ThreadEvent

    data class ConfirmDeleteBoost(val ref: BoostRef) : ThreadEvent

    /** The server deleted the boost; the row is removed from state. */
    data class BoostDeleted(val ref: BoostRef) : ThreadEvent

    data class BoostDeleteFailed(val ref: BoostRef, val message: String? = null) : ThreadEvent

    data class OpenBoostFlag(val ref: BoostRef) : ThreadEvent

    /**
     * The site's flag reasons for the open sheet.
     *
     * An empty list is a real answer (the source exposes none), not a failure: the sheet then
     * keeps submit disabled rather than sending a guessed `flag_type_id`.
     */
    data class BoostFlagReasonsLoaded(val reasons: List<ReportReason>) : ThreadEvent

    data object DismissBoostFlag : ThreadEvent

    /** The reader chose a flag reason for a boost. */
    data class SubmitBoostFlag(
        val ref: BoostRef,
        val flagTypeId: Int,
        val message: String? = null,
    ) : ThreadEvent

    /**
     * The server accepted the flag.
     *
     * [boost] is the freshly re-read row when the re-read succeeded; `null` means the flag was
     * accepted but the row could not be re-read, and the reducer then marks the row flagged
     * locally with the flag id it sent (the only fact the server confirmed).
     */
    data class BoostFlagSettled(
        val ref: BoostRef,
        val boost: ThreadBoost? = null,
        val flagTypeId: Int,
    ) : ThreadEvent

    data class BoostFlagFailed(val ref: BoostRef, val message: String? = null) : ThreadEvent
}

sealed interface ThreadEffect {
    data class LoadPage(
        val request: ThreadRequest,
        val mode: ThreadPageLoad,
    ) : ThreadEffect

    data class ScrollToPost(val postId: String, val highlight: Boolean = true) : ThreadEffect

    /** 更新收藏: move the stored bookmark to the newest loaded floor. */
    data class UpdateBookmarkFloor(
        val bookmarkId: String,
        val topicId: String,
        val sourceId: String,
        val floor: Long,
        val postId: String?,
    ) : ThreadEffect

    /** Fetch one page of 楼中楼; [cursor] null starts at the source's first page. */
    data class LoadNestedReplies(
        val topicId: String,
        val postId: String,
        val cursor: String? = null,
        val append: Boolean = false,
    ) : ThreadEffect

    /** 树形根节点页；[token] null 从第一页开始，[append] 表示继续已加载的根。 */
    data class LoadNestedRoots(
        val topicId: String,
        val sort: String,
        val token: PageToken? = null,
        val append: Boolean = false,
    ) : ThreadEffect

    /** 一个节点的子回复页；[depth] 是插件相对深度（1 = 直接子回复）。 */
    data class LoadNestedChildren(
        val topicId: String,
        val postId: String,
        val postNumber: Long,
        val depth: Int,
        val sort: String,
        val token: PageToken? = null,
        val append: Boolean = false,
    ) : ThreadEffect

    data class LoadNestedContext(
        val topicId: String,
        val postNumber: Long,
        val sort: String,
    ) : ThreadEffect

    /** 丢弃进行中的树形请求（切回平铺时），结果不会再写回状态。 */
    data object CancelNestedLoads : ThreadEffect

    /** 本主题内搜索；[term] 是提交时的关键词，用于丢弃过期的结果。 */
    data class SearchInTopic(
        val topicId: String,
        val term: String,
        val token: PageToken? = null,
        val append: Boolean = false,
    ) : ThreadEffect
    data class SaveDraft(val topicId: String, val text: String) : ThreadEffect
    data class DiscardDraft(val topicId: String) : ThreadEffect
    data class SendReply(val draft: ReplyDraft) : ThreadEffect
    data class SetLike(val topicId: String, val postId: String, val liked: Boolean) : ThreadEffect

    /** 楼中楼 like; [replyId] is the sub-post id the source's `obj_type=2` call wants. */
    data class SetNestedLike(
        val topicId: String,
        val replyId: String,
        val liked: Boolean,
    ) : ThreadEffect
    data class SetSaved(val postId: String, val saved: Boolean) : ThreadEffect

    /** 稍后读 pointer write; [title] and [excerpt] are the topic's own words. */
    data class SaveReadLater(
        val sourceId: String,
        val topicId: String,
        val title: String,
        val excerpt: String? = null,
        val url: String? = null,
    ) : ThreadEffect

    /** Writes the NMB cloud subscription (`addFeed`/`delFeed`) for the open topic. */
    data class SetSubscription(val topicId: String, val subscribed: Boolean) : ThreadEffect
    /** Fetches one `>>No.N` reference through the source's reference endpoint. */
    data class LoadReference(val refId: Long) : ThreadEffect
    data class CopyText(val text: String) : ThreadEffect
    data class ShareThread(val title: String, val link: String) : ThreadEffect

    /**
     * Open [url] in the platform browser (在浏览器打开 / 查看原帖).
     *
     * The port is fire-and-forget, so the UI never claims the browser opened; the only
     * refusal it can report is the blank URL, and the reducer already refuses that.
     */
    data class OpenExternal(val url: String) : ThreadEffect

    /** 写入关注级别（`TopicTrackingConnector.setNotificationLevel`）。 */
    data class SetWatchLevel(
        val sourceId: String,
        val topicId: String,
        val level: ThreadWatchLevel,
    ) : ThreadEffect

    /** 标记未读：服务器侧重置已读位置，并清掉本地访问时间。 */
    data class MarkTopicUnread(
        val sourceId: String,
        val topicId: String,
    ) : ThreadEffect
    /** Fetch the site's own flag reasons for the open report picker. */
    data class LoadReportReasons(val postId: String) : ThreadEffect

    /** Submit the reader's chosen reason and optional message. */
    data class SubmitReportPost(
        val postId: String,
        val reasonId: Int?,
        val message: String? = null,
    ) : ThreadEffect
    data class DeletePost(val postId: String) : ThreadEffect
    /** `PostActionConnector.recoverPost`; a source without the endpoint fails honestly. */
    data class RecoverPost(val postId: String) : ThreadEffect
    data class BlockAuthor(val authorId: String, val authorName: String) : ThreadEffect

    /** Write the POST-scoped rule through the local block store. */
    data class BlockPost(val sourceId: String, val postId: String) : ThreadEffect
    data class EditPost(
        val topicId: String,
        val postId: String,
        val text: String,
    ) : ThreadEffect
    data object PickAttachment : ThreadEffect

    data object PickMedia : ThreadEffect

    data object LoadComposerPhrases : ThreadEffect

    data class SaveComposerPhrases(val library: ComposerPhraseLibrary) : ThreadEffect

    data class SearchComposerPeople(val sourceId: String, val query: String) : ThreadEffect

    data class SearchComposerTags(val sourceId: String, val query: String) : ThreadEffect
    data class MarkRead(
        val sourceId: String,
        val topicId: String,
        val postIds: Set<String>,
    ) : ThreadEffect
    data class Notify(val message: String) : ThreadEffect
    data class VotePoll(
        val topicId: String,
        val postId: String,
        val pollName: String,
        val optionIds: List<String>,
    ) : ThreadEffect

    data class SetReaction(
        val topicId: String,
        val postId: String,
        val reaction: String,
        val previous: String? = null,
    ) : ThreadEffect

    /** Load the who-reacted groups of one post. */
    data class LoadReactionUsers(val topicId: String, val postId: String) : ThreadEffect

    /** Tieba 踩 one floor; the ack carries no count, so the reader only marks the action. */
    data class SetPostDownvote(val topicId: String, val postId: String) : ThreadEffect

    /** Cast/withdraw the topic upvote; [voted] is the desired state, not the old one. */
    data class SetTopicVote(
        val topicId: String,
        val voted: Boolean,
        val previous: ThreadTopicVote? = null,
    ) : ThreadEffect

    /** Load the topic's voter list (`GET /voting/who`). */
    data class LoadTopicVoters(val topicId: String) : ThreadEffect

    /** Load one Q&A answer's voters (`GET /post_voting/voters?post_id=`). */
    data class LoadQaVoters(val topicId: String, val postId: String) : ThreadEffect

    /** Load one page of Q&A comments; [lastCommentId] 0 starts at the first page. */
    data class LoadQaComments(
        val topicId: String,
        val postId: String,
        val lastCommentId: Long,
        val append: Boolean,
    ) : ThreadEffect

    /** Create one Q&A comment with the reader's raw markdown. */
    data class CreateQaComment(
        val topicId: String,
        val postId: String,
        val raw: String,
    ) : ThreadEffect

    /** Like / unlike one Q&A comment. */
    data class VoteQaComment(
        val topicId: String,
        val postId: String,
        val commentId: Long,
        val vote: Boolean,
    ) : ThreadEffect

    /** 认领话题；成功后本地把指派人记成当前用户。 */
    data class ClaimTopic(val topicId: String) : ThreadEffect

    /** 取消指派。 */
    data class ReleaseTopic(val topicId: String) : ThreadEffect

    /** 接受或撤销 [postId] 的约定。 */
    data class SetPolicy(
        val topicId: String,
        val postId: String,
        val accepted: Boolean,
    ) : ThreadEffect

    data class SetAcceptedAnswer(
        val topicId: String,
        val postId: String,
        val accepted: Boolean,
    ) : ThreadEffect

    /**
     * Send one post vote (`direction` null = withdraw). [previous] travels with the effect so
     * a failure hands back the exact value instead of re-deriving it.
     */
    data class SetPostVote(
        val topicId: String,
        val postId: String,
        val direction: Int?,
        val previous: PostVoting?,
    ) : ThreadEffect

    // --- boosts ------------------------------------------------------------------------------
    /** Create a boost on [postId] with the composer's raw text. */
    data class CreateBoost(val postId: String, val raw: String) : ThreadEffect

    data class DeleteBoost(val postId: String, val boostId: String) : ThreadEffect

    data class FlagBoost(
        val postId: String,
        val boostId: String,
        val flagTypeId: Int,
        val message: String? = null,
    ) : ThreadEffect

    /** Fetch the site's own flag reasons for the boost flag sheet. */
    data object LoadBoostFlagReasons : ThreadEffect
}
