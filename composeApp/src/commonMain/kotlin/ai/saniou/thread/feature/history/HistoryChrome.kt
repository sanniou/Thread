package ai.saniou.thread.feature.history

import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** History header, filter chips, and the inline banner: chrome only, no data decisions. */
@Composable
internal fun HistoryHeader(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "历史",
            style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
            color = colors.ink,
            maxLines = 1,
        )
        Text(
            text = "(${state.totalItems})",
            style = typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (state.items.isNotEmpty()) {
            ThreadIconButton(
                contentDescription = "导出已加载的历史",
                onClick = { onEvent(HistoryEvent.Export) },
                loading = state.exporting,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null)
            }
        }
        ThreadIconButton(
            contentDescription = "刷新历史",
            onClick = { onEvent(HistoryEvent.Refresh) },
            loading = state.phase == HistoryPhase.Refreshing,
            size = ThreadIconButtonSize.Compact,
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null)
        }
    }
}

@Composable
internal fun HistoryFilterRow(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing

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
            HistoryFilter.entries.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    onClick = { onEvent(HistoryEvent.SelectFilter(filter)) },
                    leadingIcon = if (filter == HistoryFilter.All) {
                        {
                            ThreadBadgeDot(
                                tone = ThreadBadgeTone.Accent,
                                source = state.items.firstOrNull()?.source,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
        // 清空历史 is destructive and only meaningful when there is something to
        // clear; it is confirmed before it writes.
        ThreadButton(
            onClick = { onEvent(HistoryEvent.RequestClear) },
            text = "清空历史",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = state.totalItems > 0 || state.items.isNotEmpty(),
        )
    }
}

/**
 * Recently visited forums (论坛浏览记录).
 *
 * The chips are real `ChannelVisit` rows, newest first; nothing is shown when no
 * visit was recorded. Clicking one opens that forum — the same destination the
 * forum tree would open.
 */
@Composable
internal fun HistoryChannelRow(
    state: HistoryState,
    onEvent: (HistoryEvent) -> Unit,
) {
    if (state.recentChannels.isEmpty()) return
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        state.recentChannels.forEach { channel ->
            ThreadFilterChip(
                label = channel.name,
                selected = false,
                onClick = {
                    onEvent(HistoryEvent.ChannelClicked(channel.sourceId, channel.channelId))
                },
                leadingIcon = {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Accent, source = channel.source)
                },
            )
        }
    }
}

@Composable
internal fun HistoryInlineBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warnSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = colors.warn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSize.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
    }
}

/**
 * The Library destination owns the tab switch between 收藏 / 历史 / 稍后读; that
 * segmented control lives in the library package
 * (`LibrarySectionTabs`), next to the pane that renders the three tabs.
 */
