package ai.saniou.forum.workflow.forumdetail

import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.thread.domain.model.forum.ForumDetail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ForumDetailUiStateTest {

    private val detail = ForumDetail(channelId = "42", forumName = "测试吧")

    @Test
    fun unsupportedSourceShowsNoSourceEmptyState() {
        val state = ForumDetailContract.State(
            isSupported = false,
            isLoading = false,
            detail = detail,
        ).toThreadUiState(onRetry = {})

        val empty = assertIs<ThreadUiState.Empty>(state)
        assertEquals(ThreadEmptyReason.NoSource, empty.reason)
    }

    @Test
    fun firstLoadFailureShowsRetryableError() {
        var retried = 0
        val state = ForumDetailContract.State(
            isLoading = false,
            errorMessage = "加载失败",
        ).toThreadUiState(onRetry = { retried++ })

        val error = assertIs<ThreadUiState.Error>(state)
        assertEquals("加载失败", error.error.message)
        error.onRetry?.invoke()
        assertEquals(1, retried)
    }

    @Test
    fun loadingThenContentKeepsLoadedValue() {
        assertIs<ThreadUiState.Loading>(
            ForumDetailContract.State(isLoading = true).toThreadUiState(onRetry = {}),
        )
        val content = assertIs<ThreadUiState.Content<ForumDetail>>(
            ForumDetailContract.State(
                isLoading = false,
                detail = detail,
            ).toThreadUiState(onRetry = {}),
        )
        assertEquals("测试吧", content.value.forumName)
    }

    @Test
    fun emptyPayloadWithNoErrorFallsBackToNoData() {
        val state = ForumDetailContract.State(isLoading = false).toThreadUiState(onRetry = {})

        assertEquals(ThreadEmptyReason.NoData, assertIs<ThreadUiState.Empty>(state).reason)
        assertNull(errorOf(state))
    }

    private fun errorOf(state: ThreadUiState<ForumDetail>) =
        (state as? ThreadUiState.Error)?.error
}
