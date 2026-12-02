package ai.saniou.coreui.patterns

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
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
class ThreadFilterBarTest {

    private val items = listOf(
        ThreadFilterItem(id = "all", label = "All", selected = true),
        ThreadFilterItem(id = "news", label = "News"),
        ThreadFilterItem(id = "archive", label = "Archive", enabled = false),
    )

    @Test
    fun selectionAndDisabledStateAreExposed() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadFilterBar(items = items, onSelect = {})
            }
        }

        onNodeWithText("All").assertIsSelected()
        onNodeWithText("News")
            .assertIsNotSelected()
            .assertIsEnabled()
        onNodeWithText("Archive").assertIsNotEnabled()
    }

    @Test
    fun selectingAnItemReportsThatItem() = runComposeUiTest {
        val selected = mutableListOf<String>()
        setContent {
            ThreadTestTheme {
                ThreadFilterBar(items = items, onSelect = { selected.add(it.id) })
            }
        }

        onNodeWithText("News").performClick()
        onNodeWithText("Archive").performClick()

        assertEquals(listOf("news"), selected)
    }

    @Test
    fun trailingSlotRendersAfterTheChips() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadFilterBar(
                    items = items,
                    onSelect = {},
                    trailing = { Text("Clear filters") },
                )
            }
        }

        onNodeWithText("All").assertIsDisplayed()
        onNodeWithText("Clear filters").assertIsDisplayed()
    }
}
