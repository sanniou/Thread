package ai.saniou.coreui.v2.primitives

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.hoverable
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** Emphasis of a [ThreadIconButton] (spec P04: ghost / soft / solid). */
enum class ThreadIconButtonEmphasisV2 { Ghost, Soft, Solid }

/** Visual sizes; the interactive target is always 44x44. */
enum class ThreadIconButtonSizeV2(val visualSize: Dp) {
    Compact(28.dp),
    Regular(36.dp),
    Large(44.dp),
}

/**
 * Icon-only action with a mandatory [contentDescription] (spec P04).
 *
 * The visual box is [ThreadIconButtonSizeV2.visualSize], the hit target is 44dp.
 * [loading] replaces the icon with a spinner and disables the action.
 */
@Composable
fun ThreadIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    selected: Boolean = false,
    emphasis: ThreadIconButtonEmphasisV2 = ThreadIconButtonEmphasisV2.Ghost,
    size: ThreadIconButtonSizeV2 = ThreadIconButtonSizeV2.Regular,
    icon: @Composable () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val motion = ThreadThemeV2.motion
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)
    val clickEnabled = enabled && !loading

    val fill = when {
        !enabled -> Color.Transparent
        selected -> colors.accentSoft
        emphasis == ThreadIconButtonEmphasisV2.Solid -> when {
            pressed -> colors.accentPressed
            hovered -> colors.accentHover
            else -> colors.accent
        }

        emphasis == ThreadIconButtonEmphasisV2.Soft -> when {
            pressed -> colors.accentSoft
            hovered -> colors.accentSoft
            else -> colors.surfaceSunken
        }

        else -> when {
            pressed -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        }
    }
    val contentColor = when {
        !enabled -> colors.inkDisabled
        selected -> colors.onAccentSoft
        emphasis == ThreadIconButtonEmphasisV2.Solid -> colors.onAccent
        else -> colors.inkSecondary
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed && clickEnabled) 0.985f else 1f,
        animationSpec = motion.tweenSpec(motion.pressMs),
        label = "thread-icon-button-press",
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = ThreadMinTouchTargetV2, minHeight = ThreadMinTouchTargetV2)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = clickEnabled)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = clickEnabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.contentDescription = contentDescription
                if (!clickEnabled) disabled()
                if (loading) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size.visualSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .threadFocusRingV2(
                    visible = keyboardFocus,
                    cornerRadius = size.visualSize / 2,
                    color = colors.focusRing,
                )
                .clip(CircleShape)
                .background(fill),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                if (loading) {
                    ThreadSpinner(
                        modifier = Modifier.clearAndSetSemantics { },
                        size = 16.dp,
                        color = contentColor,
                    )
                } else {
                    icon()
                }
            }
        }
    }
}
