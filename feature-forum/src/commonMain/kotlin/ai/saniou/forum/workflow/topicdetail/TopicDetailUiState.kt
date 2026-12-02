package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable UI state of the TopicDetail screen.
 *
 * The state is split into four orchestration concerns (replies, metadata, engagement and
 * reactions) but assembled into this one object by [TopicDetailStore]. Every transition is
 * produced by [TopicDetailReducer]; holders never mutate it in place.
 *
 * @property topicWrapper main-post metadata surface (the only Loading/Error gate of the page)
 * @property subCommentsWrapper sub-comment sheet content
 * @property showSubCommentsDialog whether the sub-comment sheet is open
 * @property activeCommentId comment whose sub-comments are shown
 * @property replies paging source for the reply list
 * @property related related-content pager for the topic; replaced once by the related holder
 * @property totalPages total page count reported by the source (1 when unknown)
 * @property currentPage page the reply pager was created for
 * @property isSubscribed whether the current subscription key contains this topic
 * @property forumName channel/forum display name
 * @property lastReadCommentId anchor used for the one-shot last-read scroll
 * @property isPoOnlyMode "only the original poster" filter
 * @property isReverseOrder reverse reply ordering
 * @property isTogglingSubscription subscription mutation in flight
 * @property isReacting vote mutation in flight
 * @property subCommentsPage last loaded sub-comment page
 * @property subCommentsHasMore whether another sub-comment page may exist
 * @property isLoadingMoreSubComments sub-comment append in flight
 * @property supportsReport whether the source supports non-admin reports
 * @property showReportDialog report reason chooser visibility
 * @property reportTargetPostId post id being reported
 * @property isSubmittingReport report preparation in flight
 */
data class TopicDetailUiState(
    val topicWrapper: UiStateWrapper<TopicMetadata> = UiStateWrapper.Loading,
    val subCommentsWrapper: UiStateWrapper<List<Comment>> = UiStateWrapper.Loading,
    val showSubCommentsDialog: Boolean = false,
    val activeCommentId: String? = null,
    val replies: Flow<PagingData<Comment>> = emptyFlow(),
    val related: Flow<PagingData<RelatedContent>> = emptyFlow(),
    val totalPages: Int = 1,
    val currentPage: Int = 1,
    val isSubscribed: Boolean = false,
    val forumName: String = "",
    val lastReadCommentId: String? = null,
    val isPoOnlyMode: Boolean = false,
    val isReverseOrder: Boolean = false,
    val isTogglingSubscription: Boolean = false,
    val isReacting: Boolean = false,
    val subCommentsPage: Int = 1,
    val subCommentsHasMore: Boolean = false,
    val isLoadingMoreSubComments: Boolean = false,
    val supportsReport: Boolean = false,
    val showReportDialog: Boolean = false,
    /** Post id being reported (main post when reporting the topic). */
    val reportTargetPostId: String? = null,
    val isSubmittingReport: Boolean = false,
)