package ai.saniou.coreui.design.primitives

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme

/** Contract §4: plain / filled / tonal, each at 28 / 36 / 44. */
enum class ThreadIconButtonVariant { Plain, Filled, Tonal }

enum class ThreadIconButtonSize(val visual: Dp) {
    Small(visual = 28.dp),
    Medium(visual = 36.dp),
    Large(visual = 44.dp),
}

/**
 * Icon-only control. [contentDescription] is mandatory by signature, not by
 * convention, because contract §4 requires an accessible name for every one.
 *
 * The 44×44 hit target is the outer box even when the visible surface is 28dp.
 */
@Composable
fun ThreadIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ThreadIconButtonVariant = ThreadIconButtonVariant.Plain,
    size: ThreadIconButtonSize = ThreadIconButtonSize.Medium,
    enabled: Boolean = true,
    loading: Boolean = false,
    forcedState: ThreadControlState? = null,
    icon: @Composable () -> Unit,
) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val state = rememberThreadVisualState(interaction, enabled, loading, forcedState)
    val shape = RoundedCornerShape(radii.sm)
    val motion = ThreadTheme.motion
    val fill by animateColorAsState(
        targetValue = threadIconFill(variant, state, colors),
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-icon-button-fill",
    )
    val tint = threadIconTint(variant, state, colors)
    val outline = when {
        !state.enabled -> null
        variant == ThreadIconButtonVariant.Plain -> null
        variant == ThreadIconButtonVariant.Tonal -> colors.hairline
        else -> null
    }

    Box(
        modifier = modifier
            .size(ThreadLayout.minTouchTarget)
            .hoverable(interactionSource = interaction, enabled = state.interactive)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = state.interactive,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                this.contentDescription = contentDescription
                if (!state.interactive) disabled()
                if (state.loading) progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .threadFocusRing(state.keyboardFocused, radii.sm, colors.focusRing)
                .clip(shape)
                .background(fill)
                .then(if (outline != null) Modifier.border(1.dp, outline, shape) else Modifier)
                .size(size.visual),
            contentAlignment = Alignment.Center,
        ) {
            if (state.loading) ThreadArcSpinner(color = tint) else icon()
        }
    }
}

private fun threadIconFill(
    variant: ThreadIconButtonVariant,
    state: ThreadVisualState,
    colors: ThreadColorScheme,
): Color {
    if (!state.enabled) return colors.surfaceSunken
    return when (variant) {
        ThreadIconButtonVariant.Plain -> when {
            state.pressed -> lerp(colors.surfaceSunken, colors.ink, 0.06f)
            state.hovered -> colors.surfaceSunken
            else -> colors.surface.copy(alpha = 0f)
        }
        ThreadIconButtonVariant.Filled -> when {
            state.pressed -> lerp(colors.accent, colors.ink, 0.16f)
            state.hovered -> lerp(colors.accent, colors.ink, 0.08f)
            else -> colors.accent
        }
        ThreadIconButtonVariant.Tonal -> when {
            state.pressed -> lerp(colors.accentSoft, colors.accent, 0.18f)
            state.hovered -> lerp(colors.accentSoft, colors.accent, 0.10f)
            else -> colors.accentSoft
        }
    }
}

private fun threadIconTint(
    variant: ThreadIconButtonVariant,
    state: ThreadVisualState,
    colors: ThreadColorScheme,
): Color {
    if (!state.enabled) return colors.inkDisabled
    return when (variant) {
        ThreadIconButtonVariant.Plain -> colors.ink
        ThreadIconButtonVariant.Filled -> colors.onAccent
        ThreadIconButtonVariant.Tonal -> colors.accent
    }
}
