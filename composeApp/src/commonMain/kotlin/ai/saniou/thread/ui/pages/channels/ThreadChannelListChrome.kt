package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Text + chevron popup that replaces the old segmented scope pill. */
@Composable
internal fun ChannelScopeMenu(
    scope: ThreadChannelScope,
    onScopeChange: (ThreadChannelScope) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadPopoverMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        items = ThreadChannelScope.entries.map { option ->
            ThreadPopoverEntry.Item(
                label = if (option == scope) "✓ ${option.label}" else option.label,
                onClick = { onScopeChange(option) },
            )
        },
        anchor = {
            Row(
                modifier = Modifier
                    .testTag(ThreadChannelsTestTags.ScopeControl)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = { expanded = true },
                    )
                    .padding(vertical = spacing.s8, horizontal = spacing.s4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                BasicText(
                    text = "推荐 · 关注",
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                )
                BasicText(
                    text = "▾",
                    style = typography.label.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        },
    )
}

/**
 * Primary search entry: an input-looking row that opens the global Search surface instead
 * of filtering only the catalog. The 筛选 key is the secondary, local catalog filter.
 */
@Composable
internal fun ChannelSearchEntry(
    onOpenSearch: () -> Unit,
    filterOpen: Boolean,
    hasFilter: Boolean,
    onToggleFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val shape = RoundedCornerShape(radii.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(shape)
            .background(colors.surfaceRaised)
            .border(1.dp, colors.hairline, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onOpenSearch,
            )
            .testTag(ThreadChannelsTestTags.GlobalSearch)
            .padding(horizontal = spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadIcon(
            name = ThreadIconName.Search,
            size = ThreadLayout.iconSmall,
            tint = colors.inkMuted,
        )
        BasicText(
            text = "搜索帖子、板块或用户",
            modifier = Modifier.weight(1f),
            style = typography.body.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        BasicText(
            text = "筛选",
            modifier = Modifier
                .clip(RoundedCornerShape(radii.sm))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onToggleFilter,
                )
                .testTag(ThreadChannelsTestTags.FilterToggle)
                .padding(horizontal = spacing.s8, vertical = spacing.s6),
            style = typography.label.copy(
                color = if (filterOpen || hasFilter) colors.accent else colors.inkMuted,
            ),
            maxLines = 1,
        )
    }
}

