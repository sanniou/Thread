package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow

/**
 * 40dp filter bar: source scope, the trend scopes the source declares, the filters every source
 * in scope declares, and the read-shaping controls (`top` period, `new` subset, tags).
 *
 * Nothing here decides capability; [FeedState.availableFilters], [FeedState.supportsPeriod],
 * [FeedState.supportsSubset] and [FeedState.filterRestrictionNote] already carry the
 * resolved answer. A trend scope hides the filter chips on purpose: those axes do not apply to a
 * list the source computed itself.
 */
@Composable
internal fun FeedFilterRow(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
    /** 社交 scope entry (spec §6.2 filter bar); null renders no chip. */
    onOpenSocial: (() -> Unit)? = null,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    var sourceMenuOpen by remember { mutableStateOf(false) }
    val restrictionNote = state.filterRestrictionNote

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadTheme.window.panes.filterBarHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (onOpenSocial != null) {
                ThreadChip(label = "社交", onClick = onOpenSocial)
            }
            ThreadPopoverMenu(
                expanded = sourceMenuOpen,
                onDismissRequest = { sourceMenuOpen = false },
                items = buildList {
                    add(
                        ThreadPopoverEntry.Item(
                            label = (if (state.selectedSourceId == null) "✓ " else "   ") + "全部来源",
                            onClick = {
                                sourceMenuOpen = false
                                onEvent(FeedEvent.SelectSource(null))
                            },
                        ),
                    )
                    add(ThreadPopoverEntry.Divider)
                    state.sources.forEach { source ->
                        add(
                            ThreadPopoverEntry.Item(
                                label = (if (source.id == state.selectedSourceId) "✓ " else "   ") +
                                    source.name,
                                onClick = {
                                    sourceMenuOpen = false
                                    onEvent(FeedEvent.SelectSource(source.id))
                                },
                            ),
                        )
                    }
                },
                anchor = {
                    ThreadChip(
                        label = (state.selectedSource?.name ?: "全部来源") + " ▾",
                        onClick = { sourceMenuOpen = true },
                        leadingIcon = {
                            ThreadBadgeDot(
                                tone = ThreadBadgeTone.Source,
                                source = state.selectedSource?.accent ?: ThreadSource.Feed,
                            )
                        },
                    )
                },
            )
            // Trend scopes only exist for a single source: they are that source's own lists.
            if (state.trendTabs.isNotEmpty()) {
                ThreadFilterChip(
                    // “综合” is the ordinary feed next to the source's own trend lists; naming
                    // it 动态 would collide with the page title that scrolls to top.
                    label = "综合",
                    selected = state.trendTabId == null,
                    onClick = { onEvent(FeedEvent.SelectTrendTab(null)) },
                )
                state.trendTabs.forEach { tab ->
                    ThreadFilterChip(
                        label = tab.label,
                        selected = state.trendTabId == tab.id,
                        onClick = { onEvent(FeedEvent.SelectTrendTab(tab.id)) },
                    )
                }
            }
            if (!state.isTrendScope) {
                state.availableFilters.forEach { filter ->
                    ThreadFilterChip(
                        label = filter.label,
                        selected = state.filter == filter,
                        // One chip is always active, so this is a radio choice; a second tap on
                        // the active chip is the “return to top” gesture instead of a no-op.
                        onClick = { onEvent(FeedEvent.SelectFilter(filter)) },
                    )
                }
                FeedPeriodControl(state, onEvent)
                FeedSubsetControl(state, onEvent)
                if (state.supportsTags) {
                    TagChip(state, onEvent)
                }
            }
            if (restrictionNote != null) {
                Text(
                    text = restrictionNote,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.hiddenByFilter > 0) {
                // The count is the entry point of the manager, not a dead label.
                ThreadFilterChip(
                    label = "已隐藏 ${state.hiddenByFilter} 条",
                    selected = false,
                    onClick = { onEvent(FeedEvent.OpenBlockSheet) },
                )
            }
        }
        if (state.hasActiveFilters) {
            ThreadButton(
                onClick = { onEvent(FeedEvent.ClearFilters) },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

/** Tag scope: the chip opens the picker, and each active tag is removable in place. */
@Composable
private fun TagChip(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    if (state.tags.isEmpty()) {
        ThreadFilterChip(
            label = "标签",
            selected = false,
            onClick = { onEvent(FeedEvent.OpenTagSheet) },
        )
        return
    }
    state.tags.forEach { tag ->
        ThreadChip(
            label = tag,
            onClick = { onEvent(FeedEvent.OpenTagSheet) },
            selected = true,
            onDismiss = { onEvent(FeedEvent.SetTags(state.tags - tag)) },
            dismissContentDescription = "移除标签 $tag",
        )
    }
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    if (state.tags.size > 1) {
        Text(
            text = if (state.matchAllTags) "全部符合" else "任一符合",
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}
