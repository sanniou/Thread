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
 * 40dp filter bar: source scope, the filters every source in scope declares, and
 * a truthful note when an aggregate source set narrows the chip list.
 *
 * Nothing here decides capability; [FeedStateV2.availableFilters] and
 * [FeedStateV2.filterRestrictionNote] already carry the resolved answer.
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
                            onClick = { onEvent(FeedEventV2.SelectSource(null)) },
                        ),
                    )
                    add(ThreadPopoverEntryV2.Divider)
                    state.sources.forEach { source ->
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = (if (source.id == state.selectedSourceId) "✓ " else "   ") +
                                    source.name,
                                onClick = { onEvent(FeedEventV2.SelectSource(source.id)) },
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
            state.availableFilters.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    // One of latest/hot/following/unread is always active, so this
                    // is a radio choice; the reducer ignores a repeat selection.
                    onClick = { onEvent(FeedEventV2.SelectFilter(filter)) },
                )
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
                Text(
                    text = "已隐藏 ${state.hiddenByFilter} 条",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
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
