package ai.saniou.thread.v3.kitchen

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test

/**
 * Smoke test for the v3 kitchen sink. It proves the page composes, that all four
 * themes and both densities are switchable, and that the sheet overlay opens and
 * closes. It does not assert pixels (that belongs to screenshot tests).
 */
@OptIn(ExperimentalTestApi::class)
class KitchenSinkV3Test {

    @Test
    fun theKitchenSwitchesEveryThemeAndDensity() = runComposeUiTest {
        setContent { KitchenSinkV3() }
        onNodeWithText("Thread 3.0 Kitchen Sink").assertExists()
        onNodeWithText("Paper / Indigo / Comfortable — every primitive, every state").assertExists()

        listOf("Graphite", "Aurora", "Solaris").forEach { theme ->
            onNodeWithText(theme).performScrollTo().performClick()
            onNodeWithText("$theme / Indigo / Comfortable — every primitive, every state").assertExists()
        }

        onNodeWithText("Compact").performScrollTo().performClick()
        onNodeWithText("Solaris / Indigo / Compact — every primitive, every state").assertExists()
    }

    @Test
    fun theSheetOpensAndDismisses() = runComposeUiTest {
        setContent { KitchenSinkV3() }
        onNodeWithText("Open sheet").performScrollTo().performClick()
        onNodeWithText("Sheet title").assertExists()
        onNodeWithContentDescription("Dismiss sheet").performClick()
        onNodeWithText("Sheet title").assertDoesNotExist()
    }

    @Test
    fun reducedMotionSwitchPaintsItsContractCopy() = runComposeUiTest {
        setContent { KitchenSinkV3() }
        onNodeWithText("Reduced motion").performScrollTo().performClick()
        onNodeWithText("durations 0, fades ≤80ms, no displacement").assertExists()
    }
}
