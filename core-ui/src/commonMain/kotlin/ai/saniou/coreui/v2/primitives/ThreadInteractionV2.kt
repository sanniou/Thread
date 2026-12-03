package ai.saniou.coreui.v2.primitives

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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

/** Minimum touch target for every interactive primitive (spec §5.2). */
val ThreadMinTouchTargetV2: Dp = 44.dp

/** Larger target reserved for primary navigation and composer send. */
val ThreadPrimaryTouchTargetV2: Dp = 48.dp

/**
 * Draws the 2dp focus ring, offset 2dp outward, radius + 2 (spec §2.7).
 *
 * The ring is drawn *outside* the content box; use it on a container that is not
 * clipped by an ancestor. Colour always comes from `colors.focusRing`.
 */
fun Modifier.threadFocusRingV2(
    visible: Boolean,
    cornerRadius: Dp,
    color: Color,
    ringWidth: Dp = 2.dp,
    offset: Dp = 2.dp,
): Modifier {
    if (!visible) return this
    return drawWithContent {
        drawContent()
        val off = offset.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(-off, -off),
            size = Size(size.width + off * 2f, size.height + off * 2f),
            cornerRadius = CornerRadius(cornerRadius.toPx() + off),
            style = Stroke(width = ringWidth.toPx()),
        )
    }
}

/**
 * Focus is only *visible* for keyboard users (`:focus-visible` semantics).
 * Pointer focus still moves the caret/selection but does not paint a ring.
 */
@Composable
fun threadKeyboardFocusV2(focused: Boolean): Boolean {
    if (!focused) return false
    return LocalInputModeManager.current.inputMode == InputMode.Keyboard
}

@Composable
fun InteractionSource.threadHoveredV2(enabled: Boolean = true): State<Boolean> =
    if (enabled) collectIsHoveredAsState() else HoveredFalse

@Composable
fun InteractionSource.threadPressedV2(enabled: Boolean = true): State<Boolean> =
    if (enabled) collectIsPressedAsState() else PressedFalse

@Composable
fun InteractionSource.threadFocusedV2(enabled: Boolean = true): State<Boolean> =
    if (enabled) collectIsFocusedAsState() else FocusedFalse

/** 1dp input/control outline; use `controlLine`, never an alpha border. */
@Composable
fun Modifier.threadControlOutlineV2(
    color: Color,
    shape: androidx.compose.ui.graphics.Shape,
    width: Dp = 1.dp,
): Modifier = border(width, color, shape)

private val HoveredFalse: State<Boolean> = object : State<Boolean> {
    override val value: Boolean = false
}

private val PressedFalse: State<Boolean> = object : State<Boolean> {
    override val value: Boolean = false
}

private val FocusedFalse: State<Boolean> = object : State<Boolean> {
    override val value: Boolean = false
}
