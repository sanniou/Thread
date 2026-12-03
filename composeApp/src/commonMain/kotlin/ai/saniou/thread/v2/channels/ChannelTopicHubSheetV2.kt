package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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

internal const val CHANNEL_TOPIC_HUB_SHEET_TAG = "v2-channel-topic-hub-sheet"

/**
 * Topic aggregation picker. Every row comes from the source's real topic tab
 * (`TiebaTrendSource`「话题」); no channel is mapped to a hub by guesswork.
 */
@Composable
internal fun ChannelTopicHubSheetV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val picker = state.topicHubPicker ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "话题聚合",
        subtitle = state.selectedSource?.name?.let { "来自 $it · 真实话题列表" },
        onDismiss = { onEvent(ChannelEventV2.CloseTopicHubs) },
        dismissContentDescription = "关闭话题聚合",
        scrollable = false,
        modifier = Modifier.testTag(CHANNEL_TOPIC_HUB_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.OpenTopicHubs) },
                text = "刷新",
                variant = ai.saniou.coreui.v2.primitives.ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = picker.phase == ChannelTopicHubPickerPhaseV2.Loading,
                enabled = picker.phase != ChannelTopicHubPickerPhaseV2.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.CloseTopicHubs) },
                text = "关闭",
                variant = ai.saniou.coreui.v2.primitives.ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        when {
            picker.phase == ChannelTopicHubPickerPhaseV2.Loading && picker.items.isEmpty() -> {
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

            picker.phase == ChannelTopicHubPickerPhaseV2.Error && picker.items.isEmpty() -> {
                ThreadErrorState(
                    title = "读取话题列表失败",
                    message = picker.error,
                    onRetry = { onEvent(ChannelEventV2.OpenTopicHubs) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            picker.items.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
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
                                onClick = { onEvent(ChannelEventV2.OpenTopicHub(hub)) },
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
internal fun ChannelTopicHubActionV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    if (state.selectedSource?.supportsTopicHub != true) return
    ai.saniou.coreui.v2.primitives.ThreadIconButton(
        contentDescription = "话题聚合",
        onClick = { onEvent(ChannelEventV2.OpenTopicHubs) },
        size = ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2.Compact,
    ) {
        Text("话", style = ThreadThemeV2.typography.sectionTitle)
    }
}
