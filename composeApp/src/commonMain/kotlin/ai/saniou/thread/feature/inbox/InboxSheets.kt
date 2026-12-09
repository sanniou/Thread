package ai.saniou.thread.feature.inbox

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val INBOX_DETAIL_SHEET_TAG = "thread-inbox-detail-sheet"
internal const val INBOX_MUTE_SHEET_TAG = "thread-inbox-mute-sheet"

/**
 * Notification detail. Every field is what the stored inbox row actually has:
 * kind, source, actor (only when the writer stored one), absolute time, read
 * state, summary and the content reference (kind/id/link). Nothing is guessed
 * out of the title.
 */
@Composable
internal fun InboxDetailSheet(
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
) {
    val item = state.detailItem ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val reference = item.reference

    ThreadSheetScaffold(
        title = item.title,
        subtitle = "${item.kind.label} · ${item.sourceName} · ${item.timeLabel}",
        onDismiss = { onEvent(InboxEvent.CloseDetail) },
        dismissContentDescription = "关闭通知详情",
        modifier = Modifier.testTag(INBOX_DETAIL_SHEET_TAG),
        actions = {
            if (item.canonicalUrl != null) {
                ThreadButton(
                    onClick = { onEvent(InboxEvent.CopyLink) },
                    text = "复制链接",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            if (item.canOpenContent) {
                ThreadButton(
                    onClick = { onEvent(InboxEvent.OpenContent) },
                    text = "打开内容",
                    size = ThreadButtonSize.Compact,
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s6, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            DetailField(label = "通知类型", value = item.kind.label)
            DetailField(label = "来源", value = item.sourceName)
            DetailField(
                label = "操作者",
                value = item.actorName ?: "来源未提供操作者字段",
            )
            DetailField(label = "时间", value = item.absoluteTimeLabel)
            DetailField(label = "读取状态", value = if (item.read) "已读" else "未读")
            DetailField(label = "摘要", value = item.summary)
            if (reference != null) {
                DetailField(label = "内容类型", value = reference.kind.name)
                DetailField(label = "内容 id", value = reference.id)
                reference.parentId?.takeIf { it.isNotBlank() }?.let {
                    DetailField(label = "上级 id", value = it)
                }
                reference.sourceId?.takeIf { it.isNotBlank() }?.let {
                    DetailField(label = "内容来源", value = it)
                }
                item.canonicalUrl?.let {
                    DetailField(label = "链接", value = it)
                }
            }
            if (item.event.muted) {
                DetailField(label = "屏蔽", value = "该来源已在收件箱中屏蔽")
            }
            Text(
                text = buildString {
                    append("事件 id：")
                    append(item.id)
                    if (item.event.priority > 0) {
                        append(" · 优先级 ")
                        append(item.event.priority)
                    }
                },
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

/**
 * Per-source mute. [InboxEvent.SetSourceMuted] persists the source preference
 * (and the stored rows); closing the sheet never applies a client-side filter.
 */
@Composable
internal fun InboxMuteSheet(
    state: InboxState,
    onEvent: (InboxEvent) -> Unit,
) {
    if (!state.muteSheetOpen) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = "通知来源",
        subtitle = "屏蔽后该来源的通知由收件箱查询直接排除，取消屏蔽即恢复",
        onDismiss = { onEvent(InboxEvent.CloseMutes) },
        dismissContentDescription = "关闭来源屏蔽",
        modifier = Modifier.testTag(INBOX_MUTE_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(InboxEvent.CloseMutes) },
                text = "完成",
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when {
            state.muteSourcesLoading && state.muteSources.isEmpty() -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.s6),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThreadSpinner(size = 20.dp)
                    Spacer(Modifier.width(spacing.s3))
                    Text("正在读取来源…", style = typography.meta, color = colors.inkMuted)
                }
            }

            state.muteError != null && state.muteSources.isEmpty() -> ThreadErrorState(
                title = "读取来源失败",
                message = state.muteError,
                onRetry = { onEvent(InboxEvent.RetryMutes) },
                modifier = Modifier.fillMaxWidth(),
            )

            state.muteSources.isEmpty() -> Text(
                text = "还没有可用的来源。",
                style = typography.uiBody,
                color = colors.inkMuted,
                modifier = Modifier.padding(
                    horizontal = spacing.s6,
                    vertical = spacing.s4,
                ),
            )

            else -> Column(Modifier.fillMaxWidth()) {
                if (state.muteError != null) {
                    Text(
                        text = state.muteError,
                        style = typography.meta,
                        color = colors.warn,
                        modifier = Modifier.padding(
                            horizontal = spacing.s6,
                            vertical = spacing.s2,
                        ),
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    items(state.muteSources, key = { it.sourceId }) { source ->
                        MuteSourceRow(
                            source = source,
                            saving = source.sourceId in state.muteSavingSourceIds,
                            onToggle = {
                                onEvent(
                                    InboxEvent.SetSourceMuted(
                                        sourceId = source.sourceId,
                                        muted = !source.muted,
                                    ),
                                )
                            },
                        )
                        ThreadDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun MuteSourceRow(
    source: InboxMuteSource,
    saving: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s6, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = source.accent, size = 10.dp)
        Text(
            text = source.name,
            style = typography.uiBody,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        if (saving) ThreadSpinner(size = 14.dp)
        ThreadChip(
            label = if (source.muted) "已屏蔽" else "接收通知",
            selected = source.muted,
            enabled = !saving,
            onClick = onToggle,
        )
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    if (value.isBlank()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(Modifier.fillMaxWidth()) {
        Text(text = label, style = typography.micro, color = colors.inkMuted)
        Text(
            text = value,
            style = typography.uiBody,
            color = colors.ink,
            modifier = Modifier.padding(top = 2.dp),
        )
        ThreadDivider(modifier = Modifier.padding(top = ThreadTheme.spacing.s2))
    }
}
