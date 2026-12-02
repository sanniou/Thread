package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadBadgeTest {

    @Test
    fun countTextRenders() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadBadge(text = "12")
            }
        }

        onNodeWithText("12").assertIsDisplayed()
    }

    @Test
    fun everyToneRendersItsLabel() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadTone.entries.forEach { tone ->
                        ThreadBadge(text = "badge-${tone.name}", tone = tone)
                    }
                }
            }
        }

        ThreadTone.entries.forEach { tone ->
            onNodeWithText("badge-${tone.name}").assertIsDisplayed()
        }
        assertEquals(5, ThreadTone.entries.size)
    }
}
