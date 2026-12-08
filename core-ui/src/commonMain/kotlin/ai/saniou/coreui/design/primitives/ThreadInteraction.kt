package ai.saniou.coreui.design.primitives

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The five contract states every control must be able to paint (contract §4).
 * Components derive them from real pointer/focus interactions; a caller may force
 * one for the kitchen sink or a screenshot test via `forcedState`.
 */
enum class ThreadControlState { Default, Hover, Pressed, Disabled, Loading }

/** Resolved visual state a primitive paints from, independent of how it was obtained. */
@Immutable
data class ThreadVisualState(
    val hovered: Boolean = false,
    val pressed: Boolean = false,
    val enabled: Boolean = true,
    val loading: Boolean = false,
    val keyboardFocused: Boolean = false,
) {
    val interactive: Boolean get() = enabled && !loading
}

/**
 * Collects hover/press/focus from [interactionSource], then applies a forced state
 * when the kitchen sink or a test asks for one.
 */
@Composable
fun rememberThreadVisualState(
    interactionSource: MutableInteractionSource,
    enabled: Boolean,
    loading: Boolean,
    forcedState: ThreadControlState?,
): ThreadVisualState {
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val live = ThreadVisualState(
        hovered = hovered && enabled,
        pressed = pressed && enabled && !loading,
        enabled = enabled,
        loading = loading,
        keyboardFocused = focused && keyboard,
    )
    return when (forcedState) {
        null, ThreadControlState.Default -> live
        ThreadControlState.Hover -> live.copy(hovered = true, pressed = false)
        ThreadControlState.Pressed -> live.copy(hovered = true, pressed = true)
        ThreadControlState.Disabled -> live.copy(hovered = false, pressed = false, enabled = false)
        ThreadControlState.Loading -> live.copy(pressed = false, loading = true)
    }
}

/** Focus is visible only for keyboard users (`:focus-visible`), like v2. */
@Composable
fun threadKeyboardFocusVisible(focused: Boolean): Boolean {
    if (!focused) return false
    return LocalInputModeManager.current.inputMode == InputMode.Keyboard
}

/**
 * 2dp focus ring offset 2dp outward (contract §3). Draw it on a container that is
 * not clipped by an ancestor, otherwise the outward half disappears.
 */
fun Modifier.threadFocusRing(
    visible: Boolean,
    cornerRadius: Dp,
    color: Color,
    ringWidth: Dp = 2.dp,
    offset: Dp = 2.dp,
): Modifier {
    if (!visible) return this
    return drawWithContent {
        drawContent()
        val out = offset.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(-out, -out),
            size = Size(size.width + out * 2f, size.height + out * 2f),
            cornerRadius = CornerRadius(cornerRadius.toPx() + out),
            style = Stroke(width = ringWidth.toPx()),
        )
    }
}

/** Hover state that turns itself off when the caller disables the control. */
@Composable
fun InteractionSource.threadHovered(enabled: Boolean = true): Boolean =
    if (enabled) collectIsHoveredAsState().value else false
