package ai.saniou.thread.ui.pages.browser

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The browser page on desktop: the address bar is real input, so these tests drive it the
 * way a user would. The web engine is replaced by a fake surface slot (no network in a unit
 * test); what is asserted is the page's own contract: it normalizes a bare host, refuses a
 * `javascript:` address, never renders bookmark/history/download affordances, and
 * 在浏览器中打开 hands over the URL it is actually showing.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadBrowserPageTest {

    @Test
    fun addressFieldNormalizesABareHostAndDrivesTheSurface() = runDesktopComposeUiTest(width = 1000, height = 700) {
        val surfaceUrls = mutableListOf<String>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadBrowserPage(
                    initialUrl = "https://linux.do/t/topic/1",
                    onOpenExternal = {},
                    supported = true,
                    surface = { url, _ -> surfaceUrls += url },
                )
            }
        }
        waitForIdle()
        assertEquals(listOf("https://linux.do/t/topic/1"), surfaceUrls)

        onNodeWithTag(BROWSER_ADDRESS_TAG).performTextReplacement("example.com/other")
        onNodeWithTag(BROWSER_ADDRESS_TAG).performKeyInput { pressKey(Key.Enter) }
        waitForIdle()

        assertEquals("https://example.com/other", surfaceUrls.last())
        onNodeWithText("example.com").assertExists()
    }

    @Test
    fun aJavascriptAddressIsRefusedAndNeverHandedOver() = runDesktopComposeUiTest(width = 1000, height = 700) {
        val opened = mutableListOf<String>()
        val surfaceUrls = mutableListOf<String>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadBrowserPage(
                    initialUrl = "https://linux.do/t/topic/1",
                    onOpenExternal = { opened += it },
                    supported = true,
                    surface = { url, _ -> surfaceUrls += url },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(BROWSER_ADDRESS_TAG).performTextReplacement("javascript:alert(1)")
        onNodeWithTag(BROWSER_ADDRESS_TAG).performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        onNodeWithTag(BROWSER_OPEN_SYSTEM_TAG).performClick()

        assertTrue(opened.none { it.startsWith("javascript:") }, "opened=$opened")
        assertEquals(listOf("https://linux.do/t/topic/1"), opened)
        assertEquals(listOf("https://linux.do/t/topic/1"), surfaceUrls)
    }

    @Test
    fun openInSystemBrowserCallsTheExternalHandlerWithTheCurrentAddress() =
        runDesktopComposeUiTest(width = 1000, height = 700) {
            val opened = mutableListOf<String>()
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadBrowserPage(
                        initialUrl = "https://linux.do/t/topic/1",
                        onOpenExternal = { opened += it },
                        supported = true,
                        surface = { _, _ -> },
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(BROWSER_OPEN_SYSTEM_TAG).performClick()
            waitForIdle()

            assertEquals(listOf("https://linux.do/t/topic/1"), opened)
        }

    @Test
    fun anUnsupportedTargetRendersTheHonestStateInsteadOfAnEmptySurface() =
        runDesktopComposeUiTest(width = 1000, height = 700) {
            val opened = mutableListOf<String>()
            var surfaceRendered = 0
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadBrowserPage(
                        initialUrl = "https://linux.do/t/topic/1",
                        onOpenExternal = { opened += it },
                        supported = false,
                        surface = { _, _ -> surfaceRendered += 1 },
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(BROWSER_UNSUPPORTED_TAG).assertExists()
            onNodeWithText("此版本没有内置浏览器").assertExists()
            assertEquals(0, surfaceRendered, "no engine may render when the target is unsupported")

            onNodeWithText("在浏览器中打开").performClick()
            waitForIdle()
            assertEquals(listOf("https://linux.do/t/topic/1"), opened)
        }

    @Test
    fun thePageOffersNoBookmarkHistoryOrDownloadAffordance() =
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadBrowserPage(
                        initialUrl = "https://linux.do/t/topic/1",
                        onOpenExternal = {},
                        supported = true,
                        surface = { _, _ -> },
                    )
                }
            }
            waitForIdle()

            onNodeWithText("收藏").assertDoesNotExist()
            onNodeWithText("历史").assertDoesNotExist()
            onNodeWithText("下载").assertDoesNotExist()
        }
}
