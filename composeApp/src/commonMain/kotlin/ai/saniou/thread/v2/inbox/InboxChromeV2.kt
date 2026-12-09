package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
        InboxKind.LIKE -> "点赞"
        InboxKind.SUBSCRIPTION_UPDATE -> "订阅"
        InboxKind.READER_UPDATE -> "阅读"
        InboxKind.SYSTEM -> "系统"
    }

/** One real day header. The label comes from [InboxDayBucketV2], never from a row index. */
@Composable
internal fun InboxDayHeaderV2(bucket: InboxDayBucketV2) {
    ThreadSectionHeader(
        title = bucket.label,
        modifier = Modifier.testTag("inbox-day-${bucket.name.lowercase()}"),
    )
}

/**
 * The source announcement (`GetNoticeUseCase`). The NMB notice payload is text
 * only, so the acknowledgement is the real action; a failed read stays visible.
 */
@Composable
internal fun InboxNoticeBannerV2(
    notice: InboxNoticeV2,
    dismissing: Boolean,
    error: String?,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s1)
            .background(colors.warnSoft, RoundedCornerShape(ThreadThemeV2.radii.sm))
            .padding(horizontal = spacing.s4, vertical = spacing.s3)
            .testTag("inbox-notice-banner"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = "社区公告 · ${notice.timeLabel}",
                style = typography.label,
                color = colors.warn,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            ThreadButton(
                onClick = onDismiss,
                text = "知道了",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !dismissing,
                loading = dismissing,
            )
        }
        ThreadRichBodyV2(
            source = notice.content,
            style = typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 8,
            overflow = TextOverflow.Ellipsis,
        )
        if (error != null) {
            Text(
                text = error,
                style = typography.meta,
                color = colors.danger,
                maxLines = 2,
            )
        }
    }
}

/**
 * Inline server-read failure. The local rows stay read; each line names the source
 * whose server call failed and offers a retry of exactly that call.
 */
@Composable
internal fun InboxServerReadBannerV2(
    failures: List<InboxServerReadFailureV2>,
    retryingSourceIds: Set<String>,
    onRetry: (InboxServerReadFailureV2) -> Unit,
    onDismiss: (String) -> Unit,
) {
    if (failures.isEmpty()) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val shown = failures.take(MAX_SERVER_FAILURE_ROWS)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s1)
            .background(colors.dangerSoft, RoundedCornerShape(ThreadThemeV2.radii.sm))
            .padding(horizontal = spacing.s4, vertical = spacing.s2)
            .testTag("inbox-server-read-banner"),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        shown.forEach { failure ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.s1),
                ) {
                    Text(
                        text = "已在本机标为已读，${failure.sourceName} 服务器未更新",
                        style = typography.meta,
                        color = colors.danger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = failure.message,
                        style = typography.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ThreadButton(
                    onClick = { onRetry(failure) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = failure.sourceId !in retryingSourceIds,
                    loading = failure.sourceId in retryingSourceIds,
                )
                ThreadIconButton(
                    contentDescription = "关闭 ${failure.sourceName} 的服务器已读提示",
                    onClick = { onDismiss(failure.sourceId) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = null)
                }
            }
        }
        if (failures.size > shown.size) {
            Text(
                text = "另有 ${failures.size - shown.size} 个来源未更新",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

private const val MAX_SERVER_FAILURE_ROWS = 3
