package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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

internal const val INBOX_DETAIL_SHEET_TAG = "v2-inbox-detail-sheet"
internal const val INBOX_MUTE_SHEET_TAG = "v2-inbox-mute-sheet"

/**
 * Notification detail. Every field is what the stored inbox row actually has:
 * kind, source, actor (only when the writer stored one), absolute time, read
 * state, summary and the content reference (kind/id/link). Nothing is guessed
 * out of the title.
 */
@Composable
internal fun InboxDetailSheetV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    val item = state.detailItem ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val reference = item.reference

    ThreadSheetScaffold(
        title = item.title,
        subtitle = "${item.kind.label} · ${item.sourceName} · ${item.timeLabel}",
        onDismiss = { onEvent(InboxEventV2.CloseDetail) },
        dismissContentDescription = "关闭通知详情",
        modifier = Modifier.testTag(INBOX_DETAIL_SHEET_TAG),
        actions = {
            if (item.canonicalUrl != null) {
                ThreadButton(
                    onClick = { onEvent(InboxEventV2.CopyLink) },
                    text = "复制链接",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            if (item.canOpenContent) {
                ThreadButton(
                    onClick = { onEvent(InboxEventV2.OpenContent) },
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
            DetailFieldV2(label = "通知类型", value = item.kind.label)
            DetailFieldV2(label = "来源", value = item.sourceName)
            DetailFieldV2(
                label = "操作者",
                value = item.actorName ?: "来源未提供操作者字段",
            )
            DetailFieldV2(label = "时间", value = item.absoluteTimeLabel)
            DetailFieldV2(label = "读取状态", value = if (item.read) "已读" else "未读")
            DetailFieldV2(label = "摘要", value = item.summary)
            if (reference != null) {
                DetailFieldV2(label = "内容类型", value = reference.kind.name)
                DetailFieldV2(label = "内容 id", value = reference.id)
                reference.parentId?.takeIf { it.isNotBlank() }?.let {
                    DetailFieldV2(label = "上级 id", value = it)
                }
                reference.sourceId?.takeIf { it.isNotBlank() }?.let {
                    DetailFieldV2(label = "内容来源", value = it)
                }
                item.canonicalUrl?.let {
                    DetailFieldV2(label = "链接", value = it)
                }
            }
            if (item.event.muted) {
                DetailFieldV2(label = "屏蔽", value = "该来源已在收件箱中屏蔽")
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
 * Per-source mute. [InboxEventV2.SetSourceMuted] persists the source preference
 * (and the stored rows); closing the sheet never applies a client-side filter.
 */
@Composable
internal fun InboxMuteSheetV2(
    state: InboxStateV2,
    onEvent: (InboxEventV2) -> Unit,
) {
    if (!state.muteSheetOpen) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "通知来源",
        subtitle = "屏蔽后该来源的通知由收件箱查询直接排除，取消屏蔽即恢复",
        onDismiss = { onEvent(InboxEventV2.CloseMutes) },
        dismissContentDescription = "关闭来源屏蔽",
        modifier = Modifier.testTag(INBOX_MUTE_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(InboxEventV2.CloseMutes) },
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
                onRetry = { onEvent(InboxEventV2.RetryMutes) },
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
                        MuteSourceRowV2(
                            source = source,
                            saving = source.sourceId in state.muteSavingSourceIds,
                            onToggle = {
                                onEvent(
                                    InboxEventV2.SetSourceMuted(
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
private fun MuteSourceRowV2(
    source: InboxMuteSourceV2,
    saving: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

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
private fun DetailFieldV2(label: String, value: String) {
    if (value.isBlank()) return
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    Column(Modifier.fillMaxWidth()) {
        Text(text = label, style = typography.micro, color = colors.inkMuted)
        Text(
            text = value,
            style = typography.uiBody,
            color = colors.ink,
            modifier = Modifier.padding(top = 2.dp),
        )
        ThreadDivider(modifier = Modifier.padding(top = ThreadThemeV2.spacing.s2))
    }
}
