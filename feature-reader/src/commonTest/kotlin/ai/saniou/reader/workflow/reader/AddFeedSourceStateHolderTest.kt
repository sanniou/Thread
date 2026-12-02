package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AddFeedSourceStateHolderTest {

    @Test
    fun aNewWizardStartsAtTheUrlStep() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)

        assertEquals(AddFeedSourceUiState.Step.ENTER_URL, harness.state.step)
        assertEquals("", harness.state.url)
        assertNull(harness.state.source)
    }

    @Test
    fun editModeStartsOnTheConfirmationStep() = runTest {
        val source = testFeedSource("existing")
        val harness = AddFeedSourceHarness(backgroundScope, sourceToEdit = source)

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, harness.state.step)
        assertEquals(source, harness.state.source)
        assertEquals(source.url, harness.state.url)
    }

    @Test
    fun blankUrlsFailValidationWithoutAnalyzing() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)

        harness.holder.onUrlEntered("   ")
        runCurrent()

        assertEquals(AddFeedSourceUiState.Step.ANALYSIS_FAILED, harness.state.step)
        assertEquals("url-required", harness.state.error)
        assertEquals("   ", harness.state.url)
        assertTrue(harness.analyzed.isEmpty())
    }

    @Test
    fun validUrlsAreAnalyzedAndConfirmedImmediately() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)

        harness.holder.onUrlEntered("https://example.com/feed.rss")

        assertEquals(listOf("https://example.com/feed.rss"), harness.analyzed)
        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, harness.state.step)
        assertNull(harness.state.error)
        val source = requireNotNull(harness.state.source)
        assertEquals("generated-id", source.id)
        assertEquals("https://example.com/feed.rss", source.url)
        assertEquals("feed", source.name)
        assertEquals(FeedType.RSS, source.type)
        assertTrue(source.autoRefresh)
        assertEquals(3600000L, source.refreshInterval)
    }

    @Test
    fun theAnalyzerDecidesTheFeedType() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)

        harness.holder.onUrlEntered("https://example.com/feed.json")
        assertEquals(FeedType.JSON, harness.state.source?.type)

        harness.holder.onUrlEntered("https://example.com/index.html")
        assertEquals(FeedType.HTML, harness.state.source?.type)
    }

    @Test
    fun retryingAfterValidationFailureCanSucceed() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)

        harness.holder.onUrlEntered("")
        runCurrent()
        assertEquals(AddFeedSourceUiState.Step.ANALYSIS_FAILED, harness.state.step)

        harness.holder.onUrlEntered("https://example.com/feed.rss")
        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, harness.state.step)
        assertNull(harness.state.error)
    }

    @Test
    fun backReturnsToTheInputStepAndDropsTheDraft() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)
        harness.holder.onUrlEntered("https://example.com/feed.rss")

        harness.holder.onBack()

        assertEquals(AddFeedSourceUiState.Step.ENTER_URL, harness.state.step)
        assertNull(harness.state.source)
        assertEquals("", harness.state.url)
    }

    @Test
    fun selectingADiscoveredSourceConfirmsIt() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)
        val source = testFeedSource("picked")

        harness.holder.onSourceSelected(source)

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, harness.state.step)
        assertEquals(source, harness.state.source)
    }

    @Test
    fun confirmingKeepsTheConfirmedSource() = runTest {
        val harness = AddFeedSourceHarness(backgroundScope)
        val source = testFeedSource("picked")

        harness.holder.onConfirm(source)

        assertEquals(AddFeedSourceUiState.Step.CONFIRM_SOURCE, harness.state.step)
        assertEquals(source, harness.state.source)
    }

    @Test
    fun theViewModelDelegatesConfirmationToTheSaveCallback() = runTest {
        val saved = mutableListOf<FeedSource>()
        val viewModel = AddFeedSourceViewModel(scope = backgroundScope)
        val source = testFeedSource("picked")

        viewModel.onConfirm(source) { saved += source }

        assertEquals(listOf(source), saved)
        assertEquals(source, viewModel.uiState.value.source)
    }
}

internal fun testFeedSource(id: String) = FeedSource(
    id = id,
    name = "name-$id",
    url = "https://example.com/$id.rss",
    type = FeedType.RSS,
)

private class AddFeedSourceHarness(
    scope: CoroutineScope,
    sourceToEdit: FeedSource? = null,
) {
    val analyzed = mutableListOf<String>()

    val holder = AddFeedSourceStateHolder(
        dependencies = AddFeedSourceDependencies(
            sourceToEdit = sourceToEdit,
            analyzeUrl = { url ->
                analyzed += url
                when {
                    url.endsWith(".rss") || url.endsWith(".xml") -> FeedType.RSS
                    url.endsWith(".json") -> FeedType.JSON
                    else -> FeedType.HTML
                }
            },
            newSourceId = { "generated-id" },
            texts = AddFeedSourceTextResolver { text ->
                when (text) {
                    AddFeedSourceText.UrlRequired -> "url-required"
                }
            },
        ),
        scope = scope,
    )

    val state: AddFeedSourceUiState get() = holder.uiState.value
}
