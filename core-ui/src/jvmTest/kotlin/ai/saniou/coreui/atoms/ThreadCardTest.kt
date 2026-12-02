package ai.saniou.coreui.atoms

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadCardTest {

    private val hasSelectedState =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)

    @Test
    fun clickableCardExposesClickAndSelection() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadCard(onClick = { clicks++ }, selected = true) {
                    Text("card-body")
                }
            }
        }

        onNodeWithText("card-body").assertIsDisplayed()
        onNode(hasSelectedState).assertIsSelected()
        onNode(hasClickAction())
            .assertHasClickAction()
            .assertIsEnabled()
            .performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun unselectedCardIsNotSelected() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadCard(onClick = {}, selected = false) {
                    Text("card-body")
                }
            }
        }

        onNode(hasSelectedState).assertIsNotSelected()
    }

    @Test
    fun disabledCardDoesNotClick() = runComposeUiTest {
        var clicks = 0
        setContent {
            ThreadTestTheme {
                ThreadCard(onClick = { clicks++ }, enabled = false) {
                    Text("locked")
                }
            }
        }

        onNode(hasClickAction())
            .assertIsNotEnabled()
            .performClick()

        assertEquals(0, clicks)
    }

    @Test
    fun cardWithoutOnClickIsNotAClickTarget() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadCard {
                    Text("static")
                }
            }
        }

        onNodeWithText("static")
            .assertIsDisplayed()
            .assertHasNoClickAction()
        onNode(hasSelectedState).assertDoesNotExist()
    }
}
