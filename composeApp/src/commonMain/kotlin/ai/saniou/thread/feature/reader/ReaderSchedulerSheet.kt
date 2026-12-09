package ai.saniou.thread.feature.reader

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Real scheduler + per-source auto-refresh editor.
 *
 * Every number and label comes from `ReaderRefreshScheduler.state`; every
 * toggle/interval chip writes `FeedSource.autoRefresh` / `FeedSource.refreshInterval`
 * through the repository before the state changes. When the host did not wire a
 * scheduler the sheet says so instead of pretending it is stopped by choice.
 */
@Composable
internal fun ReaderSchedulerSheet(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val scheduler = state.scheduler
    val busy = state.schedulerRefreshing

    ThreadSheetScaffold(
        title = "自动刷新",
        subtitle = "由外壳的定时任务按订阅间隔刷新",
        onDismiss = { onEvent(ReaderEvent.DismissScheduler) },
        dismissContentDescription = "关闭自动刷新设置",
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEvent.RefreshDueNow) },
                text = "立即刷新到期源",
                size = ThreadButtonSize.Compact,
                loading = busy,
                enabled = scheduler?.isRunning == true &&
                    scheduler.dueCount > 0 &&
                    !busy &&
                    state.savingRefreshSourceIds.isEmpty(),
            )
            ThreadButton(
                onClick = { onEvent(ReaderEvent.DismissScheduler) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        ReaderSchedulerStatus(
            scheduler = scheduler,
            sources = state.sources,
            refreshing = busy,
            error = state.schedulerError,
        )
        state.schedulerError?.let { error ->
            Spacer(Modifier.height(spacing.s2))
            Text(text = error, style = typography.uiBody, color = colors.danger)
        }
        Spacer(Modifier.height(spacing.s4))
        ThreadDivider()
        Spacer(Modifier.height(spacing.s3))
        Text(
            text = "按订阅源",
            style = typography.sectionTitle,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.s1))
        Text(
            text = "关闭自动刷新后，该订阅只能手动刷新；间隔至少 1 分钟。",
            style = typography.micro,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.s3))
        state.sources.forEach { source ->
            ReaderSchedulerSourceRow(
                source = source,
                saving = source.id in state.savingRefreshSourceIds,
                onEvent = onEvent,
            )
            Spacer(Modifier.height(spacing.s3))
        }
        if (state.sources.isEmpty()) {
            Text(
                text = "还没有订阅源，添加后即可设置自动刷新。",
                style = typography.uiBody,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun ReaderSchedulerStatus(
    scheduler: ReaderScheduler?,
    sources: List<ReaderSource>,
    refreshing: Boolean,
    error: String?,
) {
    fun nameOf(sourceId: String): String =
        sources.firstOrNull { it.id == sourceId }?.name ?: sourceId

    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    if (scheduler == null) {
        Text(
            text = "当前外壳未接入定时刷新调度；手动刷新仍然可用。",
            style = typography.uiBody,
            color = colors.warn,
        )
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadBadge(
            text = if (scheduler.isRunning) "运行中" else "已停止",
            tone = if (scheduler.isRunning) ThreadBadgeTone.Accent else ThreadBadgeTone.Neutral,
        )
        ThreadBadge(
            text = "${scheduler.dueCount} 个到期",
            tone = if (scheduler.dueCount > 0) ThreadBadgeTone.Warn else ThreadBadgeTone.Neutral,
        )
        ThreadBadge(
            text = "${scheduler.refreshingSourceIds.size} 个刷新中",
            tone = ThreadBadgeTone.Neutral,
        )
        if (refreshing) ThreadSpinner(size = 14.dp)
    }
    Spacer(Modifier.height(spacing.s2))
    Text(
        text = "上次运行：${scheduler.lastRunLabel ?: "尚未运行"}",
        style = typography.meta,
        color = colors.inkSecondary,
    )
    if (scheduler.refreshingSourceIds.isNotEmpty()) {
        Text(
            text = "正在刷新：" +
                scheduler.refreshingSourceIds.joinToString("、", transform = ::nameOf),
            style = typography.micro,
            color = colors.inkMuted,
        )
    }
    if (scheduler.lastFailures.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s1))
        scheduler.lastFailures.entries.forEach { (sourceId, message) ->
            Text(
                text = "上次失败：${nameOf(sourceId)}：$message",
                style = typography.micro,
                color = colors.danger,
            )
        }
    }
    if (error != null) {
        Text(text = error, style = typography.micro, color = colors.danger)
    }
}

@Composable
private fun ReaderSchedulerSourceRow(
    source: ReaderSource,
    saving: Boolean,
    onEvent: (ReaderEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = source.name,
                style = typography.uiBody,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (saving) ThreadSpinner(size = 14.dp)
            ThreadChip(
                label = if (source.autoRefresh) "自动刷新" else "手动刷新",
                selected = source.autoRefresh,
                enabled = !saving,
                onClick = {
                    onEvent(
                        ReaderEvent.SetSourceAutoRefresh(
                            sourceId = source.id,
                            enabled = !source.autoRefresh,
                        ),
                    )
                },
            )
        }
        if (source.autoRefresh) {
            Spacer(Modifier.height(spacing.s2))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.s1),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ReaderRefreshIntervalOptionsMs.forEach { interval ->
                    ThreadChip(
                        label = refreshIntervalLabel(interval),
                        selected = source.refreshIntervalMs == interval,
                        enabled = !saving,
                        onClick = {
                            onEvent(
                                ReaderEvent.SetSourceRefreshInterval(
                                    sourceId = source.id,
                                    intervalMs = interval,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}
