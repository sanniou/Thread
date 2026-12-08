package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.v2.channels.ChannelCatalogPhaseV2
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * Left column of the Channels workspace: the real channel catalog.
 *
 * Rows are the board's 56dp channel rows: a 36dp rounded tile painted from the catalog's
 * own `color` / `emoji` / `logoUrl`, the channel name at 15sp and a stats line at 11sp from
 * the real `topicCount` / `postCount` fields. The catalog carries no daily counter or
 * per-channel unread flag, so none is painted — a fabricated number is exactly what
 * contract §0.1 forbids.
 */
@Composable
fun ThreadChannelDirectoryPane(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag(ThreadChannelsTestTags.Directory),
    ) {
        ThreadPaneHeader(
            title = "板块",
            subtitle = state.selectedSource?.name,
            actions = {
                ThreadIconButton(
                    contentDescription = "刷新板块目录",
                    onClick = { onEvent(ChannelEventV2.Refresh) },
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    ThreadIcon(name = ThreadIconName.Refresh)
                }
            },
        )
        SourceStrip(
            sources = state.sources,
            selected = state.selectedSource,
            onSelect = { sourceId -> onEvent(ChannelEventV2.SelectSource(sourceId)) },
        )
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isCatalogLoading -> Column(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { ThreadSkeletonRow() }
                }

                state.catalogPhase == ChannelCatalogPhaseV2.Error -> ThreadEmpty(
                    title = "板块目录读取失败",
                    message = state.catalogError ?: "来源没有返回目录，原因未知。",
                    kind = ThreadEmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(ChannelEventV2.Retry) },
                    modifier = Modifier.align(Alignment.Center),
                )

                state.groups.isEmpty() -> ThreadEmpty(
                    title = "没有板块",
                    message = "来源返回了空目录。刷新会重新向来源请求一次。",
                    actionLabel = "刷新",
                    onAction = { onEvent(ChannelEventV2.Refresh) },
                    modifier = Modifier.align(Alignment.Center),
                )

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    state.groups.forEach { group ->
                        item(key = "group-${group.id}") {
                            GroupHeader(name = group.name, count = group.channelCount)
                        }
                        items(
                            items = group.channels.flattenWithDepth(),
                            key = { entry -> entry.channel.id },
                        ) { entry ->
                            ChannelRow(
                                channel = entry.channel,
                                depth = entry.depth,
                                selected = entry.channel.id == selectedChannelId,
                                onClick = { onSelectChannel(entry.channel.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceStrip(
    sources: List<ChannelSourceV2>,
    selected: ChannelSourceV2?,
    onSelect: (String) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    // One source cannot be switched away from, and the channel header already carries that
    // source as a badge, so a single-source strip would only repeat itself.
    if (sources.size <= 1) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        sources.forEach { source ->
            ThreadChip(
                label = source.name,
                variant = ThreadChipVariant.Filter,
                selected = source.id == selected?.id,
                onClick = { onSelect(source.id) },
            )
        }
    }
}

@Composable
private fun GroupHeader(name: String, count: Int) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = spacing.s16,
                end = spacing.s16,
                top = spacing.s12,
                bottom = spacing.s4,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = name,
            style = ThreadTheme.typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        BasicText(
            text = count.toString(),
            style = ThreadTheme.typography.label.copy(
                color = colors.inkMuted,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

/**
 * One 56dp channel row: real colour/logo/emoji tile, 15sp title, 11sp stats, selected row
 * filled with `accentSoft` (the board keeps the directory flat, so no accent bar here).
 */
@Composable
private fun ChannelRow(
    channel: ChannelItemV2,
    depth: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val motion = ThreadTheme.motion
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-channel-row-background",
    )
    // The board prints compact figures above the row's 11sp stats line; the header below
    // carries the labelled totals, so the directory never repeats that exact string.
    val stats = listOfNotNull(
        channel.topicCount?.let { threadCompactCount(it) },
        channel.postCount?.let { threadCompactCount(it) },
    ).joinToString(" · ").ifBlank { channel.description }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(ThreadLayout.listRowHeight)
            // The board insets the selected/hovered plate by 8/4 with the 10dp radius;
            // the row's hit area stays the full column width.
            .drawBehind {
                val insetX = spacing.s8.toPx()
                val insetY = spacing.s4.toPx()
                drawRoundRect(
                    color = background,
                    topLeft = Offset(insetX, insetY),
                    size = Size(size.width - insetX * 2, size.height - insetY * 2),
                    cornerRadius = CornerRadius(radii.md.toPx()),
                )
            }
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = spacing.s16 + spacing.s16 * depth, end = spacing.s12)
            .semantics { if (selected) this.selected = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ChannelTile(channel = channel)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = channel.title,
                style = typography.listTitle.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (stats.isNotBlank()) {
                BasicText(
                    text = stats,
                    style = typography.label.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 36dp rounded tile: the source logo when it sent one, else its emoji on its own colour. */
@Composable
private fun ChannelTile(channel: ChannelItemV2) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val shape = RoundedCornerShape(radii.md)
    val tileColor = threadChannelColor(channel.color) ?: colors.accentSoft
    Box(
        modifier = Modifier
            .size(ThreadLayout.channelTile)
            .clip(shape)
            .background(tileColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !channel.logoUrl.isNullOrBlank() -> ThreadRemoteImage(
                url = channel.logoUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            !channel.emoji.isNullOrBlank() -> BasicText(
                text = channel.emoji,
                style = typography.title.copy(color = colors.ink, lineHeight = typography.title.fontSize),
                maxLines = 1,
            )

            else -> BasicText(
                text = channel.title.take(1),
                style = typography.heading.copy(color = colors.onAccentSoft),
                maxLines = 1,
            )
        }
    }
}

/**
 * Compact figure for the directory's 11sp stats line: `842`, `8.7k`, `12.5k`, `1.2m`.
 * Computed from the catalog's real counts, never a placeholder.
 */
internal fun threadCompactCount(value: Long): String = when {
    value < 1_000 -> value.toString()
    value < 1_000_000 -> threadDecimal(value / 1_000.0) + "k"
    else -> threadDecimal(value / 1_000_000.0) + "m"
}

private fun threadDecimal(value: Double): String {
    val tenths = (value * 10).toLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

/**
 * Parses the catalog's hex colour (`#RRGGBB` or `#AARRGGBB`, `#` optional). Anything else
 * returns null so the tile falls back to `accentSoft` instead of an invented hue.
 */
internal fun threadChannelColor(hex: String?): Color? {
    val cleaned = hex?.trim()?.removePrefix("#") ?: return null
    val value = cleaned.toLongOrNull(16) ?: return null
    return when (cleaned.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> null
    }
}

private class ChannelEntry(val channel: ChannelItemV2, val depth: Int)

/** Flattens the real sub-channel tree so a nested category still renders one row each. */
private fun List<ChannelItemV2>.flattenWithDepth(depth: Int = 0): List<ChannelEntry> =
    flatMap { channel ->
        listOf(ChannelEntry(channel, depth)) + channel.children.flattenWithDepth(depth + 1)
    }
