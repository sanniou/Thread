package ai.saniou.coreui.design.primitives

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme

/** Emphasis levels of contract §4. Exactly one primary is allowed per surface. */
enum class ThreadButtonVariant { Primary, Secondary, Ghost, Danger, Link }

/** Visual heights 28 / 36 / 44; every size keeps a 44dp hit target. */
enum class ThreadButtonSize(val height: Dp, val horizontalPadding: Dp) {
    Small(height = 28.dp, horizontalPadding = 12.dp),
    Medium(height = 36.dp, horizontalPadding = 16.dp),
    Large(height = 44.dp, horizontalPadding = 20.dp),
}

/**
 * The thread button.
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
fun ThreadButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ThreadButtonVariant = ThreadButtonVariant.Primary,
    size: ThreadButtonSize = ThreadButtonSize.Medium,
    enabled: Boolean = true,
    loading: Boolean = false,
    forcedState: ThreadControlState? = null,
    /** Optional long-press companion (e.g. open the reaction palette from a like body). */
    onLongClick: (() -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    contentDescription: String? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val spacing = ThreadTheme.spacing
    val motion = ThreadTheme.motion
    val interaction = remember { MutableInteractionSource() }
    val state = rememberThreadVisualState(interaction, enabled, loading, forcedState)
    val shape = RoundedCornerShape(radii.sm)
    // 80ms hover/press feedback (contract §5); zero under reduced motion.
    val fill by animateColorAsState(
        targetValue = threadButtonFill(variant, state, colors),
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-button-fill",
    )
    val content by animateColorAsState(
        targetValue = threadButtonContent(variant, state, colors),
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-button-content",
    )
    val outline = threadButtonOutline(variant, state, colors)
    val verticalInset = ((ThreadLayout.minTouchTarget - size.height) / 2).coerceAtLeast(0.dp)
    val textStyle = (if (size == ThreadButtonSize.Small) typography.label else typography.bodyStrong)
        .copy(color = content)

    Row(
        modifier = modifier
            .heightIn(min = ThreadLayout.minTouchTarget)
            .hoverable(interactionSource = interaction, enabled = state.interactive)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = state.interactive,
                        role = Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = state.interactive,
                        role = Role.Button,
                        onClick = onClick,
                    )
                },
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
                .threadFocusRing(state.keyboardFocused, radii.sm, colors.focusRing)
                .clip(shape)
                .background(fill)
                .then(if (outline != null) Modifier.border(1.dp, outline, shape) else Modifier)
                .height(size.height)
                .padding(horizontal = size.horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (state.loading) ThreadArcSpinner(color = content)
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
internal fun ThreadArcSpinner(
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

private fun threadButtonFill(
    variant: ThreadButtonVariant,
    state: ThreadVisualState,
    colors: ThreadColorScheme,
): Color {
    if (!state.enabled) return colors.surfaceSunken
    return when (variant) {
        ThreadButtonVariant.Primary -> when {
            state.pressed -> lerp(colors.accent, colors.ink, 0.16f)
            state.hovered -> lerp(colors.accent, colors.ink, 0.08f)
            else -> colors.accent
        }
        ThreadButtonVariant.Secondary, ThreadButtonVariant.Ghost -> when {
            state.pressed -> lerp(colors.surfaceSunken, colors.ink, 0.06f)
            state.hovered -> colors.surfaceSunken
            else -> colors.surface.copy(alpha = 0f)
        }
        ThreadButtonVariant.Danger -> when {
            state.pressed -> lerp(colors.dangerSoft, colors.danger, 0.18f)
            state.hovered -> lerp(colors.dangerSoft, colors.danger, 0.10f)
            else -> colors.dangerSoft
        }
        ThreadButtonVariant.Link -> colors.surface.copy(alpha = 0f)
    }
}

private fun threadButtonContent(
    variant: ThreadButtonVariant,
    state: ThreadVisualState,
    colors: ThreadColorScheme,
): Color {
    if (!state.enabled) return colors.inkDisabled
    return when (variant) {
        ThreadButtonVariant.Primary -> colors.onAccent
        ThreadButtonVariant.Secondary, ThreadButtonVariant.Ghost -> colors.ink
        ThreadButtonVariant.Danger -> colors.danger
        ThreadButtonVariant.Link -> colors.accent
    }
}

private fun threadButtonOutline(
    variant: ThreadButtonVariant,
    state: ThreadVisualState,
    colors: ThreadColorScheme,
): Color? {
    if (!state.enabled) return null
    return when (variant) {
        ThreadButtonVariant.Secondary -> colors.hairline
        ThreadButtonVariant.Danger -> colors.danger
        else -> null
    }
}
