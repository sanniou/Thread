package ai.saniou.coreui.components.patterns

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.theme.ThreadElevationLevel
import ai.saniou.coreui.components.theme.ThreadTheme

/** A command item. Filtering is the caller's responsibility (`sections` arrives filtered). */
@Immutable
data class ThreadCommandItem(
    val id: String,
    val label: String,
    val shortcut: String? = null,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
)

@Immutable
data class ThreadCommandSection(
    val title: String,
    val items: List<ThreadCommandItem>,
)

/**
 * C03 CommandPaletteSurface: 640 x min(560, 70vh), e2, radius 16.
 *
 * The surface is positioning-agnostic (the shell offsets it to 15vh). It owns the
 * query field, sections, active-row highlight and keyboard loop (↑/↓/Home/End,
 * Enter, Esc). Recent commands are expected to be first in [sections].
 */
@Composable
fun ThreadCommandPaletteSurface(
    query: String,
    onQueryChange: (String) -> Unit,
    sections: List<ThreadCommandSection>,
    onSelect: (ThreadCommandItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search commands…",
    emptyText: String = "No matching command",
    autoFocus: Boolean = true,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val window = ThreadTheme.window
    val focusRequester = remember { FocusRequester() }
    val flatItems = sections.flatMap { it.items }
    var activeIndex by remember(flatItems) { mutableIntStateOf(flatItems.indexOfFirst { it.enabled }) }

    LaunchedEffect(autoFocus) {
        if (autoFocus) focusRequester.requestFocus()
    }

    val paletteWidth = minOf(window.panes.commandPaletteWidth, window.width)
    val maxHeight = minOf(
        window.panes.commandPaletteMaxHeight,
        window.height * 0.7f,
    )

    ThreadSurface(
        modifier = modifier
            .width(paletteWidth)
            .heightIn(max = maxHeight)
            .semantics { contentDescription = "Command palette" },
        shape = RoundedCornerShape(ThreadTheme.radii.lg),
        color = colors.surfaceRaised,
        elevation = ThreadElevationLevel.E2,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ThreadSearchField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.s4)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Escape -> {
                                onDismiss()
                                true
                            }

                            Key.DirectionDown -> {
                                activeIndex = nextEnabledIndex(flatItems, activeIndex, forward = true)
                                true
                            }

                            Key.DirectionUp -> {
                                activeIndex = nextEnabledIndex(flatItems, activeIndex, forward = false)
                                true
                            }

                            Key.MoveHome -> {
                                activeIndex = flatItems.indexOfFirst { it.enabled }
                                true
                            }

                            Key.MoveEnd -> {
                                activeIndex = flatItems.indexOfLast { it.enabled }
                                true
                            }

                            Key.Enter, Key.NumPadEnter -> {
                                flatItems.getOrNull(activeIndex)?.takeIf { it.enabled }?.let(onSelect)
                                true
                            }

                            else -> false
                        }
                    },
                placeholder = placeholder,
                focusRequester = focusRequester,
            )
            ThreadDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = spacing.s2),
            ) {
                if (flatItems.isEmpty()) {
                    Text(
                        text = emptyText,
                        style = typography.uiBody,
                        color = colors.inkMuted,
                        modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s5),
                    )
                } else {
                    var flatIndex = 0
                    sections.forEach { section ->
                        val sectionStart = flatIndex
                        Text(
                            text = section.title,
                            style = typography.meta,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(
                                start = spacing.s5,
                                end = spacing.s5,
                                top = spacing.s3,
                                bottom = spacing.s1,
                            ),
                            maxLines = 1,
                        )
                        section.items.forEach { item ->
                            val index = flatIndex
                            val active = index == activeIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .background(
                                        if (active) colors.surfaceSunken else colors.surfaceRaised,
                                    )
                                    .clickable(
                                        enabled = item.enabled,
                                        onClick = {
                                            if (index != activeIndex) activeIndex = index
                                            onSelect(item)
                                        },
                                    )
                                    .padding(horizontal = spacing.s5),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                            ) {
                                if (item.icon != null) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = if (item.enabled) colors.inkSecondary else colors.inkDisabled,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(
                                    text = item.label,
                                    style = typography.label,
                                    color = if (item.enabled) colors.ink else colors.inkDisabled,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (item.shortcut != null) {
                                    Text(
                                        text = item.shortcut,
                                        style = typography.meta,
                                        color = colors.inkMuted,
                                        maxLines = 1,
                                    )
                                }
                            }
                            flatIndex++
                        }
                        if (sectionStart == flatIndex) {
                            // Empty section: keep the header visible without inventing rows.
                        }
                    }
                }
            }
            ThreadDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5, vertical = spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Text(
                    text = "↑↓ 导航 · ↵ 选择 · Esc 关闭",
                    style = typography.meta,
                    color = colors.inkMuted,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(width = 18.dp, height = 1.dp)
                        .background(colors.hairline),
                )
            }
        }
    }
}

private fun nextEnabledIndex(
    items: List<ThreadCommandItem>,
    current: Int,
    forward: Boolean,
): Int {
    val enabled = items.indices.filter { items[it].enabled }
    if (enabled.isEmpty()) return -1
    val position = enabled.indexOf(current)
    val next = if (position == -1) {
        0
    } else {
        (position + if (forward) 1 else -1).mod(enabled.size)
    }
    return enabled[next]
}
