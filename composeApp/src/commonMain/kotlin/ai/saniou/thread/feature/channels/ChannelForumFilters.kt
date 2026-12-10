package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHANNEL_SIGN_CHIP_TAG = "thread-channel-sign-chip"
internal const val CHANNEL_SORT_CHIP_TAG = "thread-channel-sort-chip"
internal const val CHANNEL_FORUM_MORE_TAG = "thread-channel-forum-more"

/**
 * Forum-family chips under the topics header.
 *
 * Every chip is gated on a registered connector (via [ChannelSource]) or on real catalog data
 * (sub-categories are the channel tree the source itself reported); nothing renders for a
 * capability the source did not advertise. The essence chips only exist when the source's own
 * first page returned `good_classify` entries.
 */
@Composable
internal fun ChannelForumFilterRow(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val channel = state.selectedChannel ?: return
    val source = state.selectedSource ?: return
    val spacing = ThreadTheme.spacing
    var sortMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (!state.isSearching) {
                // Sub-categories are the catalog's own children: choosing one is a real filter
                // by that category id, never a client-side guess.
                channel.children.forEach { child ->
                    ThreadChip(
                        label = child.title,
                        onClick = { onEvent(ChannelEvent.SelectChannel(child.id)) },
                        modifier = Modifier.testTag("channel-subforum-${child.id}"),
                    )
                }
                if (source.supportsChannelSort) {
                    if (state.forums.classifies.isNotEmpty()) {
                        ThreadFilterChip(
                            label = "全部",
                            selected = state.forums.classifyId == null,
                            onClick = { onEvent(ChannelForumEvent.SetClassify(null)) },
                        )
                        state.forums.classifies.forEach { classify ->
                            ThreadFilterChip(
                                label = classify.name,
                                selected = state.forums.classifyId == classify.id,
                                onClick = {
                                    onEvent(ChannelForumEvent.SetClassify(classify.id))
                                },
                                modifier = Modifier.testTag("channel-classify-${classify.id}"),
                            )
                        }
                    }
                    ThreadPopoverMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false },
                        items = ai.saniou.thread.domain.source.ChannelTopicSort.entries.map { sort ->
                            ThreadPopoverEntry.Item(
                                label = (if (state.forums.sort == sort) "✓ " else "   ") + sort.label,
                                onClick = {
                                    sortMenuOpen = false
                                    onEvent(ChannelForumEvent.SetSort(sort))
                                },
                            )
                        },
                        anchor = {
                            ThreadChip(
                                label = "排序：${state.forums.sort.label} ▾",
                                onClick = { sortMenuOpen = true },
                                modifier = Modifier.testTag(CHANNEL_SORT_CHIP_TAG),
                            )
                        },
                    )
                }
            }
        }
        if (source.supportsChannelSign) {
            val signed = state.forums.signedIn == true
            ThreadChip(
                label = when {
                    state.forums.signPhase == ChannelSignPhase.Signing -> "签到中…"
                    signed -> state.forums.signStreakDays?.let { "已签 $it 天" } ?: "已签到"
                    else -> "签到"
                },
                onClick = { onEvent(ChannelForumEvent.SignChannel) },
                enabled = !signed && state.forums.signPhase != ChannelSignPhase.Signing,
                modifier = Modifier.testTag(CHANNEL_SIGN_CHIP_TAG),
            )
        }
        ChannelForumMoreAction(
            state = state,
            channelId = channel.id,
            expanded = moreMenuOpen,
            onExpandedChange = { moreMenuOpen = it },
            onEvent = onEvent,
        )
    }
}

/**
 * Secondary forum actions in one overflow. Each row appears only for a source that registered
 * the matching connector; pinning is a local preference and is always available.
 */
@Composable
private fun ChannelForumMoreAction(
    state: ChannelState,
    channelId: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onEvent: (ChannelEvent) -> Unit,
) {
    val source = state.selectedSource ?: return
    val pinned = state.forums.isPinned(channelId)
    val items = buildList {
        if (source.supportsForumRules) {
            add(
                ThreadPopoverEntry.Item(
                    label = "版规",
                    onClick = { onEvent(ChannelForumEvent.OpenRules) },
                ),
            )
        }
        if (source.supportsChannelRoster) {
            add(
                ThreadPopoverEntry.Item(
                    label = "吧务名单",
                    onClick = { onEvent(ChannelForumEvent.OpenRoster) },
                ),
            )
        }
        if (source.supportsChannelNotifyLevel) {
            add(
                ThreadPopoverEntry.Item(
                    label = "订阅级别",
                    onClick = { onEvent(ChannelForumEvent.OpenNotifyLevel) },
                ),
            )
        }
        if (source.supportsChannelSign) {
            add(
                ThreadPopoverEntry.Item(
                    label = "一键签到",
                    onClick = { onEvent(ChannelForumEvent.OpenBatchSign) },
                ),
            )
            add(
                ThreadPopoverEntry.Item(
                    label = if (state.forums.autoSignEnabled) "关闭自动签到" else "开启自动签到",
                    onClick = { onEvent(ChannelForumEvent.ToggleAutoSign) },
                ),
            )
        }
        if (isNotEmpty()) add(ThreadPopoverEntry.Divider)
        add(
            ThreadPopoverEntry.Item(
                label = if (pinned) "取消置顶" else "置顶板块",
                onClick = { onEvent(ChannelForumEvent.TogglePin(channelId)) },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = expanded,
        onDismissRequest = { onExpandedChange(false) },
        items = items,
        anchor = {
            ThreadIconButton(
                contentDescription = "更多板块操作",
                onClick = { onExpandedChange(true) },
                size = ThreadIconButtonSize.Compact,
                modifier = Modifier.testTag(CHANNEL_FORUM_MORE_TAG),
            ) {
                Text("⋯", style = ThreadTheme.typography.sectionTitle)
            }
        },
    )
}
