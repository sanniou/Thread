package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.ThreadV2TestTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadChipV2Test {

    @Test
    fun filterChipTogglesSelectedSemanticsAndKeepsA44dpTarget() = runComposeUiTest {
        val selected = mutableStateOf(false)
        setContent {
            ThreadV2TestTheme {
                ThreadFilterChip(
                    label = "Unread",
                    selected = selected.value,
                    onClick = { selected.value = !selected.value },
                )
            }
        }

        onNodeWithText("Unread")
            .assertHeightIsAtLeast(44.dp)
            .assertIsNotSelected()
            .performClick()

        assertTrue(selected.value)
        onNodeWithText("Unread").assertIsSelected()
    }

    @Test
    fun disabledChipDoesNotToggle() = runComposeUiTest {
        val selected = mutableStateOf(false)
        setContent {
            ThreadV2TestTheme {
                ThreadChip(
                    label = "Disabled",
                    onClick = { selected.value = true },
                    enabled = false,
                )
            }
        }

        onNodeWithText("Disabled")
            .assertIsNotEnabled()
            .performClick()

        assertEquals(false, selected.value)
    }

    @Test
    fun filterChipCanTakeKeyboardFocus() = runComposeUiTest {
        setContent {
            ThreadV2TestTheme {
                ThreadFilterChip(label = "Focusable", selected = false, onClick = {})
            }
        }

        onNodeWithText("Focusable")
            .requestFocus()
            .assertIsFocused()
    }

    @Test
    fun dismissAffordanceHasItsOwnLabelAndCallback() = runComposeUiTest {
        var dismissed = false
        setContent {
            ThreadV2TestTheme {
                ThreadChip(
                    label = "Tieba",
                    onClick = {},
                    onDismiss = { dismissed = true },
                    dismissContentDescription = "Remove Tieba",
                )
            }
        }

        onNodeWithContentDescription("Remove Tieba").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun segmentedTabsExposeSelectedAndSwitchOnClick() = runComposeUiTest {
        val selected = mutableStateOf("Inbox")
        val options = listOf("Inbox", "Tasks", "Health")
        setContent {
            ThreadV2TestTheme {
                ThreadSegmentedTabs(
                    options = options,
                    selected = selected.value,
                    onSelect = { selected.value = it },
                    label = { it },
                )
            }
        }

        onNodeWithText("Inbox")
            .assertIsSelected()
            .assertHeightIsAtLeast(44.dp)
        onNodeWithText("Tasks").performClick()

        assertEquals("Tasks", selected.value)
        onNodeWithText("Tasks").assertIsSelected()
        onNodeWithText("Inbox").assertIsNotSelected()
    }

    @Test
    fun segmentedTabsRespectDisabledState() = runComposeUiTest {
        val selected = mutableStateOf("Inbox")
        setContent {
            ThreadV2TestTheme {
                ThreadSegmentedTabs(
                    options = listOf("Inbox", "Tasks"),
                    selected = selected.value,
                    onSelect = { selected.value = it },
                    label = { it },
                    enabled = false,
                )
            }
        }

        onNodeWithText("Tasks").performClick()
        assertEquals("Inbox", selected.value)
    }
}
