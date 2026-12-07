package ai.saniou.thread.v2.links

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.v2.V2TestTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The confirm sheet is the only place an external link can leave the app, so the
 * tests are about which buttons exist for which risk tier — a blocked link must
 * have no way to open at all.
 */
@OptIn(ExperimentalTestApi::class)
class LinkConfirmSheetV2Test {

    @Test
    fun aBlockedLinkOffersOnlyCancelAndNoWayToOpenIt() = runComposeUiTest {
        var opened = 0
        setContent {
            V2TestTheme {
                LinkConfirmSheetV2(
                    url = "https://evil.test/phish",
                    risk = LinkRiskV2.Blocked,
                    onOpenInApp = { opened += 1 },
                    onOpenSystem = { opened += 1 },
                    onRemember = {},
                    onDismiss = {},
                )
            }
        }
        onNodeWithTag(LINK_BLOCKED_SHEET_TAG).assertExists()
        onNodeWithText("已阻止此链接").assertExists()
        onNodeWithTag(LINK_CONFIRM_OPEN_IN_APP_TAG).assertDoesNotExist()
        onNodeWithTag(LINK_CONFIRM_OPEN_SYSTEM_TAG).assertDoesNotExist()
        assertEquals(0, opened)
    }

    @Test
    fun aNormalLinkOffersBothDestinationsPlusRemember() = runComposeUiTest {
        setContent {
            V2TestTheme {
                LinkConfirmSheetV2(
                    url = "https://other.test/t/1",
                    risk = LinkRiskV2.Normal,
                    onOpenInApp = {},
                    onOpenSystem = {},
                    onRemember = {},
                    onDismiss = {},
                )
            }
        }
        onNodeWithTag(LINK_CONFIRM_SHEET_TAG).assertExists()
        onNodeWithTag(LINK_CONFIRM_OPEN_IN_APP_TAG).assertExists()
        onNodeWithTag(LINK_CONFIRM_OPEN_SYSTEM_TAG).assertExists()
        onNodeWithTag(LINK_CONFIRM_REMEMBER_TAG).assertExists()
    }

    @Test
    fun aDangerousLinkCannotBeRememberedBecauseItMustKeepAsking() = runComposeUiTest {
        setContent {
            V2TestTheme {
                LinkConfirmSheetV2(
                    url = "https://login-verify.test/session",
                    risk = LinkRiskV2.Dangerous,
                    onOpenInApp = {},
                    onOpenSystem = {},
                    onRemember = {},
                    onDismiss = {},
                )
            }
        }
        onNodeWithTag(LINK_CONFIRM_SHEET_TAG).assertExists()
        // Both destinations stay reachable — the user may still know better — but the
        // "以后都这样" shortcut is gone, so the warning is shown again next time.
        onNodeWithTag(LINK_CONFIRM_OPEN_IN_APP_TAG).assertExists()
        onNodeWithTag(LINK_CONFIRM_REMEMBER_TAG).assertDoesNotExist()
    }

    @Test
    fun eachDestinationCallsOnlyItsOwnCallback() = runComposeUiTest {
        var inApp = 0
        var system = 0
        setContent {
            V2TestTheme {
                LinkConfirmSheetV2(
                    url = "https://other.test/t/1",
                    risk = LinkRiskV2.Normal,
                    onOpenInApp = { inApp += 1 },
                    onOpenSystem = { system += 1 },
                    onRemember = {},
                    onDismiss = {},
                )
            }
        }
        onNodeWithTag(LINK_CONFIRM_OPEN_SYSTEM_TAG).performClick()

        assertEquals(0, inApp)
        assertEquals(1, system)
    }
}
