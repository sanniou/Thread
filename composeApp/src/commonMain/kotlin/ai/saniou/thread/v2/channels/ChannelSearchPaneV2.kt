package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHANNEL_SEARCH_TAG = "v2-channel-search"

/**
 * 吧内搜索 entry (`search.inChannel`).
 *
 * Only rendered when the selected source has a real in-forum search endpoint, so the
 * reader never meets a search box whose submit would fail. The scope is the open
 * channel; the placeholder names it so the result pane cannot be mistaken for a
 * global search.
 */
@Composable
internal fun ChannelSearchBarV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val colors = ThreadThemeV2.colors
    val channel = state.selectedChannel ?: return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s4, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadSearchField(
            value = state.searchQuery,
            onValueChange = { onEvent(ChannelEventV2.SearchQueryChanged(it)) },
            placeholder = "在「${channel.title}」内搜索",
            modifier = Modifier.weight(1f),
            clearContentDescription = "清除吧内搜索",
            onSearch = { onEvent(ChannelEventV2.SubmitSearch) },
        )
        if (state.isSearching) {
            Text(
                text = "${state.searchResults.size} 条",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.ClearSearch) },
                text = "退出搜索",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        } else {
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.SubmitSearch) },
                text = "搜索",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = state.searchQuery.isNotBlank(),
            )
        }
    }
}

/** Search result pane; replaces the channel's own topic list while a search is open. */
@Composable
internal fun ChannelSearchPaneV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().testTag(CHANNEL_SEARCH_TAG)) {
        when {
            state.searchPhase == ChannelSearchPhaseV2.Loading &&
                state.searchResults.isEmpty() -> Column(Modifier.fillMaxSize()) {
                repeat(4) {
                    ThreadSkeletonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 76.dp)
                            .padding(horizontal = ThreadThemeV2.spacing.s5),
                    )
                }
            }

            state.searchError != null && state.searchResults.isEmpty() -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            ) {
                ThreadErrorState(
                    title = "吧内搜索失败",
                    message = state.searchError,
                    onRetry = { onEvent(ChannelEventV2.SubmitSearch) },
                )
            }

            state.searchResults.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "没有匹配的主题",
                    body = "「${state.searchSubmitted}」在" +
                        "「${state.selectedChannel?.title.orEmpty()}」内没有结果。",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            else -> ChannelTopicListV2(state, onEvent, rows = state.searchResults)
        }
    }
}

/** Search footer: its own cursor and error, never the channel pager's. */
@Composable
internal fun ChannelSearchFooterV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    when {
        state.searchError != null -> {
            Text(
                text = state.searchError,
                style = typography.meta,
                color = colors.danger,
                maxLines = 1,
            )
            Spacer(Modifier.width(spacing.s3))
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.SubmitSearch) },
                text = "重试",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }

        state.searchPhase == ChannelSearchPhaseV2.LoadingMore -> {
            ThreadSpinner(size = 16.dp)
            Spacer(Modifier.width(spacing.s3))
            Text("加载中…", style = typography.meta, color = colors.inkMuted)
        }

        state.searchHasMore -> ThreadButton(
            onClick = { onEvent(ChannelEventV2.LoadMoreSearch) },
            text = "加载更多",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )

        else -> Text(
            text = "没有更多结果了",
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}
