package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * Nothing here decides capability; [FeedStateV2.availableFilters], [FeedStateV2.supportsPeriod],
 * [FeedStateV2.supportsSubset] and [FeedStateV2.filterRestrictionNote] already carry the
 * resolved answer. A trend scope hides the filter chips on purpose: those axes do not apply to a
 * list the source computed itself.
 */
@Composable
internal fun FeedFilterRowV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
    /** 社交 scope entry (spec §6.2 filter bar); null renders no chip. */
    onOpenSocial: (() -> Unit)? = null,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    var sourceMenuOpen by remember { mutableStateOf(false) }
    val restrictionNote = state.filterRestrictionNote

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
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
                        ThreadPopoverEntryV2.Item(
                            label = (if (state.selectedSourceId == null) "✓ " else "   ") + "全部来源",
                            onClick = {
                                sourceMenuOpen = false
                                onEvent(FeedEventV2.SelectSource(null))
                            },
                        ),
                    )
                    add(ThreadPopoverEntryV2.Divider)
                    state.sources.forEach { source ->
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = (if (source.id == state.selectedSourceId) "✓ " else "   ") +
                                    source.name,
                                onClick = {
                                    sourceMenuOpen = false
                                    onEvent(FeedEventV2.SelectSource(source.id))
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
                                source = state.selectedSource?.accent ?: ThreadSourceV2.Feed,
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
                    onClick = { onEvent(FeedEventV2.SelectTrendTab(null)) },
                )
                state.trendTabs.forEach { tab ->
                    ThreadFilterChip(
                        label = tab.label,
                        selected = state.trendTabId == tab.id,
                        onClick = { onEvent(FeedEventV2.SelectTrendTab(tab.id)) },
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
                        onClick = { onEvent(FeedEventV2.SelectFilter(filter)) },
                    )
                }
                FeedPeriodControlV2(state, onEvent)
                FeedSubsetControlV2(state, onEvent)
                if (state.supportsTags) {
                    TagChipV2(state, onEvent)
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
                    onClick = { onEvent(FeedEventV2.OpenBlockSheet) },
                )
            }
        }
        if (state.hasActiveFilters) {
            ThreadButton(
                onClick = { onEvent(FeedEventV2.ClearFilters) },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

/** Tag scope: the chip opens the picker, and each active tag is removable in place. */
@Composable
private fun TagChipV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    if (state.tags.isEmpty()) {
        ThreadFilterChip(
            label = "标签",
            selected = false,
            onClick = { onEvent(FeedEventV2.OpenTagSheet) },
        )
        return
    }
    state.tags.forEach { tag ->
        ThreadChip(
            label = tag,
            onClick = { onEvent(FeedEventV2.OpenTagSheet) },
            selected = true,
            onDismiss = { onEvent(FeedEventV2.SetTags(state.tags - tag)) },
            dismissContentDescription = "移除标签 $tag",
        )
    }
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    if (state.tags.size > 1) {
        Text(
            text = if (state.matchAllTags) "全部符合" else "任一符合",
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}
