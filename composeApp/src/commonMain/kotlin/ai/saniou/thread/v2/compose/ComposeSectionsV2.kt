package ai.saniou.thread.v2.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2

@Composable
internal fun SourceSectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        ThreadSectionHeader(title = "来源")
        when {
            state.sources.isEmpty() && state.error != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = state.error,
                        style = typography.uiBody,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.Retry) },
                        text = "重试",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }

            state.sources.isEmpty() -> Row(
                modifier = Modifier.heightIn(min = ThreadMinTouchTargetV2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "正在读取可发帖的来源…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }

            state.sources.size == 1 -> ThreadChip(
                label = state.sources.single().name,
                // One source means the choice is already made; re-selecting is idempotent but
                // keeps the chip a real control instead of a dead hit target.
                onClick = { onEvent(ComposeEventV2.SelectSource(state.sources.single().id)) },
                selected = true,
            )

            else -> {
                val selected = state.selectedSource ?: state.sources.first()
                ThreadSegmentedTabs(
                    options = state.sources,
                    selected = selected,
                    onSelect = { onEvent(ComposeEventV2.SelectSource(it.id)) },
                    label = { it.name },
                    enabled = !state.submitting,
                )
            }
        }
        if (state.validation.source != null) {
            Text(
                text = state.validation.source,
                style = typography.meta,
                color = colors.danger,
            )
        }
    }
}

@Composable
internal fun ChannelSectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        ThreadSectionHeader(
            title = "版块",
            count = state.channels.takeIf { it.isNotEmpty() }?.size?.toString(),
            action = {
                ThreadIconButton(
                    contentDescription = "刷新版块",
                    onClick = { onEvent(ComposeEventV2.RefreshChannels) },
                    loading = state.channelsPhase == ComposeChannelsPhaseV2.Refreshing,
                    enabled = state.selectedSourceId != null && !state.submitting,
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("↻", style = typography.sectionTitle)
                }
            },
        )
        Box(modifier = Modifier.fillMaxWidth().testTag(COMPOSE_CHANNELS_TAG)) {
            when {
                state.channelsPhase == ComposeChannelsPhaseV2.Loading && !state.hasChannels -> Row(
                    modifier = Modifier.heightIn(min = ThreadMinTouchTargetV2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text(
                        text = "正在读取版块…",
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }

                state.channelsPhase == ComposeChannelsPhaseV2.Error && !state.hasChannels -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = state.channelsError ?: "版块读取失败",
                        style = typography.uiBody,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.Retry) },
                        text = "重试",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                }

                !state.hasChannels -> Text(
                    text = "该来源没有可发帖的版块",
                    style = typography.meta,
                    color = colors.inkMuted,
                )

                else -> Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                    if (state.channelsError != null) {
                        Text(
                            text = state.channelsError,
                            style = typography.meta,
                            color = colors.danger,
                        )
                    }
                    state.channelGroups.forEach { group ->
                        if (group.name.isNotBlank()) {
                            Text(
                                text = group.name,
                                style = typography.meta,
                                color = colors.inkMuted,
                                modifier = Modifier.padding(top = spacing.s2),
                            )
                        }
                        group.channels.forEach { channel ->
                            ThreadListRow(
                                title = channel.name,
                                meta = "",
                                onClick = { onEvent(ComposeEventV2.SelectChannel(channel.id)) },
                                selected = channel.id == state.selectedChannelId,
                                enabled = !state.submitting,
                                minHeight = ThreadMinTouchTargetV2,
                                modifier = Modifier.testTag(composeChannelTagV2(channel.id)),
                            )
                        }
                    }
                }
            }
        }
        if (state.validation.channel != null) {
            Text(
                text = state.validation.channel,
                style = typography.meta,
                color = colors.danger,
            )
        }
    }
}
