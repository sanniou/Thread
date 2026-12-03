package ai.saniou.coreui.v2.patterns

import ai.saniou.coreui.v2.ThreadV2TestTheme
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Navigation semantics: breadcrumb segments navigate up, the current segment does
 * not, and the pane header back affordance has an accessible label.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadNavigationV2Test {

    @Test
    fun breadcrumbNavigatesToPreviousSegments() = runComposeUiTest {
        var navigated = -1
        setContent {
            ThreadV2TestTheme {
                ThreadBreadcrumb(
                    segments = listOf(
                        ThreadBreadcrumbSegmentV2("Tieba", source = ThreadSourceV2.Tieba),
                        ThreadBreadcrumbSegmentV2("Channel"),
                        ThreadBreadcrumbSegmentV2("Thread title"),
                    ),
                    onNavigate = { navigated = it },
                )
            }
        }

        onNodeWithContentDescription("Tieba › Channel › Thread title").assertExists()
        onNodeWithText("Channel")
            .assertHeightIsAtLeast(44.dp)
            .performClick()
        assertEquals(1, navigated)

        onNodeWithText("Tieba").performClick()
        assertEquals(0, navigated)
    }

    @Test
    fun paneHeaderBackIsAnAccessible44dpTarget() = runComposeUiTest {
        var backs = 0
        setContent {
            ThreadV2TestTheme {
                ThreadPaneHeader(
                    title = "Inbox",
                    count = "4",
                    onBack = { backs++ },
                )
            }
        }

        onNodeWithContentDescription("Back")
            .assertHeightIsAtLeast(44.dp)
            .performClick()
        assertEquals(1, backs)
    }
}
