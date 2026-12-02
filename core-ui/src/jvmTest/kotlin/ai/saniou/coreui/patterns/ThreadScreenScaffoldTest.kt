package ai.saniou.coreui.patterns

import ai.saniou.coreui.ThreadTestTheme
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.core_ui.generated.resources.Res
import thread.core_ui.generated.resources.action_back
import thread.core_ui.generated.resources.state_open_navigation
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ThreadScreenScaffoldTest {

    @Test
    fun titleAndContentRenderWithBackAction() = runComposeUiTest {
        var backs = 0
        var backLabel = ""
        setContent {
            ThreadTestTheme {
                backLabel = stringResource(Res.string.action_back)
                ThreadScreenScaffold(title = "Settings", onBack = { backs++ }) {
                    Text("body")
                }
            }
        }
        waitForIdle()

        onNodeWithText("Settings").assertIsDisplayed()
        onNode(
            matcher = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Settings"),
        ).assertExists()
        onNodeWithText("body").assertIsDisplayed()
        onNodeWithContentDescription(backLabel).performClick()

        assertEquals(1, backs)
    }

    @Test
    fun backActionIsAbsentWhenOnBackIsNull() = runComposeUiTest {
        var backLabel = ""
        setContent {
            ThreadTestTheme {
                backLabel = stringResource(Res.string.action_back)
                ThreadScreenScaffold(title = "Settings") {
                    Text("body")
                }
            }
        }
        waitForIdle()

        onNodeWithContentDescription(backLabel).assertDoesNotExist()
    }

    @Test
    fun menuActionFires() = runComposeUiTest {
        var menus = 0
        var menuLabel = ""
        setContent {
            ThreadTestTheme {
                menuLabel = stringResource(Res.string.state_open_navigation)
                ThreadScreenScaffold(title = "Settings", onMenu = { menus++ }) {
                    Text("body")
                }
            }
        }
        waitForIdle()

        onNodeWithContentDescription(menuLabel).performClick()

        assertEquals(1, menus)
    }

    @Test
    fun contentReceivesConfiguredPadding() = runComposeUiTest {
        val expected = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        var captured: PaddingValues? = null
        setContent {
            ThreadTestTheme {
                ThreadScreenScaffold(
                    title = "Settings",
                    contentPadding = expected,
                ) { padding ->
                    captured = padding
                    Text("body")
                }
            }
        }
        waitForIdle()

        assertEquals(expected, captured)
        onNodeWithText("body").assertIsDisplayed()
    }

    @Test
    fun escapeTriggersBackWhenContentHasFocus() = runComposeUiTest {
        var backs = 0
        val focusRequester = FocusRequester()
        setContent {
            ThreadTestTheme {
                ThreadScreenScaffold(title = "Settings", onBack = { backs++ }) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .testTag("focus-target")
                            .focusRequester(focusRequester)
                            .focusable(),
                    )
                }
            }
        }
        waitForIdle()

        runOnIdle { focusRequester.requestFocus() }
        onNodeWithTag("focus-target").performKeyInput { pressKey(Key.Escape) }

        assertEquals(1, backs)
    }
}
