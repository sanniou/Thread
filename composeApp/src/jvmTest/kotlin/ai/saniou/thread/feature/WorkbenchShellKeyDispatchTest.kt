package ai.saniou.thread.feature

import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.shell.WorkbenchAction
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchNavState
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import ai.saniou.thread.feature.shell.WorkbenchShell
import ai.saniou.thread.feature.shell.reduceWorkbenchNav
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The shell handler bubbles: a focused page/sheet descendant claims Esc (and a
 * focused text field keeps `/`) before the global shortcut table sees it.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchShellKeyDispatchTest {

    private val twoDeep = WorkbenchNavState(
        destination = WorkbenchDestination.Home,
        stacks = WorkbenchNavState.defaultStacks() +
            (WorkbenchDestination.Home to listOf(
                WorkbenchRoutes.root(WorkbenchDestination.Home),
                WorkbenchRoutes.settings,
            )),
    )

    @Test
    fun aFocusedSheetClosesOnEscapeWithoutTheShellGoingBack() = runComposeUiTest {
        var back = 0
        var sheetEsc = 0
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = twoDeep,
                        chrome = previewChrome(twoDeep),
                        onAction = { action -> if (action == WorkbenchAction.Back) back += 1 },
                        list = {
                            SheetKeyTarget(onEscape = { sheetEsc += 1 })
                        },
                        reading = {},
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("sheet-key-target").requestFocus()
        onNodeWithTag("sheet-key-target").performKeyInput { pressKey(Key.Escape) }
        assertEquals(1, sheetEsc)
        assertEquals(0, back)

        // With the page target out of the way, the same key reaches the shell.
        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Escape) }
        assertEquals(1, back)
    }

    @Test
    fun aFocusedTextFieldKeepsTheSlashCharacter() = runComposeUiTest {
        var openedSearch = 0
        var actionCount = 0
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = WorkbenchNavState(),
                        chrome = previewChrome(WorkbenchNavState()),
                        onAction = { action ->
                            actionCount += 1
                            if (action == WorkbenchAction.OpenSearch) openedSearch += 1
                        },
                        list = { TextFieldKeyTarget() },
                        reading = {},
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("text-field-key-target").requestFocus()
        onNodeWithTag("text-field-key-target").performKeyInput { pressKey(Key.Slash) }
        waitForIdle()

        // The shell's global `/` handler only runs when the field did not consume it.
        assertEquals(0, openedSearch)
        assertEquals(0, actionCount)
    }
}

@androidx.compose.runtime.Composable
private fun SheetKeyTarget(onEscape: () -> Unit) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
        modifier = Modifier
            .size(200.dp)
            .testTag("sheet-key-target")
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onEscape()
                    true
                } else {
                    false
                }
            },
    )
}

@androidx.compose.runtime.Composable
private fun TextFieldKeyTarget() {
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(Modifier.size(320.dp)) {
        ThreadTextField(
            value = text,
            onValueChange = { text = it },
            contentDescription = "测试输入",
            focusRequester = focusRequester,
            // The tag has to sit on the field itself: the RequestFocus semantic
            // belongs to the BasicTextField, not to a wrapper Box.
            fieldModifier = Modifier.testTag("text-field-key-target"),
        )
    }
}
