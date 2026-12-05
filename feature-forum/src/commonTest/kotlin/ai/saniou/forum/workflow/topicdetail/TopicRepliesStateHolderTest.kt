package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.thread.GetSubCommentsUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicCommentsPagerUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastReadCommentIdUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TopicRepliesStateHolderTest {

    @Test
    fun initialRequestUsesFirstPageAndDefaultFilters() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)

        observeReplies(holder)
        runCurrent()

        assertEquals(
            listOf(PagerCall(TEST_SOURCE_ID, TEST_TOPIC_ID, isPoOnly = false, isReverse = false, startPage = 1)),
            repository.pagerCalls,
        )
        assertEquals(1, holder.state.value.currentPage)
    }

    @Test
    fun jumpToPageKeepsFiltersAndRebuildsPager() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        observeReplies(holder)
        runCurrent()

        holder.onEvent(Event.JumpToPage(3))
        runCurrent()

        assertEquals(3, holder.state.value.currentPage)
        assertEquals(
            PagerCall(TEST_SOURCE_ID, TEST_TOPIC_ID, isPoOnly = false, isReverse = false, startPage = 3),
            repository.pagerCalls.last(),
        )
    }

    @Test
    fun jumpToNonPositivePageIsIgnored() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        observeReplies(holder)
        runCurrent()

        holder.onEvent(Event.JumpToPage(0))
        holder.onEvent(Event.JumpToPage(-2))
        runCurrent()

        assertEquals(1, holder.state.value.currentPage)
        assertEquals(1, repository.pagerCalls.size)
    }

    @Test
    fun poOnlyToggleReturnsToFirstPage() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        observeReplies(holder)
        runCurrent()
        holder.onEvent(Event.JumpToPage(4))
        runCurrent()

        holder.onEvent(Event.TogglePoOnlyMode)
        runCurrent()

        assertTrue(holder.state.value.isPoOnlyMode)
        assertEquals(1, holder.state.value.currentPage)
        assertEquals(
            PagerCall(TEST_SOURCE_ID, TEST_TOPIC_ID, isPoOnly = true, isReverse = false, startPage = 1),
            repository.pagerCalls.last(),
        )
    }

    @Test
    fun reverseToggleReturnsToFirstPageAndKeepsPoOnly() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        observeReplies(holder)
        runCurrent()
        holder.onEvent(Event.TogglePoOnlyMode)
        runCurrent()
        holder.onEvent(Event.JumpToPage(2))
        runCurrent()

        holder.onEvent(Event.ToggleReverseOrder)
        runCurrent()

        assertTrue(holder.state.value.isReverseOrder)
        assertTrue(holder.state.value.isPoOnlyMode)
        assertEquals(1, holder.state.value.currentPage)
        assertEquals(
            PagerCall(TEST_SOURCE_ID, TEST_TOPIC_ID, isPoOnly = true, isReverse = true, startPage = 1),
            repository.pagerCalls.last(),
        )
    }

    @Test
    fun refreshResetsPagingToFirstPage() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)
        observeReplies(holder)
        runCurrent()
        holder.onEvent(Event.JumpToPage(3))
        runCurrent()

        holder.onEvent(Event.Refresh)
        runCurrent()

        assertEquals(1, holder.state.value.currentPage)
        assertEquals(1, repository.pagerCalls.last().startPage)
    }

    @Test
    fun subCommentsSuccessPublishesCommentsAndAllowsMoreWhenTheSourceSaysSo() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { Result.success(subPage(testComments(10), hasMore = true)) }
        }
        val holder = createHolder(repository)

        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        val state = holder.state.value
        assertTrue(state.showSubCommentsDialog)
        assertEquals("c1", state.activeCommentId)
        assertEquals(10, (state.subCommentsWrapper as UiStateWrapper.Success).value.size)
        assertEquals(1, state.subCommentsPage)
        assertTrue(state.subCommentsHasMore)
        assertFalse(state.isLoadingMoreSubComments)
    }

    @Test
    fun sourceDeclaredLastPageDisablesLoadMore() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { Result.success(subPage(testComments(3), hasMore = false)) }
        }
        val holder = createHolder(repository)

        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        assertFalse(holder.state.value.subCommentsHasMore)
    }

    /**
     * The regression this replaced the `size >= 10` heuristic for: a page that is exactly
     * full but is the last one must not enable load-more (Tieba reports
     * `current_page == total_page`, so the source says `hasMore = false`).
     */
    @Test
    fun fullLastPageDoesNotEnableLoadMore() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { Result.success(subPage(testComments(10), hasMore = false)) }
        }
        val holder = createHolder(repository)

        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        assertEquals(10, (holder.state.value.subCommentsWrapper as UiStateWrapper.Success).value.size)
        assertFalse(holder.state.value.subCommentsHasMore)
    }

    @Test
    fun subCommentsFailureExposesRetryThatReloadsTheSameComment() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { Result.failure(IllegalStateException("boom")) }
        }
        val holder = createHolder(repository)

        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        val error = (holder.state.value.subCommentsWrapper as UiStateWrapper.Error).error
        assertNotNull(error.onRetry)

        repository.subCommentsHandler = { Result.success(subPage(testComments(2))) }
        error.onRetry!!.invoke()
        runCurrent()

        assertTrue(holder.state.value.subCommentsWrapper is UiStateWrapper.Success)
        assertEquals(
            listOf(
                SubCommentsCall(TEST_SOURCE_ID, TEST_TOPIC_ID, "c1", 1),
                SubCommentsCall(TEST_SOURCE_ID, TEST_TOPIC_ID, "c1", 1),
            ),
            repository.subCommentsCalls,
        )
    }

    @Test
    fun staleSubCommentsResponseDoesNotOverwriteNewerComment() = runTest {
        val first = CompletableDeferred<Result<SubCommentPage>>()
        val second = CompletableDeferred<Result<SubCommentPage>>()
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { call ->
                if (call.commentId == "c1") first.await() else second.await()
            }
        }
        val holder = createHolder(repository)

        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()
        holder.onEvent(Event.ShowSubComments("c2"))
        runCurrent()

        second.complete(Result.success(subPage(listOf(testComment("c2-reply")))))
        runCurrent()
        assertEquals("c2", holder.state.value.activeCommentId)
        assertEquals(
            listOf("c2-reply"),
            (holder.state.value.subCommentsWrapper as UiStateWrapper.Success).value.map { it.id },
        )

        first.complete(Result.success(subPage(listOf(testComment("c1-reply")))))
        runCurrent()

        assertEquals("c2", holder.state.value.activeCommentId)
        assertEquals(
            listOf("c2-reply"),
            (holder.state.value.subCommentsWrapper as UiStateWrapper.Success).value.map { it.id },
        )
    }

    @Test
    fun loadMoreAppendsNextPageAndAdvancesPage() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { call ->
                if (call.page == 1) {
                    Result.success(subPage(testComments(10), hasMore = true))
                } else {
                    Result.success(subPage(listOf(testComment("extra-1"), testComment("extra-2"))))
                }
            }
        }
        val holder = createHolder(repository)
        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        holder.onEvent(Event.LoadMoreSubComments)
        runCurrent()

        val state = holder.state.value
        assertEquals(12, (state.subCommentsWrapper as UiStateWrapper.Success).value.size)
        assertEquals(2, state.subCommentsPage)
        assertFalse(state.subCommentsHasMore)
        assertFalse(state.isLoadingMoreSubComments)
    }

    @Test
    fun loadMoreIsIgnoredWhileAlreadyLoadingOrWithoutMore() = runTest {
        val pageTwo = CompletableDeferred<Result<SubCommentPage>>()
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { call ->
                if (call.page == 1) {
                    Result.success(subPage(testComments(10), hasMore = true))
                } else {
                    pageTwo.await()
                }
            }
        }
        val holder = createHolder(repository)
        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        holder.onEvent(Event.LoadMoreSubComments)
        runCurrent()
        holder.onEvent(Event.LoadMoreSubComments)
        runCurrent()

        assertEquals(2, repository.subCommentsCalls.size)
        assertTrue(holder.state.value.isLoadingMoreSubComments)

        pageTwo.complete(Result.success(subPage(listOf(testComment("extra")), hasMore = false)))
        runCurrent()

        holder.onEvent(Event.LoadMoreSubComments)
        runCurrent()
        // The source declared the last page; a short page is not the signal any more.
        assertEquals(2, repository.subCommentsCalls.size)
        assertFalse(holder.state.value.subCommentsHasMore)
    }

    @Test
    fun loadMoreFailureClearsLoadingAndEmitsMessage() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { call ->
                if (call.page == 1) {
                    Result.success(subPage(testComments(10), hasMore = true))
                } else {
                    Result.failure(IllegalStateException("boom"))
                }
            }
        }
        val store = TopicDetailStore()
        val effects = collectEffects(store)
        val holder = createHolder(repository, store = store)
        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        holder.onEvent(Event.LoadMoreSubComments)
        runCurrent()

        assertFalse(holder.state.value.isLoadingMoreSubComments)
        assertEquals(
            listOf(
                TopicDetailEffect.ShowMessage(
                    TopicDetailMessage.LoadMoreSubCommentsFailed("boom"),
                ),
            ),
            effects,
        )
    }

    @Test
    fun blockedSubCommentsAreFilteredFromTheSheet() = runTest {
        val blockRepository = FakeContentBlockRepository().apply {
            blocks.value = listOf(
                ContentBlock(type = ContentBlockType.KEYWORD, keywords = listOf("spam")),
            )
        }
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = {
                Result.success(
                    subPage(
                        listOf(
                            testComment("clean", content = "hello"),
                            testComment("blocked", content = "buy spam now"),
                        ),
                    ),
                )
            }
        }
        val holder = createHolder(repository, blockRepository = blockRepository)
        runCurrent()

        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        assertEquals(
            listOf("clean"),
            (holder.state.value.subCommentsWrapper as UiStateWrapper.Success).value.map { it.id },
        )
    }

    @Test
    fun hideSubCommentsOnlyHidesTheDialog() = runTest {
        val repository = FakeTopicRepository().apply {
            subCommentsHandler = { Result.success(subPage(testComments(1))) }
        }
        val holder = createHolder(repository)
        holder.onEvent(Event.ShowSubComments("c1"))
        runCurrent()

        holder.onEvent(Event.HideSubComments)
        runCurrent()

        assertFalse(holder.state.value.showSubCommentsDialog)
        assertEquals("c1", holder.state.value.activeCommentId)
    }

    @Test
    fun retrySubCommentsWithoutActiveCommentIsIgnored() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)

        holder.onEvent(Event.RetrySubCommentsLoad)
        runCurrent()

        assertTrue(repository.subCommentsCalls.isEmpty())
        assertNull(holder.state.value.activeCommentId)
    }

    @Test
    fun updateLastReadReplyIdPersistsNumericTopicId() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository)

        holder.onEvent(Event.UpdateLastReadReplyId("reply-7"))
        runCurrent()

        assertEquals(
            listOf(LastReadCall(TEST_SOURCE_ID, TEST_TOPIC_ID, "reply-7")),
            repository.lastReadCalls,
        )
    }

    @Test
    fun updateLastReadReplyIdIsIgnoredForNonNumericTopicId() = runTest {
        val repository = FakeTopicRepository()
        val holder = createHolder(repository, topicId = "topic-abc")

        holder.onEvent(Event.UpdateLastReadReplyId("reply-7"))
        runCurrent()

        assertTrue(repository.lastReadCalls.isEmpty())
    }

    private fun subPage(
        comments: List<Comment>,
        hasMore: Boolean = false,
    ): SubCommentPage = SubCommentPage(comments = comments, hasMore = hasMore)

    private fun TestScope.createHolder(
        repository: FakeTopicRepository,
        blockRepository: FakeContentBlockRepository = FakeContentBlockRepository(),
        topicId: String = TEST_TOPIC_ID,
        store: TopicDetailStore = TopicDetailStore(),
    ): TopicRepliesStateHolder {
        val dependencies = TopicRepliesDependencies(
            sourceId = TEST_SOURCE_ID,
            topicId = topicId,
            getTopicCommentsPager = GetTopicCommentsPagerUseCase(repository),
            getSubComments = GetSubCommentsUseCase(repository),
            observeContentBlocks = ObserveContentBlocksUseCase(blockRepository),
            updateLastReadCommentId = UpdateTopicLastReadCommentIdUseCase(repository),
        )
        return TopicRepliesStateHolder(dependencies, store, backgroundScope)
    }
}