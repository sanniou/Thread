package ai.saniou.coreui.v3.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/** One tab/segment; [id] is the stable key, [label] the visible text. */
data class V3TabItem(val id: String, val label: String)

private fun requireAtMostFive(items: List<V3TabItem>) {
    require(items.size <= 5) { "Tabs/Segmented allow at most 5 items, got ${items.size}" }
}

/**
 * Tabs (contract §4): at most five, 2dp underline in `accent`, never a pill inside
 * a pill. The whole tab is the 44dp hit target.
 */
@Composable
fun V3Tabs(
    items: List<V3TabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * `true` splits the row into equal halves (a two-way switch); `false` keeps each tab at
     * its own label width, left-aligned, which is how a board's sort row reads.
     */
    stretch: Boolean = true,
) {
    requireAtMostFive(items)
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    colors.hairline,
                    Offset(0f, size.height - stroke / 2f),
                    Offset(size.width, size.height - stroke / 2f),
                    stroke,
                )
            },
    ) {
        items.forEach { item ->
            val selected = item.id == selectedId
            val interaction = remember(item.id) { MutableInteractionSource() }
            val hovered = interaction.v3Hovered()
            Box(
                modifier = Modifier
                    .then(if (stretch) Modifier.weight(1f) else Modifier)
                    .height(ThreadV3Layout.minTouchTarget)
                    .background(if (hovered && !selected) colors.surfaceSunken else colors.surface.copy(alpha = 0f))
                    .selectable(
                        selected = selected,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(item.id) },
                    )
                    .drawBehind {
                        if (selected) {
                            val stroke = 2.dp.toPx()
                            drawLine(
                                colors.accent,
                                Offset(0f, size.height - stroke / 2f),
                                Offset(size.width, size.height - stroke / 2f),
                                stroke,
                            )
                        }
                    }
                    .padding(horizontal = if (stretch) spacing.s8 else spacing.s16),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = item.label,
                    style = (if (selected) typography.bodyStrong else typography.body)
                        .copy(color = if (selected) colors.ink else colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Segmented control (contract §4): at most five options, a sunken track with a
 * raised selected segment — a filled rectangle inside a rounded track, not a pill
 * inside a pill.
 */
@Composable
fun V3Segmented(
    items: List<V3TabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    requireAtMostFive(items)
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val radii = ThreadV3Theme.radius
    val spacing = ThreadV3Theme.spacing
    val trackShape = RoundedCornerShape(radii.md)
    val segmentShape = RoundedCornerShape(radii.sm)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ThreadV3Layout.minTouchTarget)
            .clip(trackShape)
            .background(colors.surfaceSunken)
            .padding(spacing.s2)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val selected = item.id == selectedId
            val interaction = remember(item.id) { MutableInteractionSource() }
            val hovered = interaction.v3Hovered()
            val rest = if (selected) colors.surfaceRaised else colors.surfaceSunken
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(ThreadV3Layout.minTouchTarget - spacing.s4)
                    .clip(segmentShape)
                    .background(if (hovered && !selected) lerp(rest, colors.ink, 0.04f) else rest)
                    .selectable(
                        selected = selected,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(item.id) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = item.label,
                    style = (if (selected) typography.bodyStrong else typography.body)
                        .copy(color = if (selected) colors.ink else colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
