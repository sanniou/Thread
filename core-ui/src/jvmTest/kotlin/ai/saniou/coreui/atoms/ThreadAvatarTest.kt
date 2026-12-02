package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadAvatarTest {

    @Test
    fun contentDescriptionNamesTheAvatar() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadAvatar(contentDescription = "Alice Zhang", name = "Alice Zhang")
            }
        }

        onNodeWithContentDescription("Alice Zhang").assertExists()
        // clearAndSetSemantics hides the initials glyph from the merged tree.
        onNodeWithText("AZ").assertDoesNotExist()
        onNodeWithText("AZ", useUnmergedTree = true).assertExists()
    }

    @Test
    fun explicitInitialsOverrideTheDerivedFallback() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadAvatar(contentDescription = "Anonymous", name = "ignored", initials = "QQ")
            }
        }

        onNodeWithText("QQ", useUnmergedTree = true).assertExists()
    }

    @Test
    fun everySizeReservesTheDocumentedBox() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                Column {
                    ThreadAvatarSize.entries.forEach { size ->
                        ThreadAvatar(
                            contentDescription = "avatar-${size.name}",
                            name = "A",
                            size = size,
                            modifier = Modifier.testTag("avatar-${size.name}"),
                        )
                    }
                }
            }
        }

        ThreadAvatarSize.entries.forEach { size ->
            onNodeWithTag("avatar-${size.name}").assertWidthIsEqualTo(size.box)
        }
    }

    @Test
    fun blankNameFallsBackToQuestionMark() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadAvatar(contentDescription = "Unknown author", name = "   ")
            }
        }

        onNodeWithText("?", useUnmergedTree = true).assertExists()
    }

    @Test
    fun latinNamesUseTwoInitialsAndCjkUsesOneCharacter() {
        assertEquals("AZ", threadInitials("Alice Zhang"))
        assertEquals("AL", threadInitials("alice"))
        assertEquals("张", threadInitials("张三"))
        assertEquals("?", threadInitials("   "))
        assertEquals("?", threadInitials(""))
        assertTrue(threadInitials("Bob Smith Jones").length == 2)
        assertFalse(threadInitials("李").isEmpty())
    }
}
