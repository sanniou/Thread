package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/**
 * Everything that can happen to TopicDetail, including async completions. User intents
 * ([TopicDetailContract.Event]) are mapped to these actions by the state holders.
 */
sealed interface TopicDetailAction {
    data class RepliesPagerChanged(val pagingData: Flow<PagingData<Comment>>) : TopicDetailAction

    /** The related-content pager was created for this topic. */
    data class RelatedPagingChanged(val pagingData: Flow<PagingData<RelatedContent>>) :
        TopicDetailAction

    /** The reply pager request changed (filters and/or page); mirrored into the UI state. */
    data class LoadRequestChanged(
        val isPoOnly: Boolean,
        val isReverse: Boolean,
        val currentPage: Int,
    ) : TopicDetailAction

    data object MetadataLoading : TopicDetailAction
    data class MetadataLoaded(val metadata: TopicMetadata) : TopicDetailAction
    data class MetadataFailed(val error: AppError) : TopicDetailAction
    data class ForumNameChanged(val forumName: String) : TopicDetailAction

    data class SubCommentsOpened(val commentId: String) : TopicDetailAction
    data class SubCommentsLoaded(
        val comments: List<Comment>,
        val hasMore: Boolean,
    ) : TopicDetailAction

    data class SubCommentsLoadFailed(val error: AppError) : TopicDetailAction
    data object SubCommentsAppendStarted : TopicDetailAction
    data class SubCommentsAppended(
        val comments: List<Comment>,
        val page: Int,
        val hasMore: Boolean,
    ) : TopicDetailAction

    data object SubCommentsAppendFailed : TopicDetailAction
    data object SubCommentsDismissed : TopicDetailAction

    data class SubscriptionChanged(val isSubscribed: Boolean) : TopicDetailAction
    data class SubscriptionToggling(val isToggling: Boolean) : TopicDetailAction
    data class Reacting(val isReacting: Boolean) : TopicDetailAction

    data class ReportOpened(val postId: String) : TopicDetailAction
    data object ReportDismissed : TopicDetailAction
    data class ReportSubmitting(val isSubmitting: Boolean) : TopicDetailAction
    data object ReportHandled : TopicDetailAction
}

/**
 * Pure, synchronous state transitions for TopicDetail.
 *
 * No coroutines, repositories, resources or Compose here: given the same state and action the
 * result is always identical. Async work and effects stay in the state holders.
 */
object TopicDetailReducer {

    fun reduce(state: TopicDetailUiState, action: TopicDetailAction): TopicDetailUiState =
        when (action) {
            is TopicDetailAction.RepliesPagerChanged -> state.copy(replies = action.pagingData)

            is TopicDetailAction.RelatedPagingChanged -> state.copy(related = action.pagingData)

            is TopicDetailAction.LoadRequestChanged -> state.copy(
                isPoOnlyMode = action.isPoOnly,
                isReverseOrder = action.isReverse,
                currentPage = action.currentPage,
            )

            TopicDetailAction.MetadataLoading -> state.copy(topicWrapper = UiStateWrapper.Loading)

            is TopicDetailAction.MetadataLoaded -> state.copy(
                topicWrapper = UiStateWrapper.Success(action.metadata),
                totalPages = action.metadata.totalPages ?: 1,
            )

            is TopicDetailAction.MetadataFailed -> state.copy(
                topicWrapper = UiStateWrapper.Error(action.error),
            )

            is TopicDetailAction.ForumNameChanged -> state.copy(forumName = action.forumName)

            is TopicDetailAction.SubCommentsOpened -> state.copy(
                showSubCommentsDialog = true,
                activeCommentId = action.commentId,
                subCommentsPage = 1,
                subCommentsHasMore = false,
                isLoadingMoreSubComments = false,
                subCommentsWrapper = UiStateWrapper.Loading,
            )

            is TopicDetailAction.SubCommentsLoaded -> state.copy(
                subCommentsWrapper = UiStateWrapper.Success(action.comments),
                subCommentsPage = 1,
                subCommentsHasMore = action.hasMore,
            )

            is TopicDetailAction.SubCommentsLoadFailed -> state.copy(
                subCommentsWrapper = UiStateWrapper.Error(action.error),
            )

            TopicDetailAction.SubCommentsAppendStarted -> state.copy(
                isLoadingMoreSubComments = true,
            )

            is TopicDetailAction.SubCommentsAppended -> state.copy(
                isLoadingMoreSubComments = false,
                subCommentsPage = action.page,
                subCommentsHasMore = action.hasMore,
                subCommentsWrapper = UiStateWrapper.Success(action.comments),
            )

            TopicDetailAction.SubCommentsAppendFailed -> state.copy(
                isLoadingMoreSubComments = false,
            )

            TopicDetailAction.SubCommentsDismissed -> state.copy(showSubCommentsDialog = false)

            is TopicDetailAction.SubscriptionChanged -> state.copy(
                isSubscribed = action.isSubscribed,
            )

            is TopicDetailAction.SubscriptionToggling -> state.copy(
                isTogglingSubscription = action.isToggling,
            )

            is TopicDetailAction.Reacting -> state.copy(isReacting = action.isReacting)

            is TopicDetailAction.ReportOpened -> state.copy(
                showReportDialog = true,
                reportTargetPostId = action.postId,
            )

            TopicDetailAction.ReportDismissed -> state.copy(showReportDialog = false)

            is TopicDetailAction.ReportSubmitting -> state.copy(
                isSubmittingReport = action.isSubmitting,
            )

            TopicDetailAction.ReportHandled -> state.copy(
                isSubmittingReport = false,
                showReportDialog = false,
                reportTargetPostId = null,
            )
        }
}