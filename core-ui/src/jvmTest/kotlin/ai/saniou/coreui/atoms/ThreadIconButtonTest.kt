package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadIconButtonTest {

    @Test
    fun contentDescriptionIsExposedOnTheClickableNode() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadIconButton(
                    icon = Icons.Filled.Search,
                    contentDescription = "Search",
                    onClick = { clicks++ },
                )
            }
        }

        onNodeWithContentDescription("Search")
            .assertHasClickAction()
            .assertIsEnabled()
            .performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun disabledIconButtonDoesNotClick() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadIconButton(
                    icon = Icons.Filled.Search,
                    contentDescription = "Search",
                    onClick = { clicks++ },
                    enabled = false,
                )
            }
        }

        onNodeWithContentDescription("Search")
            .assertIsNotEnabled()
            .performClick()

        assertEquals(0, clicks)
    }
}
