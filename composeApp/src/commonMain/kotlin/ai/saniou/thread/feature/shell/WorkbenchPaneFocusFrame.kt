package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * One pane of the workbench split, plus its keyboard-focus state (`` ` ``, §4.2 rows 11/44).
 *
 * The frame does three things and nothing else:
 *
 * 1. **Keeps `Tab`/`Shift+Tab` inside the pane that owns the keyboard.** The frame is
 *    an ancestor of the pane body, so a preview handler sees every Tab pressed in it
 *    before Compose's own traversal runs. It performs the step itself
 *    ([androidx.compose.ui.focus.FocusManager.moveFocus]) and, when that step would
 *    leave the pane (the last control of the list, the rail after the first control),
 *    walks back along the same axis so the focus stays where the indicator points.
 *    Only the pane named by [WorkbenchNavState.focusedPane] traps: the other pane keeps
 *    the default traversal, so the keyboard is never *stuck* in a pane the reader did
 *    not choose.
 * 2. **Draws the focus indicator** with `ThreadTheme.colors.focusRing` (a token,
 *    not a Material outline) as a 1dp border, only while this pane owns the keyboard.
 * 3. **Lands real focus on request.** [requestToken] is incremented by
 *    [WorkbenchAction.TogglePaneFocus]; only then does the frame ask Compose for focus
 *    (into the group, i.e. the pane's first focusable descendant), so an ordinary
 *    recomposition never steals focus from the page that just claimed it.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun WorkbenchPaneFocusFrame(
    pane: WorkbenchPaneFocus,
    focused: Boolean,
    requestToken: Int,
    modifier: Modifier = Modifier,
    /** Reported when focus lands in this pane by any route (click, Tab, a page's request). */
    onFocusEntered: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val colors = ThreadTheme.colors
    val requester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Plain state on purpose: the Tab trap reads it *inside* the same key dispatch that
    // just moved the focus, so it must be updated synchronously (onFocusChanged is).
    val focusState = remember { PaneFocusState() }

    LaunchedEffect(requestToken) {
        if (requestToken == 0 || !focused) return@LaunchedEffect
        runCatching {
            // `Enter` asks the focus system to step into the group: the landing spot is
            // the pane's first focusable descendant (normally the page itself, whose own
            // chords keep working), never an invisible frame node between page and shell.
            requester.requestFocus(FocusDirection.Enter)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(paneTestTag(pane))
            .focusRequester(requester)
            .focusGroup()
            .onFocusChanged { state ->
                focusState.hasFocus = state.hasFocus
                if (state.hasFocus) onFocusEntered()
            }
            .onPreviewKeyEvent { event ->
                if (!focused) return@onPreviewKeyEvent false
                tabTrap(event, focusManager, focusState)
            },
    ) {
        content()
        if (focused) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, colors.focusRing)
                    .testTag(focusRingTestTag(pane)),
            )
        }
    }
}

/** Mutable focus bookkeeping read inside the Tab handler; never a recomposition trigger. */
private class PaneFocusState {
    var hasFocus: Boolean = false
}

/** How far the trap walks back after a search that left the pane. Bounded, never a loop. */
private const val MaxRestoreSteps: Int = 4

/**
 * One `Tab`/`Shift+Tab` step, confined to the pane.
 *
 * Returns true for every Tab it handles, including the one it undoes: swallowing a Tab
 * and doing nothing would leave the reader unable to tell the chord from a dead key, so
 * the pane re-lands on its own last/first control instead.
 */
private fun tabTrap(
    event: KeyEvent,
    focusManager: androidx.compose.ui.focus.FocusManager,
    focusState: PaneFocusState,
): Boolean {
    if (event.type != KeyEventType.KeyDown || event.key != Key.Tab) return false
    val forward = !event.isShiftPressed
    val direction = if (forward) FocusDirection.Next else FocusDirection.Previous
    val back = if (forward) FocusDirection.Previous else FocusDirection.Next
    focusManager.moveFocus(direction)
    var steps = 0
    while (!focusState.hasFocus && steps < MaxRestoreSteps) {
        focusManager.moveFocus(back)
        steps += 1
    }
    return true
}

/** Test tag of a pane body (the reading pane keeps its own `workbench-reading-pane` too). */
internal fun paneTestTag(pane: WorkbenchPaneFocus): String = when (pane) {
    WorkbenchPaneFocus.List -> "workbench-pane-list-focus"
    WorkbenchPaneFocus.Reading -> "workbench-pane-reading-focus"
}

/** Test tag of the focus indicator, present only while that pane owns the keyboard. */
internal fun focusRingTestTag(pane: WorkbenchPaneFocus): String = when (pane) {
    WorkbenchPaneFocus.List -> "workbench-pane-focus-ring-list"
    WorkbenchPaneFocus.Reading -> "workbench-pane-focus-ring-reading"
}
