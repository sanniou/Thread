package ai.saniou.coreui.v2.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2

/**
 * P13 Chip: 28dp pill inside a 44dp hit target.
 *
 * Selected = `accentSoft` fill + 1dp `accent` line + `onAccentSoft` text.
 * [onDismiss] renders a trailing `x` with its own accessible label; dismissing is
 * never the only path (the filter bar also exposes "Clear").
 */
@Composable
fun ThreadChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    count: Int? = null,
    onDismiss: (() -> Unit)? = null,
    dismissContentDescription: String = "Remove",
    role: Role = Role.Button,
    /**
     * Optional long-press action (e.g. “show who reacted” on a reaction chip).
     *
     * A null keeps the exact `selectable` semantics the chip has always had; a non-null
     * switches to `combinedClickable` so the long press is a real accessibility action
     * instead of a pointer-only overlay that would swallow the tap.
     */
    onLongClick: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val keyboardFocus = threadKeyboardFocusV2(focused)
    val showBadge = count != null && count > 0
    Box(
        modifier = modifier
            .heightIn(min = ThreadMinTouchTargetV2)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .then(
                if (onLongClick != null) {
                    Modifier
                        .semantics { this.selected = selected }
                        .combinedClickable(
                            enabled = enabled,
                            role = role,
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick,
                            onLongClick = onLongClick,
                        )
                } else {
                    Modifier.selectable(
                        selected = selected,
                        enabled = enabled,
                        role = role,
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .height(28.dp)
                .threadFocusRingV2(
                    visible = keyboardFocus,
                    cornerRadius = ThreadThemeV2.radii.full,
                    color = colors.focusRing,
                )
                .clip(RoundedCornerShape(ThreadThemeV2.radii.full))
                .background(
                    when {
                        !enabled -> Color.Transparent
                        selected -> colors.accentSoft
                        pressed || hovered -> colors.surfaceSunken
                        else -> Color.Transparent
                    },
                )
                .border(
                    width = 1.dp,
                    color = when {
                        !enabled -> colors.hairline
                        selected -> colors.accent
                        else -> colors.hairline
                    },
                    shape = RoundedCornerShape(ThreadThemeV2.radii.full),
                )
                .padding(start = 12.dp, end = if (onDismiss != null) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompositionLocalProvider(
                LocalContentColor provides chipContentColorV2(enabled, selected),
            ) {
                leadingIcon?.invoke()
                Text(
                    text = label,
                    style = ThreadThemeV2.typography.label,
                    color = chipContentColorV2(enabled, selected),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showBadge) {
                    Text(
                        text = if (count!! > 99) "99+" else count.toString(),
                        style = ThreadThemeV2.typography.micro,
                        color = if (selected) colors.onAccentSoft else colors.inkMuted,
                        maxLines = 1,
                    )
                }
            }
            if (onDismiss != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
                        .clip(RoundedCornerShape(ThreadThemeV2.radii.full))
                        .clickable(enabled = enabled, onClick = onDismiss)
                        .clearAndSetSemantics {
                            contentDescription = dismissContentDescription
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "×",
                        style = ThreadThemeV2.typography.label,
                        color = if (enabled) colors.inkMuted else colors.inkDisabled,
                    )
                }
            }
        }
    }
}

/** A toggle chip for filter bars; role Checkbox exposes selected semantics. */
@Composable
fun ThreadFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    count: Int? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    ThreadChip(
        label = label,
        onClick = onClick,
        modifier = modifier,
        selected = selected,
        enabled = enabled,
        leadingIcon = leadingIcon,
        count = count,
        role = Role.Checkbox,
    )
}

@Composable
private fun chipContentColorV2(enabled: Boolean, selected: Boolean): Color {
    val colors = ThreadThemeV2.colors
    return when {
        !enabled -> colors.inkDisabled
        selected -> colors.onAccentSoft
        else -> colors.inkSecondary
    }
}

/** Row helper so callers can lay out chips with the token gap without magic numbers. */
@Composable
fun ThreadChipRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s3),
        content = content,
    )
}
