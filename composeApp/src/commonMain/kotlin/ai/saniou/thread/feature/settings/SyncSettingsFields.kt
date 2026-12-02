package ai.saniou.thread.feature.settings

import ai.saniou.coreui.atoms.ThreadPasswordField
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier

/**
 * Secure settings field backed by [ThreadPasswordField].
 *
 * The settings screen keeps plain strings in its state (they are sent to the
 * view model, never persisted by the page). [ThreadPasswordField] is state-based,
 * so this helper mirrors the immutable value into a [TextFieldState] and reports
 * edits back, while still letting the view model clear or replace the value.
 */
@Composable
internal fun SyncedPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(initialText = value)
    LaunchedEffect(value) {
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state.text) {
        val current = state.text.toString()
        if (current != value) {
            onValueChange(current)
        }
    }
    ThreadPasswordField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        label = label,
    )
}
