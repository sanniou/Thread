package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class ThreadTagTest {

    @Test
    fun labelRendersWithToneVariants() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadTone.entries.forEach { tone ->
                        ThreadTag(text = "tag-${tone.name}", tone = tone)
                    }
                }
            }
        }

        ThreadTone.entries.forEach { tone ->
            onNodeWithText("tag-${tone.name}").assertIsDisplayed()
        }
    }

    @Test
    fun dotAndLeadingIconSlotsRender() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadTag(
                    text = "已解决",
                    dotColor = Color.Green,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "pinned",
                            modifier = Modifier.size(12.dp),
                        )
                    },
                )
            }
        }

        onNodeWithText("已解决").assertIsDisplayed()
        onNodeWithContentDescription("pinned").assertIsDisplayed()
    }
}
