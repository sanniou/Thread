package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.forum.Comment
import androidx.paging.PagingData
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TopicDetailReducerTest {

    private val metadata = testTopicMetadata(totalPages = 7)

    @Test
    fun loadRequestChangeUpdatesFiltersAndPage() {
        val state = TopicDetailUiState()

        val next = TopicDetailReducer.reduce(
            state,
            TopicDetailAction.LoadRequestChanged(
                isPoOnly = true,
                isReverse = true,
                currentPage = 3,
            ),
        )

        assertTrue(next.isPoOnlyMode)
        assertTrue(next.isReverseOrder)
        assertEquals(3, next.currentPage)
    }

    @Test
    fun metadataLoadingReplacesTheSurfaceWithLoading() {
        val state = TopicDetailUiState(topicWrapper = UiStateWrapper.Success(metadata))

        val next = TopicDetailReducer.reduce(state, TopicDetailAction.MetadataLoading)

        assertEquals(UiStateWrapper.Loading, next.topicWrapper)
    }

    @Test
    fun metadataLoadedPublishesMetadataAndTotalPages() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.MetadataLoaded(metadata),
        )

        assertEquals(UiStateWrapper.Success(metadata), next.topicWrapper)
        assertEquals(7, next.totalPages)
    }

    @Test
    fun metadataWithoutTotalPagesFallsBackToOnePage() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(totalPages = 9),
            TopicDetailAction.MetadataLoaded(metadata.copy(totalPages = null)),
        )

        assertEquals(1, next.totalPages)
    }

    @Test
    fun metadataFailureReplacesPreviousContentWithError() {
        val error = AppError(message = "boom")

        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(topicWrapper = UiStateWrapper.Success(metadata)),
            TopicDetailAction.MetadataFailed(error),
        )

        assertEquals(UiStateWrapper.Error(error), next.topicWrapper)
    }

    @Test
    fun forumNameChangeIsApplied() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.ForumNameChanged("测试吧"),
        )

        assertEquals("测试吧", next.forumName)
    }

    @Test
    fun openingSubCommentsResetsPagingAndShowsLoading() {
        val state = TopicDetailUiState(
            showSubCommentsDialog = false,
            subCommentsPage = 4,
            subCommentsHasMore = true,
            isLoadingMoreSubComments = true,
            subCommentsWrapper = UiStateWrapper.Success(testComments(3)),
        )

        val next = TopicDetailReducer.reduce(
            state,
            TopicDetailAction.SubCommentsOpened("c1"),
        )

        assertTrue(next.showSubCommentsDialog)
        assertEquals("c1", next.activeCommentId)
        assertEquals(1, next.subCommentsPage)
        assertEquals(false, next.subCommentsHasMore)
        assertEquals(false, next.isLoadingMoreSubComments)
        assertEquals(UiStateWrapper.Loading, next.subCommentsWrapper)
    }

    @Test
    fun subCommentsLoadedPublishesCommentsAndHasMore() {
        val comments = testComments(2)

        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(showSubCommentsDialog = true, activeCommentId = "c1"),
            TopicDetailAction.SubCommentsLoaded(comments, hasMore = true),
        )

        assertEquals(UiStateWrapper.Success(comments), next.subCommentsWrapper)
        assertEquals(1, next.subCommentsPage)
        assertTrue(next.subCommentsHasMore)
    }

    @Test
    fun subCommentsLoadFailurePublishesErrorWithRetry() {
        val error = AppError(message = "boom", onRetry = {})

        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(subCommentsWrapper = UiStateWrapper.Success(testComments(1))),
            TopicDetailAction.SubCommentsLoadFailed(error),
        )

        assertEquals(UiStateWrapper.Error(error), next.subCommentsWrapper)
    }

    @Test
    fun appendStartedSetsLoadingFlag() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.SubCommentsAppendStarted,
        )

        assertTrue(next.isLoadingMoreSubComments)
    }

    @Test
    fun appendedCommentsReplaceListAndAdvancePage() {
        val comments = testComments(4)

        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(isLoadingMoreSubComments = true),
            TopicDetailAction.SubCommentsAppended(comments, page = 2, hasMore = false),
        )

        assertEquals(UiStateWrapper.Success(comments), next.subCommentsWrapper)
        assertEquals(2, next.subCommentsPage)
        assertEquals(false, next.subCommentsHasMore)
        assertEquals(false, next.isLoadingMoreSubComments)
    }

    @Test
    fun appendFailureClearsLoadingButKeepsContent() {
        val comments = testComments(2)
        val state = TopicDetailUiState(
            isLoadingMoreSubComments = true,
            subCommentsWrapper = UiStateWrapper.Success(comments),
        )

        val next = TopicDetailReducer.reduce(state, TopicDetailAction.SubCommentsAppendFailed)

        assertEquals(false, next.isLoadingMoreSubComments)
        assertEquals(UiStateWrapper.Success(comments), next.subCommentsWrapper)
    }

    @Test
    fun dismissingSubCommentsHidesDialogButKeepsActiveComment() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(showSubCommentsDialog = true, activeCommentId = "c1"),
            TopicDetailAction.SubCommentsDismissed,
        )

        assertEquals(false, next.showSubCommentsDialog)
        assertEquals("c1", next.activeCommentId)
    }

    @Test
    fun subscriptionStatusAndTogglingAreApplied() {
        val subscribed = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.SubscriptionChanged(true),
        )
        assertTrue(subscribed.isSubscribed)

        val toggling = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.SubscriptionToggling(true),
        )
        assertTrue(toggling.isTogglingSubscription)
    }

    @Test
    fun reactingFlagIsApplied() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.Reacting(true),
        )

        assertTrue(next.isReacting)
    }

    @Test
    fun reportOpenedAndDismissedTrackDialogAndTarget() {
        val opened = TopicDetailReducer.reduce(
            TopicDetailUiState(supportsReport = true),
            TopicDetailAction.ReportOpened("post-1"),
        )
        assertTrue(opened.showReportDialog)
        assertEquals("post-1", opened.reportTargetPostId)

        val dismissed = TopicDetailReducer.reduce(opened, TopicDetailAction.ReportDismissed)
        assertEquals(false, dismissed.showReportDialog)
        // Dismiss keeps the target until the flow completes, as before.
        assertEquals("post-1", dismissed.reportTargetPostId)
    }

    @Test
    fun reportHandledClearsDialogTargetAndSubmitting() {
        val state = TopicDetailUiState(
            showReportDialog = true,
            reportTargetPostId = "post-1",
            isSubmittingReport = true,
        )

        val next = TopicDetailReducer.reduce(state, TopicDetailAction.ReportHandled)

        assertEquals(false, next.showReportDialog)
        assertNull(next.reportTargetPostId)
        assertEquals(false, next.isSubmittingReport)
    }

    @Test
    fun repliesPagerReplacementKeepsFlowIdentity() {
        val pager = flowOf(PagingData.empty<Comment>())

        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(replies = emptyFlow()),
            TopicDetailAction.RepliesPagerChanged(pager),
        )

        assertSame(pager, next.replies)
    }

    @Test
    fun reducerDoesNotMutateTheInputState() {
        val state = TopicDetailUiState()
        val pager = flowOf(PagingData.empty<Comment>())

        val next = TopicDetailReducer.reduce(state, TopicDetailAction.RepliesPagerChanged(pager))

        assertNotSame(pager, state.replies)
        assertSame(pager, next.replies)
    }

    @Test
    fun reportSubmittingFlagIsApplied() {
        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.ReportSubmitting(true),
        )

        assertTrue(next.isSubmittingReport)
    }

    @Test
    fun relatedPagerReplacesTheStateFieldByIdentity() {
        val pager = flowOf(PagingData.empty<RelatedContent>())

        val next = TopicDetailReducer.reduce(
            TopicDetailUiState(),
            TopicDetailAction.RelatedPagingChanged(pager),
        )

        assertSame(pager, next.related)
    }
}