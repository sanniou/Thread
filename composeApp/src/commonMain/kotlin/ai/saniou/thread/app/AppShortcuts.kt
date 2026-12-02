package ai.saniou.thread.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * One shell-level binding.
 *
 * [onTrigger] returns `true` when the shell consumed the event. Returning
 * `false` lets the binding give up the key so the focused screen keeps its own
 * handler: the shell never swallows Escape or Ctrl+K from a page that owns them
 * (reader search, detail-page back, in-page refresh).
 */
@Immutable
data class AppShortcut(
    val key: Key,
    val command: Boolean = true,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val enabled: Boolean = true,
    val onTrigger: () -> Boolean,
)

/** Ctrl/Cmd + 1..9 targets, positional against [Destination.shortcutOrdinal]. */
val workspaceDigitKeys: List<Key> = listOf(
    Key.One,
    Key.Two,
    Key.Three,
    Key.Four,
    Key.Five,
    Key.Six,
    Key.Seven,
    Key.Eight,
    Key.Nine,
)

/**
 * First-match-wins dispatch over an ordered registry.
 *
 * Extracted from the Compose host so the binding table can be unit tested
 * without a running composition.
 */
fun List<AppShortcut>.dispatchAppShortcut(
    key: Key,
    isKeyDown: Boolean,
    commandPressed: Boolean,
    shiftPressed: Boolean,
    altPressed: Boolean,
): Boolean {
    if (!isKeyDown) return false
    for (shortcut in this) {
        if (!shortcut.enabled) continue
        if (shortcut.key != key) continue
        if (shortcut.command && !commandPressed) continue
        if (shortcut.shift != shiftPressed) continue
        if (shortcut.alt != altPressed) continue
        if (shortcut.onTrigger()) return true
    }
    return false
}

/**
 * The single keyboard host of the shell. Everything below it (navigation rail,
 * destination content, overlays) is dispatched through one prioritized table,
 * so workspace digits, the command palette and Escape cannot register two
 * competing handlers.
 */
@Composable
fun AppShortcutHost(
    shortcuts: List<AppShortcut>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                shortcuts.dispatchAppShortcut(
                    key = event.key,
                    isKeyDown = event.type == KeyEventType.KeyDown,
                    commandPressed = event.isCtrlPressed || event.isMetaPressed,
                    shiftPressed = event.isShiftPressed,
                    altPressed = event.isAltPressed,
                )
            },
    ) {
        content()
    }
}
