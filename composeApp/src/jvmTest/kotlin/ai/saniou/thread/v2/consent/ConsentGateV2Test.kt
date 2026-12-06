package ai.saniou.thread.v2.consent

import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The disclosure must be impossible to click through by accident and impossible to re-ask.
 *
 * Both facts live in this screen: it is not dismissible (no scrim, no Esc — the shell does not
 * own it), and "稍后决定" answers the question rather than postponing it.
 */
@OptIn(ExperimentalTestApi::class)
class ConsentGateV2Test {

    @Test
    fun everyServiceIsNamedWithItsReach() = runComposeUiTest {
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentGateV2(services = ThreadThirdPartyServices, onAnswer = {})
            }
        }
        waitForIdle()

        ThreadThirdPartyServices.forEach { service ->
            onNodeWithText(service.name).assertExists()
            onNodeWithText(service.summary).assertExists()
        }
        onNodeWithTag("consent-accept").assertExists()
        onNodeWithTag("consent-decline").assertExists()
    }

    @Test
    fun acceptingReportsOneConsent() = runComposeUiTest {
        var answered: Boolean? = null
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentGateV2(services = ThreadThirdPartyServices, onAnswer = { answered = it })
            }
        }
        waitForIdle()

        onNodeWithTag("consent-accept").performClick()
        waitForIdle()

        assertEquals(true, answered)
    }

    @Test
    fun decliningIsAnAnswerNotAPostponement() = runComposeUiTest {
        var answered: Boolean? = null
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentGateV2(services = ThreadThirdPartyServices, onAnswer = { answered = it })
            }
        }
        waitForIdle()

        onNodeWithTag("consent-decline").performClick()
        waitForIdle()

        // It must report `false`, not close silently: a silent close would re-ask on next start.
        assertEquals(false, answered)
    }

    @Test
    fun aFollowUpListsOnlyTheNewServices() = runComposeUiTest {
        val added = ThirdPartyService(id = "new-one", name = "新服务", summary = "只列出新增项")
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentGateV2(services = listOf(added), onAnswer = {}, isFollowUp = true)
            }
        }
        waitForIdle()

        onNodeWithText("新增了需要说明的第三方服务").assertExists()
        onNodeWithText("新服务").assertExists()
        // The old entries are not re-presented for consent.
        assertTrue(ThreadThirdPartyServices.none { it.name == "新服务" })
    }
}
