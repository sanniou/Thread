package ai.saniou.coreui.design.primitives

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Counts how many text inputs currently hold keyboard focus.
 *
 * The counter lives in `design` (not in `components`) because both field primitives must
 * feed it: the design-level [ThreadField] and the component-level `ThreadTextField`. A
 * global shortcut handler (`/`, digits, `?`, or any chord the shell dispatches) must stand
 * down while the reader is typing, otherwise the character never reaches the field.
 *
 * `components.primitives` re-exports these names, so every existing call site keeps its
 * import and the shell sees one counter for both primitive families.
 */
class ThreadTextInputFocusTracker {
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
 * The default must not be a shared instance: a static default would be one object for every
 * composition in the process, so a field left focused in one screen (or one test) would make
 * every other screen's single-key chords stand down forever. Callers resolve
 * [rememberThreadTextInputFocusTracker] instead, which falls back to an instance owned by
 * the current composition.
 */
val LocalThreadTextInputFocusTracker = staticCompositionLocalOf<ThreadTextInputFocusTracker?> {
    null
}

/**
 * The tracker for this composition: the provided one (the shell owns it, so a chord the
 * shell dispatches sees the same counter a page sees), or a composition-local fallback.
 */
@Composable
fun rememberThreadTextInputFocusTracker(): ThreadTextInputFocusTracker =
    LocalThreadTextInputFocusTracker.current ?: remember { ThreadTextInputFocusTracker() }
