package ai.saniou.thread.ui.pages.feed

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.v2.feed.FeedEventV2
import ai.saniou.thread.v2.feed.FeedLoadPhaseV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import ai.saniou.thread.v2.feed.FeedStateV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/*
 * The honest-failure and empty/loading surfaces of the feed list: a partial-source banner with
 * a per-source retry, one-sentence refresh/stale notices with a real action, the filtered empty
 * state and the store's own paging footer. Split out of ThreadFeedListPane.kt to keep both files
 * under the 450-line budget; every function here dispatches a v2 FeedEventV2.
 */

/**
 * Partial-read failure of contract §4/§8: the sources that failed stay named with their own
 * message and their own retry, while the healthy rows above stay usable.
 *
 * The v2 reducer exposes one retry event for the failure set (`RetryFailedSources`), so a
 * per-source button dispatches exactly that; when more than one source failed the banner says
 * that the retry covers all of them instead of pretending it re-reads only one.
 */
@Composable
internal fun SourceFailuresBanner(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.dangerSoft)
            .testTag(ThreadFeedTestTags.SourceFailures)
            .padding(horizontal = spacing.s16, vertical = spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "${state.failedSourceNames} 读取失败",
                style = typography.bodyStrong.copy(color = colors.danger),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.retryingSourceIds.isNotEmpty()) {
                BasicText(
                    text = "正在重试…",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
            ThreadIconButton(
                contentDescription = "隐藏来源失败提示",
                onClick = { onEvent(FeedEventV2.DismissBanner) },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Close)
            }
        }
        state.sourceFailures.forEach { failure ->
            SourceFailureRow(failure = failure, state = state, onEvent = onEvent)
        }
        if (state.sourceFailures.size > 1) {
            BasicText(
                text = "重试会同时重新读取全部失败来源。",
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 2,
            )
        }
        state.retryError?.let { error ->
            BasicText(
                text = error,
                style = typography.meta.copy(color = colors.danger),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SourceFailureRow(
    failure: FeedSourceFailureV2,
    state: FeedStateV2,
    onEvent: (FeedEventV2) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val retrying = failure.sourceId in state.retryingSourceIds
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = failure.sourceName,
            style = typography.bodyStrong.copy(color = colors.ink),
            maxLines = 1,
        )
        BasicText(
            text = failure.message,
            style = typography.meta.copy(color = colors.inkSecondary),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        ThreadButton(
            text = "重试",
            onClick = { onEvent(FeedEventV2.RetryFailedSources) },
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = !retrying,
            loading = retrying,
            contentDescription = "重试 ${failure.sourceName}",
        )
    }
}

/** Refresh-failure / stale-cache strip: one sentence, one real action, never a dead ×. */
@Composable
internal fun FeedNotice(
    message: String,
    tone: Color,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(start = spacing.s16, end = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = message,
            style = ThreadTheme.typography.meta.copy(color = tone),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        ThreadButton(
            text = actionLabel,
            onClick = onAction,
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
        if (onDismiss != null) {
            ThreadIconButton(
                contentDescription = "隐藏提示",
                onClick = onDismiss,
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Close)
            }
        }
    }
}

@Composable
internal fun FeedEmpty(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
    val filtered = state.hasActiveFilters || state.hiddenByFilter > 0
    ThreadEmpty(
        title = if (filtered) "没有符合条件的条目" else "信息流是空的",
        message = when {
            filtered -> "当前筛选没有匹配的条目；清除筛选会重新读取全部来源。"
            state.cached -> "网络不可用，本地也没有缓存下来的内容。"
            else -> "来源返回了空列表。刷新会重新请求第一页。"
        },
        actionLabel = if (filtered) "清除筛选" else "刷新",
        onAction = {
            if (filtered) onEvent(FeedEventV2.ClearFilters) else onEvent(FeedEventV2.Refresh)
        },
    )
}

@Composable
internal fun FeedFooter(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ThreadFeedTestTags.Footer)
            .padding(vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        when {
            state.phase == FeedLoadPhaseV2.LoadingMore -> ThreadSkeletonRow()

            state.loadMoreError != null -> {
                BasicText(
                    text = state.loadMoreError,
                    style = ThreadTheme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.s16),
                )
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(FeedEventV2.LoadMore) },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                )
            }

            state.hasMore -> ThreadButton(
                text = "加载更多",
                onClick = { onEvent(FeedEventV2.LoadMore) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )

            else -> BasicText(
                text = "已经到底了",
                style = ThreadTheme.typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}
