package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.ThreadTextInputFocusTracker
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * The real actions the product workspace can perform when a global chord fires.
 *
 * Every member is wired to something the workspace already owns: the search surface, the
 * Channels composer, the mounted page's refresh, the primary destinations, a second window,
 * the Settings destination and the open overlay. An action the host cannot perform is
 * `null`, and the chord is then left unhandled instead of being swallowed by a no-op.
 */
internal class ThreadWorkspaceShortcutActions(
    val openSearch: () -> Unit,
    val compose: () -> Unit,
    val refresh: () -> Unit,
    val newWindow: (() -> Unit)?,
    /** ⌘T — advances the reader's palette one step; null leaves the chord unhandled. */
    val cycleTheme: (() -> Unit)?,
    val openSettings: () -> Unit,
    /** ⌘1–⌘5 — the primary destination at [slot]; false leaves an out-of-range slot alone. */
    val openDestination: (Int) -> Boolean,
    /** Closes the workspace overlay (login/sources/search/profile) when one is open. */
    val closeOverlay: () -> Boolean,
)

/**
 * Builds the action set from the workspace's own state writes.
 *
 * Extracted so the workspace composable reads as layout: every branch of the key handler
 * needs one of these lambdas, and they are all one-liners over state the workspace owns.
 */
internal fun threadWorkspaceShortcutActions(
    openSearch: () -> Unit,
    compose: () -> Unit,
    refresh: () -> Unit,
    newWindow: (() -> Unit)?,
    cycleTheme: (() -> Unit)?,
    openSettings: () -> Unit,
    openDestination: (Int) -> Boolean,
    closeOverlay: () -> Boolean,
): ThreadWorkspaceShortcutActions = ThreadWorkspaceShortcutActions(
    openSearch = openSearch,
    compose = compose,
    refresh = refresh,
    newWindow = newWindow,
    cycleTheme = cycleTheme,
    openSettings = openSettings,
    openDestination = openDestination,
    closeOverlay = closeOverlay,
)

/**
 * The one global key handler of the product workspace.
 *
 * It reads the same [WorkbenchShortcuts] table the shell preview dispatches on, with the
 * reader's persisted `AppearancePreferences.shortcutOverrides` applied, so a rebound chord
 * works here too and Settings cannot advertise a binding this handler ignores.
 *
 * Two rules keep typing safe:
 *  - while a text field has focus an unmodified chord (`/`, `` ` ``) is a character and
 *    stands down; modified chords (⌘K, ⌘, …) still reach the workspace so the reader can
 *    leave the field. `⌘N` stands down too: opening the composer out from under a caret
 *    would discard what is being typed.
 *  - `Esc`/`Back` are only consumed when an overlay is really open; otherwise the event
 *    bubbles to the focused viewer/page, which owns its own dismiss.
 */
internal fun handleThreadWorkspaceKey(
    event: KeyEvent,
    textInputFocus: ThreadTextInputFocusTracker,
    shortcutOverrides: Map<String, String>,
    actions: ThreadWorkspaceShortcutActions,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val command = event.isCtrlPressed || event.isMetaPressed
    val alt = event.isAltPressed
    if (!command && !alt && event.key != Key.Escape && event.key != Key.Back &&
        textInputFocus.isFocused
    ) {
        return false
    }
    val match = WorkbenchShortcuts.resolve(
        key = event.key,
        command = command,
        shift = event.isShiftPressed,
        alt = alt,
        overrides = shortcutOverrides,
    ) ?: return false
    return when (match.id) {
        // The product workspace has no command palette; ⌘K is the board's 打开搜索, and it
        // opens the one search surface that exists rather than a second empty overlay.
        WorkbenchShortcutId.Palette,
        WorkbenchShortcutId.Search,
        -> {
            actions.openSearch()
            true
        }

        WorkbenchShortcutId.NewTopic -> {
            if (textInputFocus.isFocused) return false
            actions.compose()
            true
        }

        WorkbenchShortcutId.Refresh -> {
            actions.refresh()
            true
        }

        WorkbenchShortcutId.ThemeCycle -> {
            val cycle = actions.cycleTheme ?: return false
            cycle()
            true
        }

        WorkbenchShortcutId.NewWindow -> {
            val open = actions.newWindow ?: return false
            open()
            true
        }

        WorkbenchShortcutId.Settings -> {
            actions.openSettings()
            true
        }

        // ⌘1–⌘5 address the five primary destinations in the rail's authored order. The
        // matcher carries the slot, so a rebound ⌘1 still lands on 首页 while ⌘2 keeps 版块.
        WorkbenchShortcutId.Destination -> {
            val slot = match.destinationOrdinal ?: return false
            actions.openDestination(slot)
        }

        WorkbenchShortcutId.Back -> actions.closeOverlay()

        // Chords of the shell preview tree that the product workspace has no state for
        // (panes, rail toggles, quick panel, help sheet). They are not consumed, so the
        // focused page keeps them instead of losing the key silently. The Settings table
        // prints them under 未接入 for the same reason.
        WorkbenchShortcutId.ListOnly,
        WorkbenchShortcutId.ReadingPane,
        WorkbenchShortcutId.PaneFocus,
        WorkbenchShortcutId.QuickPanel,
        WorkbenchShortcutId.ToggleRail,
        WorkbenchShortcutId.ToggleSourceColumn,
        WorkbenchShortcutId.Help,
        -> false
    }
}
