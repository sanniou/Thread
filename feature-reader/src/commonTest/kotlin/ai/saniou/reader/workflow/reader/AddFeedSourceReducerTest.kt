package ai.saniou.reader.workflow.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AddFeedSourceReducerTest {

    @Test
    fun initialEditModeOpensConfirmationWithTheSource() {
        val source = testFeedSource("existing")

        val state = AddFeedSourceUiState.initial(source)

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, state.step)
        assertEquals(source, state.source)
        assertEquals(source.url, state.url)
    }

    @Test
    fun analysisStartedMovesToAnalyzingAndClearsTheError() {
        val next = AddFeedSourceReducer.reduce(
            AddFeedSourceUiState(error = "old"),
            AddFeedSourceAction.AnalysisStarted("https://example.com/feed.rss"),
        )

        assertEquals(AddFeedSourceUiState.Step.ANALYZING, next.step)
        assertEquals("https://example.com/feed.rss", next.url)
        assertNull(next.error)
    }

    @Test
    fun analysisFailureKeepsTheUrlForRetry() {
        val next = AddFeedSourceReducer.reduce(
            AddFeedSourceUiState(step = AddFeedSourceUiState.Step.ANALYZING),
            AddFeedSourceAction.AnalysisFailed("https://example.com", "invalid"),
        )

        assertEquals(AddFeedSourceUiState.Step.ANALYSIS_FAILED, next.step)
        assertEquals("https://example.com", next.url)
        assertEquals("invalid", next.error)
    }

    @Test
    fun confirmingASourceMovesToTheConfirmationStep() {
        val source = testFeedSource("new")

        val next = AddFeedSourceReducer.reduce(
            AddFeedSourceUiState(error = "old"),
            AddFeedSourceAction.SourceConfirmed(source),
        )

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, next.step)
        assertEquals(source, next.source)
        assertEquals(source.url, next.url)
        assertNull(next.error)
    }

    @Test
    fun selectingADiscoveredSourceConfirmsIt() {
        val source = testFeedSource("picked")

        val next = AddFeedSourceReducer.reduce(
            AddFeedSourceUiState(step = AddFeedSourceUiState.Step.SELECT_SOURCE),
            AddFeedSourceAction.SourceSelected(source),
        )

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, next.step)
        assertEquals(source, next.source)
    }

    @Test
    fun backResetsTheWizard() {
        val state = AddFeedSourceUiState(
            step = AddFeedSourceUiState.Step.CONFIRM_SOURCE,
            url = "https://example.com",
            source = testFeedSource("x"),
            error = "old",
        )

        val next = AddFeedSourceReducer.reduce(state, AddFeedSourceAction.BackToInput)

        assertEquals(AddFeedSourceUiState.Step.ENTER_URL, next.step)
        assertEquals("", next.url)
        assertNull(next.source)
        assertNull(next.error)
    }
}
