package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.ThreadTestTheme
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadListRowTest {

    @Test
    fun rowIsSeventyTwoDpSelectedAndClickable() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadListRow(
                    title = "A very long topic title",
                    meta = "author · 12 replies · 2h",
                    onClick = { clicks++ },
                    avatarName = "A",
                    unread = true,
                    selected = true,
                    contentDescription = "A very long topic title, unread, author · 12 replies · 2h",
                )
            }
        }

        onNodeWithContentDescription("A very long topic title, unread, author · 12 replies · 2h")
            .assertHeightIsAtLeast(72.dp)
            .assertIsSelected()
            .performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun unselectedRowIsNotSelected() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadListRow(
                    title = "Topic",
                    meta = "meta",
                    onClick = {},
                    selected = false,
                )
            }
        }

        onNodeWithText("Topic").assertIsNotSelected()
    }

    @Test
    fun disabledRowDoesNotClickAndExposesDisabledSemantics() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadListRow(
                    title = "Disabled",
                    meta = "meta",
                    onClick = { clicks++ },
                    enabled = false,
                )
            }
        }

        onNodeWithText("Disabled")
            .assertIsNotEnabled()
            .performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun rowCanTakeKeyboardFocus() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadListRow(
                    title = "Focusable",
                    meta = "meta",
                    onClick = {},
                )
            }
        }

        onNodeWithText("Focusable")
            .requestFocus()
            .assertIsFocused()
    }

    @Test
    fun loadingRowReservesHeightAndExposesProgress() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadListRow(
                    title = "Loading",
                    meta = "",
                    onClick = {},
                    loading = true,
                    contentDescription = "Loading topic",
                )
            }
        }

        onNodeWithContentDescription("Loading topic")
            .assertHeightIsAtLeast(72.dp)
            .assertIsNotEnabled()
            .assert(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
    }

    @Test
    fun filterBarTogglesAndClearIsAlwaysReachable() = runComposeUiTest {
        val selected = mutableStateOf(emptySet<String>())
        setContent {
            ThreadTestTheme(window = ThreadWindowGeometry.Phone) {
                ThreadFilterBar(
                    filters = listOf(
                        ThreadFilter(id = "unread", label = "Unread"),
                        ThreadFilter(id = "pinned", label = "Pinned"),
                    ),
                    selectedIds = selected.value,
                    onToggle = { id ->
                        selected.value = if (id in selected.value) {
                            selected.value - id
                        } else {
                            selected.value + id
                        }
                    },
                    onClear = { selected.value = emptySet() },
                )
            }
        }

        onNodeWithText("Unread").assertIsNotSelected().performClick()
        assertTrue("unread" in selected.value)
        onNodeWithText("Unread").assertIsSelected()

        onNodeWithText("Clear").performClick()
        assertTrue(selected.value.isEmpty())
    }

    @Test
    fun sectionHeaderAndPaneHeaderExposeTheirActions() = runComposeUiTest {
        var back = 0
        setContent {
            ThreadTestTheme {
                androidx.compose.foundation.layout.Column {
                    ThreadSectionHeader(
                        title = "Today",
                        count = "12",
                        modifier = androidx.compose.ui.Modifier.testTag("sectionHeader"),
                        action = { ThreadSectionHeaderAction() },
                    )
                    ThreadPaneHeader(
                        title = "Inbox",
                        count = "4",
                        onBack = { back++ },
                    )
                }
            }
        }

        onNodeWithTag("sectionHeader").assertHeightIsAtLeast(44.dp)
        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
    }

    @androidx.compose.runtime.Composable
    private fun ThreadSectionHeaderAction() {
        ai.saniou.coreui.components.primitives.ThreadButton(
            onClick = {},
            text = "See all",
            variant = ai.saniou.coreui.components.primitives.ThreadButtonVariant.Quiet,
            size = ai.saniou.coreui.components.primitives.ThreadButtonSize.Compact,
        )
    }
}
