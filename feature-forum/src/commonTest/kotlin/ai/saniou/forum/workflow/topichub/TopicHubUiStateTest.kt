package ai.saniou.forum.workflow.topichub

import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.thread.domain.model.forum.TopicHub
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TopicHubUiStateTest {

    private val hub = TopicHub(id = "500", name = "Kotlin 话题", discussCount = 12)

    @Test
    fun unsupportedSourceShowsNoSourceEmptyState() {
        val state = TopicHubContract.State(
            isSupported = false,
            isLoading = false,
        ).toThreadUiState(onRetry = {})

        assertEquals(ThreadEmptyReason.NoSource, assertIs<ThreadUiState.Empty>(state).reason)
    }

    @Test
    fun firstLoadFailureShowsRetryableError() {
        var retried = false
        val state = TopicHubContract.State(
            isLoading = false,
            errorMessage = "话题加载失败",
        ).toThreadUiState(onRetry = { retried = true })

        val error = assertIs<ThreadUiState.Error>(state)
        assertEquals("话题加载失败", error.error.message)
        error.onRetry?.invoke()
        assertEquals(true, retried)
    }

    @Test
    fun loadedHubBecomesContent() {
        val state = TopicHubContract.State(
            isLoading = false,
            hub = hub,
        ).toThreadUiState(onRetry = {})

        assertEquals(12, assertIs<ThreadUiState.Content<TopicHub>>(state).value.discussCount)
    }

    @Test
    fun loadingBeatsEmptyUntilFirstPayloadArrives() {
        assertIs<ThreadUiState.Loading>(
            TopicHubContract.State(isLoading = true).toThreadUiState(onRetry = {}),
        )
        assertEquals(
            ThreadEmptyReason.NoData,
            assertIs<ThreadUiState.Empty>(
                TopicHubContract.State(isLoading = false).toThreadUiState(onRetry = {}),
            ).reason,
        )
    }
}
