package ai.saniou.coreui.v3.primitives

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/** Contract §4: filter / tag / count; heights 28 or 24. */
enum class V3ChipVariant(val height: Dp) {
    Filter(height = 28.dp),
    Tag(height = 24.dp),
    Count(height = 24.dp),
}

/**
 * The v3 chip.
 *
 * - `Filter` is a toggle: selected = `accentSoft` fill + `accent` label + 1dp accent
 *   line.
 * - `Tag` and `Count` are static labels; [onClick] makes them actionable buttons.
 * - [count] is only painted for the Count variant and is right-aligned, tabular.
 *
 * The pill is 24/28 tall inside a 44dp row, and the selected state is exposed as a
 * real `selected` semantic rather than only a colour.
 */
@Composable
fun V3Chip(
    label: String,
    modifier: Modifier = Modifier,
    variant: V3ChipVariant = V3ChipVariant.Filter,
    selected: Boolean = false,
    enabled: Boolean = true,
    count: Int? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val radii = ThreadV3Theme.radius
    val spacing = ThreadV3Theme.spacing
    val interaction = remember { MutableInteractionSource() }
    val state = rememberV3VisualState(interaction, enabled, loading = false, forcedState = null)
    val shape = RoundedCornerShape(radii.full)
    val isFilter = variant == V3ChipVariant.Filter
    val fill = when {
        !state.enabled -> colors.surfaceSunken
        isFilter && selected -> colors.accentSoft
        variant == V3ChipVariant.Tag -> colors.surfaceSunken
        else -> colors.surfaceRaised
    }
    val contentColor = when {
        !state.enabled -> colors.inkDisabled
        isFilter && selected -> colors.accent
        else -> colors.inkSecondary
    }
    val outline = when {
        !state.enabled -> colors.hairline
        isFilter && selected -> colors.accent
        variant == V3ChipVariant.Tag -> null
        isFilter -> colors.hairline
        else -> colors.hairline
    }
    val horizontal = if (variant == V3ChipVariant.Count) spacing.s8 else spacing.s12

    val interactionModifier = when {
        onClick == null -> Modifier
        isFilter -> Modifier.toggleable(
            value = selected,
            interactionSource = interaction,
            indication = null,
            enabled = state.enabled,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        )
        else -> Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = state.enabled,
            role = Role.Button,
            onClick = onClick,
        )
    }

    Row(
        modifier = modifier
            .heightIn(min = ThreadV3Layout.minTouchTarget)
            .hoverable(interactionSource = interaction, enabled = state.enabled)
            .then(interactionModifier)
            .semantics {
                if (!state.enabled) disabled()
                if (isFilter) this.selected = selected
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .v3FocusRing(state.keyboardFocused, radii.full, colors.focusRing)
                .clip(shape)
                .background(fill)
                .then(if (outline != null) Modifier.border(1.dp, outline, shape) else Modifier)
                .height(variant.height)
                .padding(horizontal = horizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
            BasicText(
                text = label,
                style = typography.label.copy(color = contentColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (variant == V3ChipVariant.Count && count != null) {
                BasicText(
                    text = count.toString(),
                    style = typography.label.copy(
                        color = if (selected) colors.accent else colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
    }
}
