package ai.saniou.thread.feature.compose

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
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadMinTouchTarget
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme

@Composable
internal fun SourceSection(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
                        onClick = { onEvent(ComposeEvent.Retry) },
                        text = "重试",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }

            state.sources.isEmpty() -> Row(
                modifier = Modifier.heightIn(min = ThreadMinTouchTarget),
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
                onClick = { onEvent(ComposeEvent.SelectSource(state.sources.single().id)) },
                selected = true,
            )

            else -> {
                val selected = state.selectedSource ?: state.sources.first()
                ThreadSegmentedTabs(
                    options = state.sources,
                    selected = selected,
                    onSelect = { onEvent(ComposeEvent.SelectSource(it.id)) },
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
internal fun ChannelSection(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        ThreadSectionHeader(
            title = "版块",
            count = state.channels.takeIf { it.isNotEmpty() }?.size?.toString(),
            action = {
                ThreadIconButton(
                    contentDescription = "刷新版块",
                    onClick = { onEvent(ComposeEvent.RefreshChannels) },
                    loading = state.channelsPhase == ComposeChannelsPhase.Refreshing,
                    enabled = state.selectedSourceId != null && !state.submitting,
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Text("↻", style = typography.sectionTitle)
                }
            },
        )
        Box(modifier = Modifier.fillMaxWidth().testTag(COMPOSE_CHANNELS_TAG)) {
            when {
                state.channelsPhase == ComposeChannelsPhase.Loading && !state.hasChannels -> Row(
                    modifier = Modifier.heightIn(min = ThreadMinTouchTarget),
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

                state.channelsPhase == ComposeChannelsPhase.Error && !state.hasChannels -> Row(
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
                        onClick = { onEvent(ComposeEvent.Retry) },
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
                                onClick = { onEvent(ComposeEvent.SelectChannel(channel.id)) },
                                selected = channel.id == state.selectedChannelId,
                                enabled = !state.submitting,
                                minHeight = ThreadMinTouchTarget,
                                modifier = Modifier.testTag(composeChannelTag(channel.id)),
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
