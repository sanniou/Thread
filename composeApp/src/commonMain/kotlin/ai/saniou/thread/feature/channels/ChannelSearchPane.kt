package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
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

internal const val CHANNEL_SEARCH_TAG = "thread-channel-search"

/**
 * 吧内搜索 entry (`search.inChannel`).
 *
 * Only rendered when the selected source has a real in-forum search endpoint, so the
 * reader never meets a search box whose submit would fail. The scope is the open
 * channel; the placeholder names it so the result pane cannot be mistaken for a
 * global search.
 */
@Composable
internal fun ChannelSearchBar(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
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
            onValueChange = { onEvent(ChannelEvent.SearchQueryChanged(it)) },
            placeholder = "在「${channel.title}」内搜索",
            modifier = Modifier.weight(1f),
            clearContentDescription = "清除吧内搜索",
            onSearch = { onEvent(ChannelEvent.SubmitSearch) },
        )
        if (state.isSearching) {
            Text(
                text = "${state.searchResults.size} 条",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEvent.ClearSearch) },
                text = "退出搜索",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        } else {
            ThreadButton(
                onClick = { onEvent(ChannelEvent.SubmitSearch) },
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
internal fun ChannelSearchPane(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().testTag(CHANNEL_SEARCH_TAG)) {
        when {
            state.searchPhase == ChannelSearchPhase.Loading &&
                state.searchResults.isEmpty() -> Column(Modifier.fillMaxSize()) {
                repeat(4) {
                    ThreadSkeletonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 76.dp)
                            .padding(horizontal = ThreadTheme.spacing.s5),
                    )
                }
            }

            state.searchError != null && state.searchResults.isEmpty() -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            ) {
                ThreadErrorState(
                    title = "吧内搜索失败",
                    message = state.searchError,
                    onRetry = { onEvent(ChannelEvent.SubmitSearch) },
                )
            }

            state.searchResults.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "没有匹配的主题",
                    body = "「${state.searchSubmitted}」在" +
                        "「${state.selectedChannel?.title.orEmpty()}」内没有结果。",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            else -> ChannelTopicList(state, onEvent, rows = state.searchResults)
        }
    }
}

/** Search footer: its own cursor and error, never the channel pager's. */
@Composable
internal fun ChannelSearchFooter(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
                onClick = { onEvent(ChannelEvent.SubmitSearch) },
                text = "重试",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }

        state.searchPhase == ChannelSearchPhase.LoadingMore -> {
            ThreadSpinner(size = 16.dp)
            Spacer(Modifier.width(spacing.s3))
            Text("加载中…", style = typography.meta, color = colors.inkMuted)
        }

        state.searchHasMore -> ThreadButton(
            onClick = { onEvent(ChannelEvent.LoadMoreSearch) },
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
