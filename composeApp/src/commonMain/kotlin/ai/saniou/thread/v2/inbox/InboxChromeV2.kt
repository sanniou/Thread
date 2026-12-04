package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.inbox.InboxKind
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
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Inbox header, filter chips, undo bar and kind labels: chrome only. */
@Composable
internal fun InboxHeaderV2(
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
        // Real sync status only: the copy comes from the sync's own state flow, so a
        // failed or unfinished pass is never rendered as progress. The label owns the
        // flexible slot, so a narrow header ellipsizes the text instead of dropping it.
        val syncLabel = state.syncStatusLabel
        if (syncLabel != null) {
            Text(
                text = syncLabel,
                style = typography.meta,
                color = if (state.sync?.failureMessage != null) colors.warn else colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (state.sync != null) {
            ThreadIconButton(
                contentDescription = "立即同步通知",
                onClick = { onEvent(InboxEventV2.SyncNow) },
                size = ThreadIconButtonSizeV2.Compact,
                loading = state.sync.running,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        }
        ThreadIconButton(
            contentDescription = "通知来源屏蔽",
            onClick = { onEvent(InboxEventV2.OpenMutes) },
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.NotificationsOff, contentDescription = null)
        }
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
internal fun InboxFilterRowV2(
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
internal fun InboxUndoBarV2(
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

/** Badge copy for one inbox kind; kept here so the domain enum owns no UI strings. */
internal val InboxKind.label: String
    get() = when (this) {
        InboxKind.ANNOUNCEMENT -> "公告"
        InboxKind.MENTION -> "提到我"
        InboxKind.REPLY -> "回复"
        InboxKind.SUBSCRIPTION_UPDATE -> "订阅"
        InboxKind.READER_UPDATE -> "阅读"
        InboxKind.SYSTEM -> "系统"
    }
