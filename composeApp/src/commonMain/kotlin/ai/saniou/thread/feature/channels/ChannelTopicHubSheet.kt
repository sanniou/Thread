package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHANNEL_TOPIC_HUB_SHEET_TAG = "thread-channel-topic-hub-sheet"

/**
 * Topic aggregation picker. Every row comes from the source's real topic tab
 * (`TiebaTrendSource`「话题」); no channel is mapped to a hub by guesswork.
 */
@Composable
internal fun ChannelTopicHubSheet(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val picker = state.topicHubPicker ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = "话题聚合",
        subtitle = state.selectedSource?.name?.let { "来自 $it · 真实话题列表" },
        onDismiss = { onEvent(ChannelEvent.CloseTopicHubs) },
        dismissContentDescription = "关闭话题聚合",
        scrollable = false,
        modifier = Modifier.testTag(CHANNEL_TOPIC_HUB_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelEvent.OpenTopicHubs) },
                text = "刷新",
                variant = ai.saniou.coreui.components.primitives.ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = picker.phase == ChannelTopicHubPickerPhase.Loading,
                enabled = picker.phase != ChannelTopicHubPickerPhase.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEvent.CloseTopicHubs) },
                text = "关闭",
                variant = ai.saniou.coreui.components.primitives.ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when {
            picker.phase == ChannelTopicHubPickerPhase.Loading && picker.items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s6),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    ThreadSpinner(size = 20.dp)
                    Text(
                        text = "正在读取话题列表…",
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }
            }

            picker.phase == ChannelTopicHubPickerPhase.Error && picker.items.isEmpty() -> {
                ThreadErrorState(
                    title = "读取话题列表失败",
                    message = picker.error,
                    onRetry = { onEvent(ChannelEvent.OpenTopicHubs) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            picker.items.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "没有话题聚合",
                    body = "来源没有返回话题条目；这里不显示猜测出来的话题。",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            else -> {
                Box(Modifier.fillMaxWidth()) {
                    LazyColumn {
                        items(picker.items, key = { it.id }) { hub ->
                            ThreadListRow(
                                title = hub.name,
                                meta = hub.description.ifBlank {
                                    hub.channelName.ifBlank { "话题 ${hub.id}" }
                                },
                                onClick = { onEvent(ChannelEvent.OpenTopicHub(hub)) },
                                avatarName = hub.name,
                                avatarSource = state.selectedSource?.accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Toolbar entry: only sources with a real topic-hub connector get the action. */
@Composable
internal fun ChannelTopicHubAction(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    if (state.selectedSource?.supportsTopicHub != true) return
    ai.saniou.coreui.components.primitives.ThreadIconButton(
        contentDescription = "话题聚合",
        onClick = { onEvent(ChannelEvent.OpenTopicHubs) },
        size = ai.saniou.coreui.components.primitives.ThreadIconButtonSize.Compact,
    ) {
        Text("话", style = ThreadTheme.typography.sectionTitle)
    }
}
