package ai.saniou.thread.feature.commands

import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.thread.domain.model.operations.ProductCommandAction
import ai.saniou.thread.domain.model.operations.ProductCommandDescriptor
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.feature.PageTestGlobalSearchRepository
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun testProductCommand() = ProductCommandDescriptor(
    id = "product:refresh",
    label = "Refresh everything",
    description = "Refresh all feeds",
    action = ProductCommandAction.EXECUTE_PRODUCT_ACTION,
)

private fun testSearchResult() = GlobalSearchResult(
    type = GlobalSearchType.TOPIC,
    id = "result-1",
    sourceId = "tieba",
    sourceName = "Tieba",
    title = "Search hit",
    snippet = "hit snippet",
    publishedAtEpochMillis = 0,
)

/** Rendered smoke coverage for the shell command palette. */
@OptIn(ExperimentalTestApi::class)
class CommandPalettePageSmokeTest {

    @Test
    fun rendersProductCommandsAndSearchResultsAndActivatesACommand() = runComposeUiTest {
        val searches = PageTestGlobalSearchRepository(results = listOf(testSearchResult()))
        var activated: ProductCommandDescriptor? = null
        var dismissed = false
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                CommandPalette(
                    searchLocalContent = SearchLocalContentUseCase(searches),
                    productCommands = listOf(ProductCommand(testProductCommand())),
                    onDismiss = { dismissed = true },
                    onCommand = {},
                    onProductCommand = { activated = it },
                    onResult = {},
                )
            }
        }
        waitForIdle()

        onNode(hasSetTextAction()).performTextInput("ref")
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Search hit").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Refresh everything").assertExists()
        onNodeWithText("Search hit").assertExists()
        assertTrue(searches.searches.any { it.first == "ref" })

        onNodeWithText("Refresh everything").performClick()
        waitUntil(timeoutMillis = 10_000) { activated != null }
        assertEquals("product:refresh", activated?.id)
        assertTrue(dismissed)
    }

    @Test
    fun unknownQueryShowsNoCommandRowsButStillSearchesLocally() = runComposeUiTest {
        val searches = PageTestGlobalSearchRepository()
        setContent {
            ThreadTheme(darkTheme = false, reducedMotion = true) {
                CommandPalette(
                    searchLocalContent = SearchLocalContentUseCase(searches),
                    productCommands = listOf(ProductCommand(testProductCommand())),
                    onDismiss = {},
                    onCommand = {},
                    onProductCommand = {},
                    onResult = {},
                )
            }
        }
        waitForIdle()

        onNode(hasSetTextAction()).performTextInput("zzzz")
        waitUntil(timeoutMillis = 10_000) {
            searches.searches.any { it.first == "zzzz" }
        }
        onNodeWithText("Refresh everything").assertDoesNotExist()
        onNodeWithText("Search hit").assertDoesNotExist()
    }
}
