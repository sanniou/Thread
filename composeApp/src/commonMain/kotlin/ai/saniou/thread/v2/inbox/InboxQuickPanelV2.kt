package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

internal const val INBOX_QUICK_PANEL_TAG = "v2-inbox-quick-panel"
internal const val INBOX_BELL_TAG = "v2-inbox-bell"

/** Rows shown in the panel; the store loads exactly this many for the first page. */
const val InboxQuickPanelSizeV2: Int = 8

/**
 * The shell bell: a real unread indicator over the header action slot. The count is
 * the same repository summary the rail badge uses; the panel itself reads the real
 * inbox page instead of keeping a second list.
 */
@Composable
fun InboxBellV2(
    unread: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadIconButton(
        contentDescription = if (unread > 0) "通知，$unread 条未读" else "通知",
        onClick = onClick,
        size = ThreadIconButtonSizeV2.Regular,
        modifier = modifier.testTag(INBOX_BELL_TAG),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Notifications, contentDescription = null)
            if (unread > 0) {
                ThreadBadgeDot(
                    tone = ThreadBadgeTone.Accent,
                    size = 7.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp),
                )
            }
        }
    }
}

/**
 * Quick panel over the shell: the real recent inbox rows, 全部已读 through the same
 * per-source read path, and 查看全部 which navigates to the Inbox destination.
 *
 * [state] is an [InboxStoreV2] page of [InboxQuickPanelSizeV2] rows; the panel never
 * builds its own list. Esc closes it here, before the shell's global handler.
 */
@Composable
fun InboxQuickPanelV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
    onDismiss: () -> Unit,
    onViewAll: () -> Unit,
    onOpenItem: (InboxItemV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(INBOX_QUICK_PANEL_TAG)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
    ) {
        InboxQuickPanelSheetV2(
            state = state,
            onEvent = onEvent,
            onDismiss = onDismiss,
            onViewAll = onViewAll,
            onOpenItem = onOpenItem,
        )
    }
}

@Composable
private fun InboxQuickPanelSheetV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
    onDismiss: () -> Unit,
    onViewAll: () -> Unit,
    onOpenItem: (InboxItemV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "通知",
        subtitle = if (state.unreadCount > 0) {
            "${state.unreadCount} 条未读"
        } else {
            "全部已读"
        },
        onDismiss = onDismiss,
        dismissContentDescription = "关闭通知面板",
        actions = {
            if (state.unreadCount > 0) {
                ThreadButton(
                    onClick = { onEvent(InboxEventV2.MarkAllRead) },
                    text = "全部已读",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            ThreadButton(
                onClick = onViewAll,
                text = "查看全部",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            InboxServerReadBannerV2(
                failures = state.serverReadFailures,
                retryingSourceIds = state.retryingServerReadSourceIds,
                onRetry = { onEvent(InboxEventV2.RetryServerRead(it)) },
                onDismiss = { onEvent(InboxEventV2.DismissServerReadFailure(it)) },
            )
            when {
                state.isInitialLoading -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s6, vertical = spacing.s6),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text("正在读取通知…", style = typography.meta, color = colors.inkMuted)
                }

                state.errorMessage != null && state.items.isEmpty() -> ThreadErrorState(
                    title = "加载通知失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(InboxEventV2.Retry) },
                    modifier = Modifier.padding(spacing.s4),
                )

                state.items.isEmpty() -> Text(
                    text = "暂无通知。订阅、回复和系统通知会出现在这里。",
                    style = typography.meta,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(horizontal = spacing.s6, vertical = spacing.s6),
                )

                else -> state.items.take(InboxQuickPanelSizeV2).forEach { item ->
                    InboxQuickRowV2(
                        item = item,
                        onClick = {
                            if (!item.read) onEvent(InboxEventV2.MarkRead(item.id))
                            onOpenItem(item)
                        },
                    )
                }
            }
            if (state.items.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s6, vertical = spacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = "显示最近 ${state.items.size} 条",
                        style = typography.meta,
                        color = colors.inkMuted,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadIconButton(
                        contentDescription = "关闭通知面板",
                        onClick = onDismiss,
                        size = ThreadIconButtonSizeV2.Compact,
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = null)
                    }
                }
                Spacer(Modifier.size(spacing.s2))
            }
        }
    }
}

@Composable
private fun InboxQuickRowV2(
    item: InboxItemV2,
    onClick: () -> Unit,
) {
    ThreadListRow(
        title = item.title,
        meta = listOfNotNull(
            item.sourceName.takeIf { it.isNotBlank() },
            item.actorName,
            item.timeLabel.takeIf { it.isNotBlank() },
        ).joinToString(" · "),
        onClick = onClick,
        avatar = {
            ThreadBadgeDot(
                tone = ThreadBadgeTone.Source,
                source = item.source,
                size = 8.dp,
            )
        },
        badges = {
            if (!item.read) {
                ThreadBadgeDot(tone = ThreadBadgeTone.Accent, size = 6.dp)
            }
        },
        unread = !item.read,
        minHeight = 56.dp,
        modifier = Modifier.testTag("inbox-quick-row:${item.id}"),
    )
}
