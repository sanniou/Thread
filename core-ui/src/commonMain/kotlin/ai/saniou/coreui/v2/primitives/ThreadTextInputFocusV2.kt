package ai.saniou.coreui.v2.primitives

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Counts how many [ThreadTextField]s currently hold keyboard focus.
 *
 * Global single-key shortcuts (`/`, digits, `?`) must stand down while the user is
 * typing, otherwise the character never reaches the field. The shell reads
 * [isFocused] inside its key handler; fields register themselves through
 * [LocalThreadTextInputFocusTrackerV2], which the shell provides above the page
 * content so the counter is visible to the handler.
 */
class ThreadTextInputFocusTrackerV2 {
    var focusCount by mutableStateOf(0)
        private set

    val isFocused: Boolean
        get() = focusCount > 0

    internal fun acquire() {
        focusCount += 1
    }

    internal fun release() {
        focusCount = (focusCount - 1).coerceAtLeast(0)
    }
}

/**
 * Null when nobody above provides a tracker.
 *
 * The default must not be a shared instance: a static default would be one object for
 * every composition in the process, so a field left focused in one screen (or one test)
 * would make every other screen's single-key chords stand down forever. Callers resolve
 * [rememberThreadTextInputFocusTrackerV2] instead, which falls back to an instance owned
 * by the current composition.
 */
val LocalThreadTextInputFocusTrackerV2 = staticCompositionLocalOf<ThreadTextInputFocusTrackerV2?> {
    null
}

/**
 * The tracker for this composition: the provided one (the shell owns it, so a chord the
 * shell dispatches sees the same counter a page sees), or a composition-local fallback.
 */
@Composable
fun rememberThreadTextInputFocusTrackerV2(): ThreadTextInputFocusTrackerV2 =
    LocalThreadTextInputFocusTrackerV2.current ?: remember { ThreadTextInputFocusTrackerV2() }
