package ai.saniou.coreui.v2.primitives

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
 * Default instance is shared, which is fine for previews: a preview never types.
 * The real shell provides its own instance per composition.
 */
val LocalThreadTextInputFocusTrackerV2 = staticCompositionLocalOf {
    ThreadTextInputFocusTrackerV2()
}
