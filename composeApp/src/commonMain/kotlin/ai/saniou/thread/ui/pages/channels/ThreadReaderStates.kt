package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadSkeleton
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPhase
import ai.saniou.thread.feature.thread.ThreadReadingState
import ai.saniou.thread.feature.thread.ThreadReadingStore
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The reader's four top-level surfaces, in the order the store's own state selects them:
 * first-load skeleton, initial-load failure, empty topic, floors.
 *
 * Every branch is driven by a field the dependency actually wrote — `phase`/`errorMessage`
 * from a failed `loadThread`, `posts` from the page it returned, `poOnly` from the reader's
 * own filter. Nothing here invents an offline or "not found" reason the loader did not send.
 */
@Composable
internal fun ReaderBody(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
    onOpenProfile: ((String, String) -> Unit)? = null,
    onOpenReference: ((Long) -> Unit)? = null,
    onOpenTopic: ((String, String) -> Unit)? = null,
    listState: LazyListState? = null,
    reading: ThreadReadingState = ThreadReadingState(),
    readingStore: ThreadReadingStore? = null,
    onOpenSummary: (() -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        val treeListState = listState ?: androidx.compose.foundation.lazy.rememberLazyListState()
        when {
            state.topicSearch.active -> ThreadTopicSearchResults(
                state = state,
                onEvent = onEvent,
                modifier = Modifier.fillMaxSize(),
            )

            state.viewMode == ai.saniou.thread.feature.thread.ThreadViewMode.Tree -> ThreadTreeView(
                state = state,
                listState = treeListState,
                onEvent = onEvent,
                onOpenProfile = onOpenProfile,
                modifier = Modifier.fillMaxSize(),
            )

            state.isInitialLoading -> ReaderSkeleton()

            // The first read failed: show the dependency's own message and the store's own
            // retry (the same reload event the toolbar's refresh dispatches). An error must
            // never be painted as an empty topic.
            state.phase == ThreadPhase.Error && state.posts.isEmpty() -> ThreadEmpty(
                title = "楼层读取失败",
                message = state.errorMessage?.takeIf { it.isNotBlank() }
                    ?: "来源没有返回内容，原因未知。",
                kind = ThreadEmptyKind.Error,
                actionLabel = "重试",
                onAction = { onEvent(ThreadEvent.Retry) },
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag(ThreadChannelsTestTags.ReaderError),
            )

            // No header at all: the reader was opened without a topic route.
            state.header == null -> ThreadEmpty(
                title = "没有可读取的主题",
                message = "选择左侧的一个主题后再打开阅读栏。",
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag(ThreadChannelsTestTags.ReaderEmpty),
            )

            // The source answered, but the window carries no floor. 只看楼主 gets its own
            // copy and its own undo action so the reader does not mistake a filter for an
            // empty topic.
            state.posts.isEmpty() -> ThreadEmpty(
                title = if (state.poOnly) "只看楼主时没有楼层" else "这个主题还没有楼层",
                message = if (state.poOnly) {
                    "当前只显示楼主的楼层，这个窗口里没有。关闭后会重新显示全部楼层。"
                } else {
                    "来源返回了空的楼层列表。刷新会重新请求第一页。"
                },
                actionLabel = if (state.poOnly) "查看全部" else "刷新",
                onAction = {
                    onEvent(if (state.poOnly) ThreadEvent.TogglePoOnly else ThreadEvent.Refresh)
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag(ThreadChannelsTestTags.ReaderEmpty),
            )

            else -> ReaderFloors(
                state = state,
                onEvent = onEvent,
                onOpenProfile = onOpenProfile,
                onOpenReference = onOpenReference,
                listState = treeListState,
                onOpenSummary = onOpenSummary,
                readingStore = readingStore,
                onOpenTopic = onOpenTopic,
            )
        }
    }
}

/** First-load skeleton: the same grammar as the rest of the product, never a spinner. */
@Composable
private fun ReaderSkeleton() {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(spacing.s24),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThreadSkeleton(width = 320.dp, height = spacing.s24)
        ThreadSkeleton(width = 200.dp, height = spacing.s12)
        repeat(4) { ThreadSkeletonRow() }
    }
}

/** Footer of the floor window: loading, failed next page, another page, or the real end. */
@Composable
internal fun ReaderFooter(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        val loading = state.loadingPage != null
        // This is the list's forward edge only. Previous-page navigation lives in the jump
        // dialog behind the page counter; putting it here made scroll-to-bottom look like it
        // should walk backwards and sat beside 已经到底了.
        when {
            loading -> ThreadSkeletonRow()

            state.errorMessage != null -> {
                BasicText(
                    text = state.errorMessage,
                    style = ThreadTheme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(ThreadEvent.Retry) },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                )
            }

            state.hasNext -> ThreadButton(
                text = "加载下一页",
                onClick = { onEvent(ThreadEvent.LoadNextPage) },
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
