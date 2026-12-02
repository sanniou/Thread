package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadDividerTest {

    @Test
    fun horizontalDividerIsAHairline() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Box(Modifier.width(240.dp)) {
                    ThreadDivider(modifier = Modifier.testTag("divider"))
                }
            }
        }

        onNodeWithTag("divider").assertHeightIsEqualTo(0.5.dp)
        val bounds = onNodeWithTag("divider").getUnclippedBoundsInRoot()
        assertTrue(bounds.right - bounds.left >= 240.dp, "divider should span the container: $bounds")
    }

    @Test
    fun verticalDividerUsesConfiguredHeightAndHairlineWidth() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadVerticalDivider(
                    modifier = Modifier.testTag("vertical-divider"),
                    height = 32.dp,
                )
            }
        }

        onNodeWithTag("vertical-divider").assertHeightIsEqualTo(32.dp)
        onNodeWithTag("vertical-divider").assertWidthIsEqualTo(0.5.dp)
    }
}
