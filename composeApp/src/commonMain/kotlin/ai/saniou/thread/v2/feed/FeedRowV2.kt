package ai.saniou.thread.v2.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2

/** Pointer modifiers captured before a row click so Shift/Ctrl range-select works. */
internal data class FeedRowPointerModifiersV2(
    val shift: Boolean = false,
    val ctrl: Boolean = false,
)

/**
 * C12 FeedRow on top of the C10 grammar: a flat 76dp row, no card, no shadow.
 *
 * Source identity is the dot in the badge row; unread is the dot plus weight,
 * visited rows drop to `inkSecondary`. Hover exposes save/read/more, and every
 * one of those commands also exists in the long-press / right-click menu.
 */
@Composable
internal fun FeedRowV2(
    item: FeedItemV2,
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    var modifiers by remember(item.id) { mutableStateOf(FeedRowPointerModifiersV2()) }

    ThreadPopoverMenu(
        expanded = state.menuItemId == item.id,
        onDismissRequest = { onEvent(FeedEventV2.DismissMenu) },
        items = feedMenuItems(item, state.supportsNotInterested(item), onEvent),
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(item.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type != PointerEventType.Press) continue
                        if (event.buttons.isSecondaryPressed) {
                            event.changes.forEach { it.consume() }
                            onEvent(FeedEventV2.ItemLongPressed(item.id))
                        } else {
                            modifiers = FeedRowPointerModifiersV2(
                                shift = event.keyboardModifiers.isShiftPressed,
                                ctrl = event.keyboardModifiers.isCtrlPressed ||
                                    event.keyboardModifiers.isMetaPressed,
                            )
                        }
                    }
                }
            },
        anchor = {
            ThreadListRow(
                title = item.title,
                onClick = {
                    onEvent(
                        FeedEventV2.ItemClicked(
                            id = item.id,
                            additive = modifiers.ctrl,
                            range = modifiers.shift,
                        ),
                    )
                },
                onLongClick = { onEvent(FeedEventV2.ItemLongPressed(item.id)) },
                minHeight = if (window.isPhone) 72.dp else 76.dp,
                unread = item.unread,
                selected = item.id in state.selectedIds,
                badges = {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = sourceAccent(item, state))
                    if (item.pinned) {
                        ThreadBadge(text = "置顶", tone = ThreadBadgeTone.Accent)
                    }
                    item.tags.take(2).forEach { tag -> ThreadTag(text = tag) }
                    if (!item.unread && item.visited) {
                        ThreadBadgeDot(tone = ThreadBadgeTone.Neutral, size = 5.dp)
                    }
                },
                meta = item.excerpt.ifBlank {
                    listOf(item.authorName, item.channelName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                },
                trailing = {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.timeLabel,
                            style = typography.meta,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                        Text(
                            text = "${compactCountLabelV2(item.replyCount)} 回复",
                            style = typography.micro,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                },
                hoverActions = {
                    ThreadIconButton(
                        contentDescription = if (item.saved) "取消收藏" else "收藏",
                        onClick = { onEvent(FeedEventV2.ToggleSaved(item.id)) },
                        size = ThreadIconButtonSizeV2.Compact,
                        selected = item.saved,
                    ) { Text(if (item.saved) "★" else "☆", style = typography.label) }
                    ThreadIconButton(
                        contentDescription = if (item.unread) "标为已读" else "标为未读",
                        onClick = { onEvent(FeedEventV2.ToggleRead(item.id)) },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text(if (item.unread) "✓" else "○", style = typography.label) }
                    ThreadIconButton(
                        contentDescription = "更多操作",
                        onClick = { onEvent(FeedEventV2.ItemLongPressed(item.id)) },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("⋯", style = typography.label) }
                },
            )
        },
    )
}

@Composable
private fun sourceAccent(item: FeedItemV2, state: FeedStateV2): ThreadSourceV2 =
    state.sources.firstOrNull { it.id == item.sourceId }?.accent
        ?: ai.saniou.thread.v2.dialect.SourceIdentityTableV2.accentFor(item.sourceId)

private fun feedMenuItems(
    item: FeedItemV2,
    supportsNotInterested: Boolean,
    onEvent: (FeedEventV2) -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    add(
        // No key label here: `Enter`/`S`/`M` are selection-mode chords owned by the page
        // handler, and this menu can be opened on a row that is not selected. A label the
        // chord cannot honour is a lie, so the menu prints the action only.
        ThreadPopoverEntryV2.Item(
            label = "打开",
            onClick = { onEvent(FeedEventV2.ItemClicked(item.id)) },
        ),
    )
    add(ThreadPopoverEntryV2.Divider)
    add(
        ThreadPopoverEntryV2.Item(
            label = if (item.saved) "取消收藏" else "收藏",
            onClick = { onEvent(FeedEventV2.ToggleSaved(item.id)) },
        ),
    )
    add(
        ThreadPopoverEntryV2.Item(
            label = if (item.unread) "标为已读" else "标为未读",
            onClick = { onEvent(FeedEventV2.ToggleRead(item.id)) },
        ),
    )
    add(
        ThreadPopoverEntryV2.Item(
            label = "选择",
            onClick = { onEvent(FeedEventV2.ToggleSelected(item.id)) },
        ),
    )
    if (supportsNotInterested) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "不感兴趣",
                onClick = { onEvent(FeedEventV2.NotInterested(item.id)) },
            ),
        )
    }
    if (item.link.isNotBlank()) {
        add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = "复制链接",
                onClick = { onEvent(FeedEventV2.CopyLink(item.id)) },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = "分享",
                onClick = { onEvent(FeedEventV2.Share(item.id)) },
            ),
        )
    }
}

/**
 * C21-style selection bar for the feed: count, bulk commands, select-all and a
 * close affordance. It replaces the list header while selection mode is on.
 */
@Composable
internal fun FeedSelectionBarV2(
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val count = state.selectedIds.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadIconButton(
            contentDescription = "退出多选",
            onClick = { onEvent(FeedEventV2.ClearSelection) },
            size = ThreadIconButtonSizeV2.Compact,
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
                onClick = { onEvent(FeedEventV2.SelectAll) },
                text = "全选",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        ThreadButton(
            onClick = { state.selectedIds.forEach { onEvent(FeedEventV2.ToggleSaved(it)) } },
            text = "收藏",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = count > 0,
        )
        ThreadButton(
            onClick = { state.selectedIds.forEach { onEvent(FeedEventV2.ToggleRead(it)) } },
            text = "标为已读",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = count > 0,
        )
        if (count == 1) {
            ThreadButton(
                onClick = { onEvent(FeedEventV2.Share(state.selectedIds.first())) },
                text = "分享",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}
