package ai.saniou.thread.v3.pages.feed

import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3SkeletonRow
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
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
 * state and the store's own paging footer. Split out of V3FeedListPane.kt to keep both files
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
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.dangerSoft)
            .testTag(V3FeedTestTags.SourceFailures)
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
            V3IconButton(
                contentDescription = "隐藏来源失败提示",
                onClick = { onEvent(FeedEventV2.DismissBanner) },
                variant = V3IconButtonVariant.Plain,
                size = V3IconButtonSize.Small,
            ) {
                BasicText(
                    text = "×",
                    style = typography.bodyStrong.copy(color = colors.inkSecondary),
                )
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
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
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
        V3Button(
            text = "重试",
            onClick = { onEvent(FeedEventV2.RetryFailedSources) },
            variant = V3ButtonVariant.Secondary,
            size = V3ButtonSize.Small,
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
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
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
            style = ThreadV3Theme.typography.meta.copy(color = tone),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        V3Button(
            text = actionLabel,
            onClick = onAction,
            variant = V3ButtonVariant.Ghost,
            size = V3ButtonSize.Small,
        )
        if (onDismiss != null) {
            V3IconButton(
                contentDescription = "隐藏提示",
                onClick = onDismiss,
                variant = V3IconButtonVariant.Plain,
                size = V3IconButtonSize.Small,
            ) {
                BasicText(
                    text = "×",
                    style = ThreadV3Theme.typography.bodyStrong.copy(color = colors.inkMuted),
                )
            }
        }
    }
}

@Composable
internal fun FeedEmpty(state: FeedStateV2, onEvent: (FeedEventV2) -> Unit) {
    val filtered = state.hasActiveFilters || state.hiddenByFilter > 0
    V3Empty(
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
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(V3FeedTestTags.Footer)
            .padding(vertical = spacing.s12),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        when {
            state.phase == FeedLoadPhaseV2.LoadingMore -> V3SkeletonRow()

            state.loadMoreError != null -> {
                BasicText(
                    text = state.loadMoreError,
                    style = ThreadV3Theme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = spacing.s16),
                )
                V3Button(
                    text = "重试",
                    onClick = { onEvent(FeedEventV2.LoadMore) },
                    variant = V3ButtonVariant.Secondary,
                    size = V3ButtonSize.Small,
                )
            }

            state.hasMore -> V3Button(
                text = "加载更多",
                onClick = { onEvent(FeedEventV2.LoadMore) },
                variant = V3ButtonVariant.Ghost,
                size = V3ButtonSize.Small,
            )

            else -> BasicText(
                text = "已经到底了",
                style = ThreadV3Theme.typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}
