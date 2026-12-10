package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.patterns.ThreadFeedCard
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.threadPointerActions
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadMinTouchTarget
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Pointer modifiers captured before a row click so Shift/Ctrl range-select works. */
internal data class FeedRowPointerModifiers(
    val shift: Boolean = false,
    val ctrl: Boolean = false,
)

/**
 * C12 FeedRow on top of the C10 grammar: a flat 76dp row, no card, no shadow — or, when the
 * reader picked 卡片视图, the same row wrapped in [ThreadFeedCard] with a two-line excerpt.
 *
 * Source identity is the dot in the badge row; unread is the dot plus weight,
 * visited rows drop to `inkSecondary`. Hover exposes save/read/more, and every
 * one of those commands also exists in the long-press / right-click menu.
 *
 * The trailing slot shows the source's heat label for a row that has no reply count (trend
 * scopes) instead of printing “0 回复”: a count the read never carried is not a zero.
 */
@Composable
internal fun FeedRow(
    item: FeedItem,
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
    /** Column count of the stream; a grid row keeps the card grammar even in “compact”. */
    columns: Int = 1,
) {
    var modifiers by remember(item.id) { mutableStateOf(FeedRowPointerModifiers()) }
    val card = state.preferences.viewMode == FeedViewMode.Card || columns > 1

    ThreadPopoverMenu(
        expanded = state.menuItemId == item.id,
        onDismissRequest = { onEvent(FeedEvent.DismissMenu) },
        items = feedMenuItems(item, state.supportsNotInterested(item), onEvent),
        modifier = Modifier
            .fillMaxWidth()
            .threadPointerActions(
                // Right-click and long-press are the same menu; the reducer owns
                // which row's menu is open, so the pointer handler is stateless.
                onSecondaryClick = { onEvent(FeedEvent.ItemLongPressed(item.id)) },
                onPrimaryPress = { shift, ctrl ->
                    modifiers = FeedRowPointerModifiers(shift = shift, ctrl = ctrl)
                },
            ),
        anchor = {
            if (card) {
                ThreadFeedCard(
                    selected = item.id in state.selectedIds,
                    highlighted = item.id == state.focusedId,
                ) {
                    FeedRowBody(item, state, onEvent, modifiers, card = true)
                }
            } else {
                FeedRowBody(item, state, onEvent, modifiers, card = false)
            }
        },
    )
}

@Composable
private fun FeedRowBody(
    item: FeedItem,
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
    modifiers: FeedRowPointerModifiers,
    card: Boolean,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window
    // A tag chip in a feed row is a route like the topic header's chips; without a host
    // opener it stays the plain label it always was.
    val openTag = LocalThreadTagOpener.current
    // 版面 chip: only a row whose source declared a board identity *and* a host that can
    // route it. Every other row keeps the channel name as the plain meta text it always had.
    val channelChip = state.supportsChannelNavigation &&
        item.channelId.isNotBlank() &&
        item.channelName.isNotBlank()
    val authorAndChannel = buildList {
        if (item.authorName.isNotBlank()) add(item.authorName)
        if (!channelChip && item.channelName.isNotBlank()) add(item.channelName)
    }
    ThreadListRow(
        title = item.title,
        onClick = {
            onEvent(
                FeedEvent.ItemClicked(
                    id = item.id,
                    additive = modifiers.ctrl,
                    range = modifiers.shift,
                ),
            )
        },
        modifier = Modifier.testTag("feed-row-${item.id}"),
        onLongClick = { onEvent(FeedEvent.ItemLongPressed(item.id)) },
        onMiddleClick = { onEvent(FeedEvent.ItemClicked(item.id)) },
        titleContent = if (card) {
            {
                Column(
                    verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
                ) {
                    Text(
                        text = item.title,
                        style = typography.sectionTitle,
                        color = if (item.unread) colors.ink else colors.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.excerpt.isNotBlank()) {
                        Text(
                            text = item.excerpt,
                            style = typography.uiBody,
                            color = colors.inkMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            null
        },
        highlighted = item.id == state.focusedId,
        minHeight = if (card) null else if (window.isPhone) 72.dp else 76.dp,
        unread = item.unread,
        selected = item.id in state.selectedIds,
        badges = {
            ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = sourceAccent(item, state))
            if (channelChip) {
                FeedChannelChip(
                    label = item.channelName,
                    accent = sourceAccent(item, state),
                    onClick = {
                        onEvent(FeedEvent.OpenChannel(item.sourceId, item.channelId))
                    },
                    modifier = Modifier.testTag("feed-channel-${item.id}"),
                )
            }
            if (item.pinned) {
                ThreadBadge(text = "置顶", tone = ThreadBadgeTone.Accent)
            }
            item.tags.take(2).forEach { tag ->
                ThreadTag(
                    text = tag,
                    modifier = if (openTag != null) {
                        Modifier.clickable { openTag(ThreadTagTarget(item.sourceId, tag)) }
                    } else {
                        Modifier
                    },
                )
            }
            if (!item.unread && item.visited) {
                ThreadBadgeDot(tone = ThreadBadgeTone.Neutral, size = 5.dp)
            }
        },
        meta = if (card) {
            (authorAndChannel + item.timeLabel)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        } else {
            item.excerpt.ifBlank { authorAndChannel.joinToString(" · ") }
        },
        trailing = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (card && item.hotLabel != null) {
                    Text(
                        text = item.hotLabel,
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                } else {
                    if (item.timeLabel.isNotBlank()) {
                        Text(
                            text = item.timeLabel,
                            style = typography.meta,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                    if (item.replyCountKnown) {
                        Text(
                            text = "${compactCountLabel(item.replyCount)} 回复",
                            style = typography.micro,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    } else if (item.hotLabel != null) {
                        Text(
                            text = item.hotLabel,
                            style = typography.micro,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
        hoverActions = {
            ThreadIconButton(
                contentDescription = if (item.saved) "取消收藏" else "收藏",
                onClick = { onEvent(FeedEvent.ToggleSaved(item.id)) },
                size = ThreadIconButtonSize.Compact,
                selected = item.saved,
            ) { Text(if (item.saved) "★" else "☆", style = typography.label) }
            ThreadIconButton(
                contentDescription = if (item.unread) "标为已读" else "标为未读",
                onClick = { onEvent(FeedEvent.ToggleRead(item.id)) },
                size = ThreadIconButtonSize.Compact,
            ) { Text(if (item.unread) "✓" else "○", style = typography.label) }
            ThreadIconButton(
                contentDescription = "更多操作",
                onClick = { onEvent(FeedEvent.ItemLongPressed(item.id)) },
                size = ThreadIconButtonSize.Compact,
            ) { Text("⋯", style = typography.label) }
        },
    )
}

@Composable
private fun sourceAccent(item: FeedItem, state: FeedState): ThreadSource =
    state.sources.firstOrNull { it.id == item.sourceId }?.accent
        ?: ai.saniou.thread.feature.dialect.SourceIdentityTable.accentFor(item.sourceId)

/**
 * 版面 chip: the row's board name as a badge inside a 44dp tap target.
 *
 * The chip is laid out at the badge's own height and the clickable target is measured with
 * `requiredSize`, so the extra target overflows the badge line invisibly instead of making
 * the title/meta lines taller — the row's text baselines stay exactly where they were before
 * the chip existed. Laying a 44dp box out inline would push both lines apart inside the
 * row's 76dp height, which is why the target is an overlay and not a bigger badge.
 */
@Composable
private fun FeedChannelChip(
    label: String,
    accent: ThreadSource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = Modifier.height(CHANNEL_CHIP_LINE_HEIGHT),
        contentAlignment = Alignment.CenterStart,
    ) {
        ThreadBadge(
            text = label,
            tone = ThreadBadgeTone.Source,
            source = accent,
        )
        Box(
            modifier = modifier
                .requiredSize(ThreadMinTouchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "打开板块 $label" },
        )
    }
}

/** Height of a [ThreadBadge] line: micro text (14dp) plus its 2dp vertical padding. */
private val CHANNEL_CHIP_LINE_HEIGHT = 18.dp

private fun feedMenuItems(
    item: FeedItem,
    supportsNotInterested: Boolean,
    onEvent: (FeedEvent) -> Unit,
): List<ThreadPopoverEntry> = buildList {
    add(
        // No key label here: `Enter`/`S`/`M` are selection-mode chords owned by the page
        // handler, and this menu can be opened on a row that is not selected. A label the
        // chord cannot honour is a lie, so the menu prints the action only.
        ThreadPopoverEntry.Item(
            label = "打开",
            onClick = { onEvent(FeedEvent.ItemClicked(item.id)) },
        ),
    )
    add(ThreadPopoverEntry.Divider)
    add(
        ThreadPopoverEntry.Item(
            label = if (item.saved) "取消收藏" else "收藏",
            onClick = { onEvent(FeedEvent.ToggleSaved(item.id)) },
        ),
    )
    add(
        ThreadPopoverEntry.Item(
            label = if (item.unread) "标为已读" else "标为未读",
            onClick = { onEvent(FeedEvent.ToggleRead(item.id)) },
        ),
    )
    add(
        ThreadPopoverEntry.Item(
            label = "选择",
            onClick = { onEvent(FeedEvent.ToggleSelected(item.id)) },
        ),
    )
    if (supportsNotInterested) {
        add(
            ThreadPopoverEntry.Item(
                label = "不感兴趣",
                onClick = { onEvent(FeedEvent.NotInterested(item.id)) },
            ),
        )
    }
    if (item.link.isNotBlank()) {
        add(ThreadPopoverEntry.Divider)
        add(
            ThreadPopoverEntry.Item(
                label = "复制链接",
                onClick = { onEvent(FeedEvent.CopyLink(item.id)) },
            ),
        )
        add(
            ThreadPopoverEntry.Item(
                label = "分享",
                onClick = { onEvent(FeedEvent.Share(item.id)) },
            ),
        )
    }
}

/**
 * C21-style selection bar for the feed: count, bulk commands, select-all and a
 * close affordance. It replaces the list header while selection mode is on.
 */
@Composable
internal fun FeedSelectionBar(
    state: FeedState,
    onEvent: (FeedEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val count = state.selectedIds.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5)
            .heightIn(min = ThreadTheme.window.panes.headerHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadIconButton(
            contentDescription = "退出多选",
            onClick = { onEvent(FeedEvent.ClearSelection) },
            size = ThreadIconButtonSize.Compact,
        ) { Text("×", style = typography.label) }
        Text(
            text = "已选 $count 项",
            style = typography.sectionTitle,
            color = colors.ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (count < state.items.size) {
            ThreadButton(
                onClick = { onEvent(FeedEvent.SelectAll) },
                text = "全选",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        ThreadButton(
            onClick = { state.selectedIds.forEach { onEvent(FeedEvent.ToggleSaved(it)) } },
            text = "收藏",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = count > 0,
        )
        ThreadButton(
            onClick = { state.selectedIds.forEach { onEvent(FeedEvent.ToggleRead(it)) } },
            text = "标为已读",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = count > 0,
        )
        if (count == 1) {
            ThreadButton(
                onClick = { onEvent(FeedEvent.Share(state.selectedIds.first())) },
                text = "分享",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}
