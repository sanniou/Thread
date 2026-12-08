package ai.saniou.coreui.v3.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import ai.saniou.coreui.v3.tokens.ThreadV3ColorScheme
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/** Contract §4: plain / filled / tonal, each at 28 / 36 / 44. */
enum class V3IconButtonVariant { Plain, Filled, Tonal }

enum class V3IconButtonSize(val visual: Dp) {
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
fun V3IconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: V3IconButtonVariant = V3IconButtonVariant.Plain,
    size: V3IconButtonSize = V3IconButtonSize.Medium,
    enabled: Boolean = true,
    loading: Boolean = false,
    forcedState: V3ControlState? = null,
    icon: @Composable () -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val radii = ThreadV3Theme.radius
    val interaction = remember { MutableInteractionSource() }
    val state = rememberV3VisualState(interaction, enabled, loading, forcedState)
    val shape = RoundedCornerShape(radii.sm)
    val fill = v3IconFill(variant, state, colors)
    val tint = v3IconTint(variant, state, colors)
    val outline = when {
        !state.enabled -> null
        variant == V3IconButtonVariant.Plain -> null
        variant == V3IconButtonVariant.Tonal -> colors.hairline
        else -> null
    }

    Box(
        modifier = modifier
            .size(ThreadV3Layout.minTouchTarget)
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
                .v3FocusRing(state.keyboardFocused, radii.sm, colors.focusRing)
                .clip(shape)
                .background(fill)
                .then(if (outline != null) Modifier.border(1.dp, outline, shape) else Modifier)
                .size(size.visual),
            contentAlignment = Alignment.Center,
        ) {
            if (state.loading) V3ArcSpinner(color = tint) else icon()
        }
    }
}

private fun v3IconFill(
    variant: V3IconButtonVariant,
    state: V3VisualState,
    colors: ThreadV3ColorScheme,
): Color {
    if (!state.enabled) return colors.surfaceSunken
    return when (variant) {
        V3IconButtonVariant.Plain -> when {
            state.pressed -> lerp(colors.surfaceSunken, colors.ink, 0.06f)
            state.hovered -> colors.surfaceSunken
            else -> colors.surface.copy(alpha = 0f)
        }
        V3IconButtonVariant.Filled -> when {
            state.pressed -> lerp(colors.accent, colors.ink, 0.16f)
            state.hovered -> lerp(colors.accent, colors.ink, 0.08f)
            else -> colors.accent
        }
        V3IconButtonVariant.Tonal -> when {
            state.pressed -> lerp(colors.accentSoft, colors.accent, 0.18f)
            state.hovered -> lerp(colors.accentSoft, colors.accent, 0.10f)
            else -> colors.accentSoft
        }
    }
}

private fun v3IconTint(
    variant: V3IconButtonVariant,
    state: V3VisualState,
    colors: ThreadV3ColorScheme,
): Color {
    if (!state.enabled) return colors.inkDisabled
    return when (variant) {
        V3IconButtonVariant.Plain -> colors.ink
        V3IconButtonVariant.Filled -> colors.onAccent
        V3IconButtonVariant.Tonal -> colors.accent
    }
}
