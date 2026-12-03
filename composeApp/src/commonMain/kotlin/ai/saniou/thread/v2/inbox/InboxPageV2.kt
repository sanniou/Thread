package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.inbox.InboxKind
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val INBOX_PAGE_TAG = "v2-inbox-page"

/**
 * T2 / Inbox. Bounded recent rows with all/unread/mentions/system filters,
 * optimistic mark-read and delete-with-undo. Stateless: [state] comes from
 * [InboxStoreV2], every interaction is an [InboxEventV2].
 */
@Composable
fun InboxPageV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val focusRequester = remember { FocusRequester() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(INBOX_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.Escape && state.deleted != null) {
                    onEvent(InboxEventV2.DismissUndo)
                    true
                } else {
                    false
                }
            },
    ) {
        InboxHeaderV2(state, onEvent)
        InboxFilterRowV2(state, onEvent)
        val deleted = state.deleted
        if (deleted != null) {
            InboxUndoBarV2(
                title = deleted.item.title,
                onUndo = { onEvent(InboxEventV2.UndoDelete) },
                onDismiss = { onEvent(InboxEventV2.DismissUndo) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> InboxSkeletonV2()
                state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                    title = "加载收件箱失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(InboxEventV2.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.visibleItems.isEmpty() -> InboxEmptyV2(state, onEvent)
                else -> InboxListV2(state, onEvent)
            }
        }
    }
}

@Composable
private fun InboxHeaderV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "收件箱",
            style = if (window.usesLargePageTitle) typography.pageTitle else typography.sectionTitle,
            color = colors.ink,
            maxLines = 1,
        )
        Text(
            text = if (state.unreadCount > 0) "${state.unreadCount} 条未读" else "全部已读",
            style = typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (state.unreadCount > 0) {
            ThreadButton(
                onClick = { onEvent(InboxEventV2.MarkAllRead) },
                text = "全部已读",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
private fun InboxFilterRowV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
            .padding(horizontal = spacing.s5)
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        InboxFilterKindV2.entries.forEach { filter ->
            ThreadFilterChip(
                label = filter.label,
                selected = state.filter == filter,
                onClick = { onEvent(InboxEventV2.SelectFilter(filter)) },
                count = state.count(filter),
            )
        }
    }
}

@Composable
private fun InboxUndoBarV2(
    title: String,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "已删除「$title」",
            style = typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onUndo,
            text = "撤销",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadIconButton(
            contentDescription = "关闭撤销提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null)
        }
    }
}

@Composable
private fun InboxListV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.visibleItems, key = { it.id }) { item ->
            InboxRowV2(item, onEvent)
        }
    }
}

@Composable
private fun InboxRowV2(
    item: InboxItemV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val meta = listOfNotNull(
        item.sourceName.takeIf { it.isNotBlank() },
        item.timeLabel.takeIf { it.isNotBlank() },
        item.summary.takeIf { it.isNotBlank() }?.replace('\n', ' ')?.take(60),
    ).joinToString(" · ")

    ThreadListRow(
        title = item.title,
        meta = meta,
        onClick = { onEvent(InboxEventV2.ItemClicked(item.id)) },
        avatar = {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = item.source,
                size = 10.dp,
            )
        },
        badges = {
            ThreadBadge(
                text = item.kind.label,
                tone = when {
                    item.mention -> ThreadBadgeTone.Accent
                    item.system -> ThreadBadgeTone.Warn
                    else -> ThreadBadgeTone.Neutral
                },
            )
            if (!item.read) {
                ThreadBadge(text = "未读", tone = ThreadBadgeTone.Accent)
            }
        },
        trailing = {
            ThreadIconButton(
                contentDescription = "删除通知",
                onClick = { onEvent(InboxEventV2.Delete(item.id)) },
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
            }
        },
        unread = !item.read,
        minHeight = 56.dp,
        contentDescription = "${item.sourceName}: ${item.title}",
    )
}

@Composable
private fun InboxSkeletonV2() {
    val spacing = ThreadThemeV2.spacing
    Column(Modifier.fillMaxSize()) {
        repeat(5) {
            ThreadSkeletonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = spacing.s5),
            )
        }
    }
}

@Composable
private fun InboxEmptyV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val reason = state.emptyReason() ?: return
    val filtered = reason == ThreadEmptyReasonV2.FilteredEmpty
    ThreadEmptyState(
        reason = reason,
        title = reason.defaultTitle,
        body = when {
            filtered -> "当前筛选没有通知；切换到「全部」可查看已读内容。"
            state.items.isEmpty() -> "订阅、回复和系统通知会出现在这里。"
            else -> reason.defaultBody
        },
        primaryAction = {
            if (filtered) {
                ThreadButton(
                    onClick = { onEvent(InboxEventV2.SelectFilter(InboxFilterKindV2.All)) },
                    text = "查看全部",
                    size = ThreadButtonSize.Compact,
                )
            } else {
                ThreadButton(
                    onClick = { onEvent(InboxEventV2.Retry) },
                    text = "刷新",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Badge copy for one inbox kind; kept here so the domain enum owns no UI strings. */
private val InboxKind.label: String
    get() = when (this) {
        InboxKind.ANNOUNCEMENT -> "公告"
        InboxKind.MENTION -> "提到我"
        InboxKind.REPLY -> "回复"
        InboxKind.SUBSCRIPTION_UPDATE -> "订阅"
        InboxKind.READER_UPDATE -> "阅读"
        InboxKind.SYSTEM -> "系统"
    }
