package ai.saniou.coreui.design.primitives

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
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme

/**
 * One tab/segment; [id] is the stable key, [label] the visible text.
 *
 * [count] is how many results this tab really holds, when the answer that produced it
 * carried one. `null` means "not known" and renders the bare label: a tab never guesses a
 * number it was not told.
 */
data class ThreadTabItem(
    val id: String,
    val label: String,
    val count: Int? = null,
) {
    /** The one place a count becomes visible text, so both tab primitives agree. */
    fun countedLabel(): String = if (count == null) label else "$label $count"
}

private fun requireAtMostFive(items: List<ThreadTabItem>) {
    require(items.size <= 5) { "Tabs/Segmented allow at most 5 items, got ${items.size}" }
}

/**
 * Tabs (contract §4): at most five, 2dp underline in `accent`, never a pill inside
 * a pill. The whole tab is the 44dp hit target.
 */
@Composable
fun ThreadTabs(
    items: List<ThreadTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * `true` splits the row into equal halves (a two-way switch); `false` keeps each tab at
     * its own label width, left-aligned, which is how a board's sort row reads.
     */
    stretch: Boolean = true,
    /** The single label lambda: a tab never formats its own text. */
    label: (ThreadTabItem) -> String = ThreadTabItem::countedLabel,
) {
    requireAtMostFive(items)
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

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
            val hovered = interaction.threadHovered()
            Box(
                modifier = Modifier
                    .then(if (stretch) Modifier.weight(1f) else Modifier)
                    .height(ThreadLayout.minTouchTarget)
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
                    text = label(item),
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
fun ThreadSegmented(
    items: List<ThreadTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** The single label lambda: a segment never formats its own text. */
    label: (ThreadTabItem) -> String = ThreadTabItem::countedLabel,
) {
    requireAtMostFive(items)
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val spacing = ThreadTheme.spacing
    val trackShape = RoundedCornerShape(radii.md)
    val segmentShape = RoundedCornerShape(radii.sm)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ThreadLayout.minTouchTarget)
            .clip(trackShape)
            .background(colors.surfaceSunken)
            .padding(spacing.s2)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val selected = item.id == selectedId
            val interaction = remember(item.id) { MutableInteractionSource() }
            val hovered = interaction.threadHovered()
            val rest = if (selected) colors.surfaceRaised else colors.surfaceSunken
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(ThreadLayout.minTouchTarget - spacing.s4)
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
                    text = label(item),
                    style = (if (selected) typography.bodyStrong else typography.body)
                        .copy(color = if (selected) colors.ink else colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
