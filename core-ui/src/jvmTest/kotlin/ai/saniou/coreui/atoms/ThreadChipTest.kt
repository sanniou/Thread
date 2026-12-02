package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadChipTest {

    @Test
    fun filterChipExposesSelectionSemantics() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadChip(
                        label = "Selected",
                        onClick = {},
                        variant = ThreadChipVariant.Filter,
                        selected = true,
                    )
                    ThreadChip(
                        label = "Unselected",
                        onClick = {},
                        variant = ThreadChipVariant.Filter,
                        selected = false,
                    )
                }
            }
        }

        onNodeWithText("Selected").assertIsSelected()
        onNodeWithText("Unselected").assertIsNotSelected()
    }

    @Test
    fun filterChipClickFires() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadChip(
                    label = "News",
                    onClick = { clicks++ },
                    variant = ThreadChipVariant.Filter,
                )
            }
        }

        onNodeWithText("News")
            .assertIsEnabled()
            .performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun assistChipClickFires() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadChip(
                    label = "Assist",
                    onClick = { clicks++ },
                    variant = ThreadChipVariant.Assist,
                )
            }
        }

        onNodeWithText("Assist").performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun disabledChipDoesNotClick() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadChip(
                    label = "Disabled",
                    onClick = { clicks++ },
                    variant = ThreadChipVariant.Filter,
                    enabled = false,
                )
            }
        }

        onNodeWithText("Disabled")
            .assertIsNotEnabled()
            .performClick()

        assertEquals(0, clicks)
    }
}
