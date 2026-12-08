package ai.saniou.coreui.v3.primitives

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v3.tokens.ThreadV3ColorScheme
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/** Emphasis levels of contract §4. Exactly one primary is allowed per surface. */
enum class V3ButtonVariant { Primary, Secondary, Ghost, Danger, Link }

/** Visual heights 28 / 36 / 44; every size keeps a 44dp hit target. */
enum class V3ButtonSize(val height: Dp, val horizontalPadding: Dp) {
    Small(height = 28.dp, horizontalPadding = 12.dp),
    Medium(height = 36.dp, horizontalPadding = 16.dp),
    Large(height = 44.dp, horizontalPadding = 20.dp),
}

/**
 * The v3 button.
 *
 * States: default / hover / pressed / disabled / loading. Loading keeps the label
 * and the button width, disables the click and exposes an indeterminate progress
 * range; the spinner is a static arc because contract §5 forbids infinite loops
 * outside the skeleton.
 *
 * @param forcedState kitchen-sink/screenshot override; leave null in product code
 * so pointer and keyboard interactions drive the state.
 */
@Composable
fun V3Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: V3ButtonVariant = V3ButtonVariant.Primary,
    size: V3ButtonSize = V3ButtonSize.Medium,
    enabled: Boolean = true,
    loading: Boolean = false,
    forcedState: V3ControlState? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    contentDescription: String? = null,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val radii = ThreadV3Theme.radius
    val spacing = ThreadV3Theme.spacing
    val motion = ThreadV3Theme.motion
    val interaction = remember { MutableInteractionSource() }
    val state = rememberV3VisualState(interaction, enabled, loading, forcedState)
    val shape = RoundedCornerShape(radii.sm)
    // 80ms hover/press feedback (contract §5); zero under reduced motion.
    val fill by animateColorAsState(
        targetValue = v3ButtonFill(variant, state, colors),
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "v3-button-fill",
    )
    val content by animateColorAsState(
        targetValue = v3ButtonContent(variant, state, colors),
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "v3-button-content",
    )
    val outline = v3ButtonOutline(variant, state, colors)
    val verticalInset = ((ThreadV3Layout.minTouchTarget - size.height) / 2).coerceAtLeast(0.dp)
    val textStyle = (if (size == V3ButtonSize.Small) typography.label else typography.bodyStrong)
        .copy(color = content)

    Row(
        modifier = modifier
            .heightIn(min = ThreadV3Layout.minTouchTarget)
            .hoverable(interactionSource = interaction, enabled = state.interactive)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = state.interactive,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                if (!state.interactive) disabled()
                if (state.loading) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .padding(vertical = verticalInset)
                .v3FocusRing(state.keyboardFocused, radii.sm, colors.focusRing)
                .clip(shape)
                .background(fill)
                .then(if (outline != null) Modifier.border(1.dp, outline, shape) else Modifier)
                .height(size.height)
                .padding(horizontal = size.horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (state.loading) V3ArcSpinner(color = content)
            leadingIcon?.invoke()
            BasicText(
                text = text,
                style = textStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            trailingIcon?.invoke()
        }
    }
}

/**
 * A static indeterminate arc: the loading state is informative without starting a
 * loop that reduced motion would also have to suppress.
 */
@Composable
internal fun V3ArcSpinner(
    color: Color,
    modifier: Modifier = Modifier,
    diameter: Dp = 14.dp,
) {
    androidx.compose.foundation.Canvas(modifier.size(diameter)) {
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 270f,
            useCenter = false,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun v3ButtonFill(
    variant: V3ButtonVariant,
    state: V3VisualState,
    colors: ThreadV3ColorScheme,
): Color {
    if (!state.enabled) return colors.surfaceSunken
    return when (variant) {
        V3ButtonVariant.Primary -> when {
            state.pressed -> lerp(colors.accent, colors.ink, 0.16f)
            state.hovered -> lerp(colors.accent, colors.ink, 0.08f)
            else -> colors.accent
        }
        V3ButtonVariant.Secondary, V3ButtonVariant.Ghost -> when {
            state.pressed -> lerp(colors.surfaceSunken, colors.ink, 0.06f)
            state.hovered -> colors.surfaceSunken
            else -> colors.surface.copy(alpha = 0f)
        }
        V3ButtonVariant.Danger -> when {
            state.pressed -> lerp(colors.dangerSoft, colors.danger, 0.18f)
            state.hovered -> lerp(colors.dangerSoft, colors.danger, 0.10f)
            else -> colors.dangerSoft
        }
        V3ButtonVariant.Link -> colors.surface.copy(alpha = 0f)
    }
}

private fun v3ButtonContent(
    variant: V3ButtonVariant,
    state: V3VisualState,
    colors: ThreadV3ColorScheme,
): Color {
    if (!state.enabled) return colors.inkDisabled
    return when (variant) {
        V3ButtonVariant.Primary -> colors.onAccent
        V3ButtonVariant.Secondary, V3ButtonVariant.Ghost -> colors.ink
        V3ButtonVariant.Danger -> colors.danger
        V3ButtonVariant.Link -> colors.accent
    }
}

private fun v3ButtonOutline(
    variant: V3ButtonVariant,
    state: V3VisualState,
    colors: ThreadV3ColorScheme,
): Color? {
    if (!state.enabled) return null
    return when (variant) {
        V3ButtonVariant.Secondary -> colors.hairline
        V3ButtonVariant.Danger -> colors.danger
        else -> null
    }
}
