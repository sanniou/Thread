package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadFilterChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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

internal const val CHANNEL_SIGN_CHIP_TAG = "v2-channel-sign-chip"
internal const val CHANNEL_SORT_CHIP_TAG = "v2-channel-sort-chip"
internal const val CHANNEL_FORUM_MORE_TAG = "v2-channel-forum-more"

/**
 * Forum-family chips under the topics header.
 *
 * Every chip is gated on a registered connector (via [ChannelSourceV2]) or on real catalog data
 * (sub-categories are the channel tree the source itself reported); nothing renders for a
 * capability the source did not advertise. The essence chips only exist when the source's own
 * first page returned `good_classify` entries.
 */
@Composable
internal fun ChannelForumFilterRowV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val channel = state.selectedChannel ?: return
    val source = state.selectedSource ?: return
    val spacing = ThreadThemeV2.spacing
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
                        onClick = { onEvent(ChannelEventV2.SelectChannel(child.id)) },
                        modifier = Modifier.testTag("channel-subforum-${child.id}"),
                    )
                }
                if (source.supportsChannelSort) {
                    if (state.forums.classifies.isNotEmpty()) {
                        ThreadFilterChip(
                            label = "全部",
                            selected = state.forums.classifyId == null,
                            onClick = { onEvent(ChannelForumEventV2.SetClassify(null)) },
                        )
                        state.forums.classifies.forEach { classify ->
                            ThreadFilterChip(
                                label = classify.name,
                                selected = state.forums.classifyId == classify.id,
                                onClick = {
                                    onEvent(ChannelForumEventV2.SetClassify(classify.id))
                                },
                                modifier = Modifier.testTag("channel-classify-${classify.id}"),
                            )
                        }
                    }
                    ThreadPopoverMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false },
                        items = ai.saniou.thread.domain.source.ChannelTopicSort.entries.map { sort ->
                            ThreadPopoverEntryV2.Item(
                                label = (if (state.forums.sort == sort) "✓ " else "   ") + sort.label,
                                onClick = {
                                    sortMenuOpen = false
                                    onEvent(ChannelForumEventV2.SetSort(sort))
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
                    state.forums.signPhase == ChannelSignPhaseV2.Signing -> "签到中…"
                    signed -> state.forums.signStreakDays?.let { "已签 $it 天" } ?: "已签到"
                    else -> "签到"
                },
                onClick = { onEvent(ChannelForumEventV2.SignChannel) },
                enabled = !signed && state.forums.signPhase != ChannelSignPhaseV2.Signing,
                modifier = Modifier.testTag(CHANNEL_SIGN_CHIP_TAG),
            )
        }
        ChannelForumMoreActionV2(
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
private fun ChannelForumMoreActionV2(
    state: ChannelStateV2,
    channelId: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val source = state.selectedSource ?: return
    val pinned = state.forums.isPinned(channelId)
    val items = buildList {
        if (source.supportsForumRules) {
            add(
                ThreadPopoverEntryV2.Item(
                    label = "版规",
                    onClick = { onEvent(ChannelForumEventV2.OpenRules) },
                ),
            )
        }
        if (source.supportsChannelRoster) {
            add(
                ThreadPopoverEntryV2.Item(
                    label = "吧务名单",
                    onClick = { onEvent(ChannelForumEventV2.OpenRoster) },
                ),
            )
        }
        if (source.supportsChannelNotifyLevel) {
            add(
                ThreadPopoverEntryV2.Item(
                    label = "订阅级别",
                    onClick = { onEvent(ChannelForumEventV2.OpenNotifyLevel) },
                ),
            )
        }
        if (source.supportsChannelSign) {
            add(
                ThreadPopoverEntryV2.Item(
                    label = "一键签到",
                    onClick = { onEvent(ChannelForumEventV2.OpenBatchSign) },
                ),
            )
        }
        if (isNotEmpty()) add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = if (pinned) "取消置顶" else "置顶板块",
                onClick = { onEvent(ChannelForumEventV2.TogglePin(channelId)) },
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
                size = ThreadIconButtonSizeV2.Compact,
                modifier = Modifier.testTag(CHANNEL_FORUM_MORE_TAG),
            ) {
                Text("⋯", style = ThreadThemeV2.typography.sectionTitle)
            }
        },
    )
}
