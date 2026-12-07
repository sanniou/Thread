package ai.saniou.thread.v2.shell

import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.thread.v2.WorkbenchTestTheme
import ai.saniou.thread.v2.previewChrome
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The §4.2 keyboard rows this shell pass closes, proven on the real [WorkbenchShell]:
 *
 * - `⌘N` opens the composer (the same action the palette's 发帖 entry calls) and is
 *   inert while a field has focus;
 * - `⌘⇧N` drives the bell's own quick-panel toggle;
 * - `` ` `` moves the pane focus owner (`Alt+1/2` keep their list-only / split meaning);
 * - `Tab`/`Shift+Tab` walk the focused pane and stop at its edge.
 */
@OptIn(ExperimentalTestApi::class)
class ShellPaneFocusV2Test {

    /**
     * A detail route is open, because the shell only composes the reading slot for a
     * real detail (the empty state replaces it otherwise), and both headers are off so
     * the only focus stops inside a pane are the test's own controls.
     */
    private fun nav(readingVisible: Boolean = true) = WorkbenchNavState(
        panes = WorkbenchPaneState(readingVisible = readingVisible),
        stacks = WorkbenchNavState.defaultStacks() +
            (
                WorkbenchDestination.Home to listOf(
                    WorkbenchRoutes.root(WorkbenchDestination.Home),
                    WorkbenchRoutes.settings,
                )
                ),
    )

    @Test
    fun backtickMovesTheFocusOwnerIntoTheReadingPane() = runComposeUiTest {
        var nav by mutableStateOf(nav())
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = { nav = reduceWorkbenchNav(nav, it) },
                        showListHeader = false,
                        showReadingHeader = false,
                        list = { PaneControlV2("list-a") },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        // The list owns the keyboard by default, and the indicator says so.
        onNodeWithTag("workbench-pane-focus-ring-list").assertExists()
        onNodeWithTag("workbench-pane-focus-ring-reading").assertDoesNotExist()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Grave) }
        waitForIdle()

        assertEquals(WorkbenchPaneFocusV2.Reading, nav.focusedPane)
        assertEquals(1, nav.paneFocusRequest)
        onNodeWithTag("workbench-pane-focus-ring-reading").assertExists()
        onNodeWithTag("workbench-pane-focus-ring-list").assertDoesNotExist()
        // The request lands *inside* the pane: the reading page keeps its own chords.
        onNodeWithTag("read-a").assertIsFocused()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Grave) }
        waitForIdle()

        assertEquals(WorkbenchPaneFocusV2.List, nav.focusedPane)
        onNodeWithTag("workbench-pane-focus-ring-list").assertExists()
        onNodeWithTag("workbench-pane-focus-ring-reading").assertDoesNotExist()
    }

    @Test
    fun backtickBubblesWhenThereIsNoSecondPane() = runComposeUiTest {
        var actions = mutableListOf<WorkbenchAction>()
        val collapsed = nav(readingVisible = false)
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = collapsed,
                        chrome = previewChrome(collapsed),
                        onAction = { actions.add(it) },
                        showListHeader = false,
                        showReadingHeader = false,
                        list = { PaneControlV2("list-a") },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Grave) }
        waitForIdle()

        // `Alt+1` left a single pane; a chord that switches focus to a pane that is
        // not composed would be a chord that changes nothing, so it must not run.
        assertEquals(emptyList(), actions)
    }

    @Test
    fun tabWalksTheFocusedPaneAndStopsAtItsEdge() = runComposeUiTest {
        var nav by mutableStateOf(nav())
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = { nav = reduceWorkbenchNav(nav, it) },
                        showListHeader = false,
                        showReadingHeader = false,
                        list = {
                            Column {
                                PaneControlV2("list-a")
                                PaneControlV2("list-b")
                            }
                        },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("list-a").requestFocus()
        waitForIdle()
        onNodeWithTag("list-a").assertIsFocused()
        onNodeWithTag("list-a").performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        onNodeWithTag("list-b").assertIsFocused()

        // The last list control is the pane's edge: Tab is cancelled there instead of
        // landing in the reading pane, which does not own the keyboard right now.
        onNodeWithTag("list-b").performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        onNodeWithTag("list-b").assertIsFocused()
        onNodeWithTag("read-a").assertIsNotFocused()

        // Shift+Tab at the first control cancels too: the rail is outside this pane.
        onNodeWithTag("list-a").requestFocus()
        waitForIdle()
        onNodeWithTag("list-a").performKeyInput {
            withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) }
        }
        waitForIdle()
        onNodeWithTag("list-a").assertIsFocused()
        onNodeWithTag("list-b").assertIsNotFocused()
    }

    @Test
    fun tabInTheReadingPaneIsTrappedThere() = runComposeUiTest {
        var nav by mutableStateOf(nav())
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = { nav = reduceWorkbenchNav(nav, it) },
                        showListHeader = false,
                        showReadingHeader = false,
                        list = { PaneControlV2("list-a") },
                        reading = {
                            Column {
                                PaneControlV2("read-a")
                                PaneControlV2("read-b")
                            }
                        },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Grave) }
        waitForIdle()
        onNodeWithTag("read-a").assertIsFocused()

        onNodeWithTag("read-a").performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        onNodeWithTag("read-b").assertIsFocused()

        onNodeWithTag("read-b").performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        onNodeWithTag("read-b").assertIsFocused()
        onNodeWithTag("list-a").assertIsNotFocused()
    }

    @Test
    fun primaryNIsAloneBoundToTheComposer() = runComposeUiTest {
        var composes = 0
        val state = nav()
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = state,
                        chrome = previewChrome(state),
                        onAction = {},
                        showListHeader = false,
                        showReadingHeader = false,
                        onCompose = { composes += 1 },
                        list = { PaneControlV2("list-a") },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.N) }
        }
        waitForIdle()
        assertEquals(1, composes)

        // `⌘⇧N` is the quick panel, not a second composer entry.
        onNodeWithTag("workbench-shell").performKeyInput {
            withKeyDown(Key.CtrlLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.N) } }
        }
        waitForIdle()
        assertEquals(1, composes)
    }

    @Test
    fun backtickIsATypedCharacterWhileAFieldHasFocus() = runComposeUiTest {
        var paneSwitches = 0
        var nav by mutableStateOf(nav())
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = { action ->
                            if (action == WorkbenchAction.TogglePaneFocus) paneSwitches += 1
                            nav = reduceWorkbenchNav(nav, action)
                        },
                        showListHeader = false,
                        showReadingHeader = false,
                        list = { FocusedTextFieldV2() },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("pane-text-field").requestFocus()
        onNodeWithTag("pane-text-field").performKeyInput { pressKey(Key.Grave) }
        waitForIdle()

        // An unmodified chord stands down for a focused field: the backtick is a
        // character, not a pane switch, and the field keeps the keyboard.
        assertEquals(0, paneSwitches)
        onNodeWithTag("pane-text-field").assertIsFocused()
    }

    @Test
    fun primaryNIsInertWhileATextFieldHasFocus() = runComposeUiTest {
        var composes = 0
        val state = nav()
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = state,
                        chrome = previewChrome(state),
                        onAction = {},
                        showListHeader = false,
                        showReadingHeader = false,
                        onCompose = { composes += 1 },
                        list = { FocusedTextFieldV2() },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("pane-text-field").requestFocus()
        onNodeWithTag("pane-text-field").performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.N) }
        }
        waitForIdle()

        // Same stand-down rule as the unmodified chords: typing owns the keyboard.
        assertEquals(0, composes)
    }

    @Test
    fun primaryShiftNTogglesTheBellsOwnPanelCallback() = runComposeUiTest {
        var toggles = 0
        val state = nav()
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = state,
                        chrome = previewChrome(state),
                        onAction = {},
                        showListHeader = false,
                        showReadingHeader = false,
                        onToggleInboxQuickPanel = { toggles += 1 },
                        list = { PaneControlV2("list-a") },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        repeat(2) {
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.CtrlLeft) { withKeyDown(Key.ShiftLeft) { pressKey(Key.N) } }
            }
            waitForIdle()
        }

        // One toggle, called twice: the chord never keeps its own open flag, so it
        // cannot drift from the bell that calls the very same lambda.
        assertEquals(2, toggles)
    }

    @Test
    fun altOneStillMeansListOnlyAndParksTheFocusOnTheList() = runComposeUiTest {
        var nav by mutableStateOf(nav())
        setContent {
            WorkbenchTestTheme {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchShell(
                        state = nav,
                        chrome = previewChrome(nav),
                        onAction = { nav = reduceWorkbenchNav(nav, it) },
                        showListHeader = false,
                        showReadingHeader = false,
                        list = { PaneControlV2("list-a") },
                        reading = { PaneControlV2("read-a") },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Grave) }
        waitForIdle()
        assertEquals(WorkbenchPaneFocusV2.Reading, nav.focusedPane)

        // Alt+1 is untouched by this pass: it still collapses the reading pane.
        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput {
            withKeyDown(Key.AltLeft) { pressKey(Key.One) }
        }
        waitForIdle()
        assertEquals(false, nav.panes.readingVisible)
        assertEquals(WorkbenchPaneFocusV2.List, nav.focusedPane)
        onNodeWithTag("workbench-pane-focus-ring-reading").assertDoesNotExist()

        onNodeWithTag("workbench-shell").requestFocus()
        onNodeWithTag("workbench-shell").performKeyInput {
            withKeyDown(Key.AltLeft) { pressKey(Key.Two) }
        }
        waitForIdle()
        assertEquals(true, nav.panes.readingVisible)
        onNodeWithTag("workbench-pane-focus-ring-list").assertExists()
    }
}

@Composable
private fun PaneControlV2(tag: String) {
    Box(
        Modifier
            .size(120.dp, 40.dp)
            .focusable()
            .testTag(tag),
    )
}

@Composable
private fun FocusedTextFieldV2() {
    var text by remember { mutableStateOf("") }
    val requester = remember { FocusRequester() }
    Box(Modifier.size(320.dp, 48.dp)) {
        ThreadTextField(
            value = text,
            onValueChange = { text = it },
            contentDescription = "窗格输入",
            focusRequester = requester,
            fieldModifier = Modifier.testTag("pane-text-field"),
        )
    }
}
