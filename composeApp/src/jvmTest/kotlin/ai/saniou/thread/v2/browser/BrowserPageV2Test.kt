package ai.saniou.thread.v2.browser

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.v2.V2TestTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The browser page on desktop: the address bar is real input, so these tests drive
 * it the way a user would. The web engine itself is not exercised (no network in
 * a unit test) — what is asserted is the page's own contract: it refuses a
 * `javascript:` address, it never renders bookmark/history/download affordances,
 * and 在浏览器中打开 hands over the URL it is actually showing.
 */
@OptIn(ExperimentalTestApi::class)
class BrowserPageV2Test {

    @Test
    fun thePageOpensOnTheAddressItWasGiven() = runComposeUiTest {
        setContent {
            V2TestTheme {
                BrowserPageV2(initialUrl = "https://linux.do/t/topic/1", onOpenExternal = {})
            }
        }
        onNodeWithTag(BROWSER_PAGE_TAG).assertExists()
        onNodeWithTag(BROWSER_ADDRESS_TAG).assertExists()
        onNodeWithText("linux.do").assertExists()
    }

    @Test
    fun openingTheSystemBrowserUsesTheCurrentAddressNotTheInitialOne() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            V2TestTheme {
                BrowserPageV2(
                    initialUrl = "https://linux.do/t/topic/1",
                    onOpenExternal = { opened += it },
                )
            }
        }
        onNodeWithTag(BROWSER_ADDRESS_TAG).performTextReplacement("example.com/other")
        onNodeWithTag(BROWSER_OPEN_SYSTEM_TAG).performClick()

        assertEquals(listOf("https://example.com/other"), opened)
    }

    @Test
    fun aNonHttpAddressIsRefusedByTheAddressBar() = runComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            V2TestTheme {
                BrowserPageV2(
                    initialUrl = "https://linux.do/t/topic/1",
                    onOpenExternal = { opened += it },
                )
            }
        }
        onNodeWithTag(BROWSER_ADDRESS_TAG).performTextReplacement("javascript:alert(1)")
        onNodeWithTag(BROWSER_OPEN_SYSTEM_TAG).performClick()

        // The refused address never became the page's URL, so nothing was handed over.
        assertTrue(opened.none { it.startsWith("javascript:") }, "opened=$opened")
    }

    @Test
    fun thePageOffersNoBookmarkHistoryOrDownloadAffordance() = runComposeUiTest {
        setContent {
            V2TestTheme {
                BrowserPageV2(initialUrl = "https://linux.do/t/topic/1", onOpenExternal = {})
            }
        }
        onNodeWithText("收藏").assertDoesNotExist()
        onNodeWithText("历史").assertDoesNotExist()
        onNodeWithText("下载").assertDoesNotExist()
    }

    @Test
    fun reloadKeepsThePageOnTheSameAddress() = runComposeUiTest {
        // 重新加载 re-keys the platform surface; what the page itself must guarantee is
        // that reloading does not lose the address the user is on.
        setContent {
            V2TestTheme {
                BrowserPageV2(initialUrl = "https://linux.do/t/topic/1", onOpenExternal = {})
            }
        }
        onNodeWithContentDescription("重新加载").performClick()
        waitForIdle()

        onNodeWithTag(BROWSER_PAGE_TAG).assertExists()
        onNodeWithText("linux.do").assertExists()
    }
}
