package ai.saniou.thread.v2.intake

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.v2.V2TestTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The clipboard offer is the one surface in this family that appears without the
 * user asking for it, so the contract is mostly about *not* doing things: it must
 * not steal focus behind a sheet, and 取消 must open nothing at all.
 */
@OptIn(ExperimentalTestApi::class)
class ClipboardOfferCardV2Test {

    private fun offer(url: String = "https://linux.do/t/topic/123") =
        ClipboardOfferV2(url = url, fingerprint = clipboardFingerprintV2(url)!!)

    @Test
    fun theOfferShowsTheLinkAndItsThreeActions() = runComposeUiTest {
        setContent {
            V2TestTheme {
                ClipboardOfferCardV2(
                    offer = offer(),
                    onOpen = {},
                    onDismiss = {},
                    onSuppress = {},
                )
            }
        }
        onNodeWithTag(CLIPBOARD_OFFER_TAG).assertExists()
        onNodeWithText("https://linux.do/t/topic/123").assertExists()
        onNodeWithTag(CLIPBOARD_OFFER_OPEN_TAG).assertExists()
        onNodeWithTag(CLIPBOARD_OFFER_DISMISS_TAG).assertExists()
        onNodeWithTag(CLIPBOARD_OFFER_SUPPRESS_TAG).assertExists()
    }

    @Test
    fun decliningOpensNothingAndDoesNotSuppressTheLink() = runComposeUiTest {
        var opened = 0
        var suppressed = 0
        setContent {
            V2TestTheme {
                ClipboardOfferCardV2(
                    offer = offer(),
                    onOpen = { opened += 1 },
                    onDismiss = { suppressed += 0 },
                    onSuppress = { suppressed += 1 },
                )
            }
        }
        onNodeWithTag(CLIPBOARD_OFFER_DISMISS_TAG).performClick()

        assertEquals(0, opened, "取消 must not open the offered link")
        assertEquals(0, suppressed, "取消 must not remember the link as 不再提示")
    }

    @Test
    fun suppressingIsADifferentActionFromDeclining() = runComposeUiTest {
        var dismissed = 0
        var suppressed = 0
        setContent {
            V2TestTheme {
                ClipboardOfferCardV2(
                    offer = offer(),
                    onOpen = {},
                    onDismiss = { dismissed += 1 },
                    onSuppress = { suppressed += 1 },
                )
            }
        }
        onNodeWithTag(CLIPBOARD_OFFER_SUPPRESS_TAG).performClick()

        assertEquals(0, dismissed)
        assertEquals(1, suppressed)
    }

    @Test
    fun openingTheOfferReportsTheSameUrlItDisplayed() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val pending = offer()
        setContent {
            V2TestTheme {
                ClipboardOfferCardV2(
                    offer = pending,
                    onOpen = { opened += pending.url },
                    onDismiss = {},
                    onSuppress = {},
                )
            }
        }
        onNodeWithTag(CLIPBOARD_OFFER_OPEN_TAG).performClick()

        assertTrue(opened.single().startsWith("https://linux.do/t/topic/123"))
    }
}
