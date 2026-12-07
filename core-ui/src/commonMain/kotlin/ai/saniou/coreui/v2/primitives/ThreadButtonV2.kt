package ai.saniou.coreui.v2.primitives

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** Emphasis of a [ThreadButton] (spec P05: solid/soft/outline/ghost/danger). */
enum class ThreadButtonVariant { Primary, Secondary, Quiet, Destructive }

/** Visual heights; every button keeps a 44dp interactive target around them. */
enum class ThreadButtonSize(
    val visualHeight: Dp,
    val horizontalPadding: Dp,
    val contentGap: Dp,
) {
    Compact(visualHeight = 28.dp, horizontalPadding = 12.dp, contentGap = 6.dp),
    Regular(visualHeight = 36.dp, horizontalPadding = 16.dp, contentGap = 8.dp),
    Large(visualHeight = 44.dp, horizontalPadding = 20.dp, contentGap = 8.dp),
}

/**
 * The single v2 button.
 *
 * States: default / hover (`accentSoft` tint) / pressed (`accentPressed` + 0.985
 * scale) / focused (2dp ring, keyboard only) / disabled / loading (spinner left,
 * label stays, width locked, interaction disabled).
 *
 * Disabled fill is `surfaceSunken` with `inkDisabled` text because a solid accent
 * fill with a disabled label cannot meet contrast. That is a deliberate spec
 * decision for v2 (the spec only says "no fill change, inkDisabled text").
 */
@Composable
fun ThreadButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    variant: ThreadButtonVariant = ThreadButtonVariant.Primary,
    size: ThreadButtonSize = ThreadButtonSize.Regular,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    contentDescription: String? = null,
    /**
     * Optional long-press companion to [onClick] (e.g. open the reaction palette from the
     * like button). Null keeps the plain `clickable` semantics; non-null uses
     * `combinedClickable`, so the hold is an accessibility action rather than a swallowed tap.
     */
    onLongClick: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val motion = ThreadThemeV2.motion

    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)

    val clickEnabled = enabled && !loading
    val shape = RoundedCornerShape(radii.sm)
    val fill = threadButtonFillV2(variant, enabled, hovered, pressed)
    val contentColor = threadButtonContentColorV2(variant, enabled, hovered, pressed)
    val borderColor = if (variant == ThreadButtonVariant.Secondary) {
        if (enabled) colors.controlLine else colors.hairline
    } else {
        null
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed && clickEnabled) 0.985f else 1f,
        animationSpec = motion.tweenSpec(motion.pressMs),
        label = "thread-button-press",
    )
    val verticalInset = ((ThreadMinTouchTargetV2 - size.visualHeight) / 2).coerceAtLeast(0.dp)

    Row(
        modifier = modifier
            .heightIn(min = ThreadMinTouchTargetV2)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = clickEnabled)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = clickEnabled,
                        role = Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = clickEnabled,
                        role = Role.Button,
                        onClick = onClick,
                    )
                },
            )
            .semantics {
                if (!clickEnabled) disabled()
                if (loading) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .padding(vertical = verticalInset)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .threadFocusRingV2(
                    visible = keyboardFocus,
                    cornerRadius = radii.sm,
                    color = colors.focusRing,
                )
                .clip(shape)
                .background(fill)
                .then(
                    if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier,
                )
                .defaultMinSize(minWidth = 64.dp, minHeight = size.visualHeight)
                .padding(horizontal = size.horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(size.contentGap),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                if (loading) {
                    ThreadSpinner(
                        modifier = Modifier.clearAndSetSemantics { },
                        size = 16.dp,
                        color = contentColor,
                    )
                } else {
                    leadingIcon?.invoke()
                }
                Text(
                    text = text,
                    style = typography.label,
                    color = contentColor,
                    maxLines = 1,
                )
                if (!loading) {
                    trailingIcon?.invoke()
                }
            }
        }
    }
}

@Composable
private fun threadButtonFillV2(
    variant: ThreadButtonVariant,
    enabled: Boolean,
    hovered: Boolean,
    pressed: Boolean,
): Color {
    val colors = ThreadThemeV2.colors
    if (!enabled) {
        return when (variant) {
            ThreadButtonVariant.Secondary, ThreadButtonVariant.Quiet -> Color.Transparent
            ThreadButtonVariant.Primary, ThreadButtonVariant.Destructive -> colors.surfaceSunken
        }
    }
    return when (variant) {
        ThreadButtonVariant.Primary -> when {
            pressed -> colors.accentPressed
            hovered -> colors.accentHover
            else -> colors.accent
        }

        ThreadButtonVariant.Destructive -> when {
            pressed || hovered -> colors.dangerSoft
            else -> colors.danger
        }

        ThreadButtonVariant.Secondary, ThreadButtonVariant.Quiet -> when {
            pressed -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        }
    }
}

@Composable
private fun threadButtonContentColorV2(
    variant: ThreadButtonVariant,
    enabled: Boolean,
    hovered: Boolean,
    pressed: Boolean,
): Color {
    val colors = ThreadThemeV2.colors
    if (!enabled) return colors.inkDisabled
    return when (variant) {
        ThreadButtonVariant.Primary -> colors.onAccent
        ThreadButtonVariant.Destructive ->
            if (pressed || hovered) colors.danger else colors.onAccent

        ThreadButtonVariant.Secondary, ThreadButtonVariant.Quiet -> colors.ink
    }
}
