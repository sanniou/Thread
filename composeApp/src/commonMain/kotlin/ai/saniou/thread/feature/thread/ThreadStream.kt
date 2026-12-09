package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSkeletonPost
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * The flat reading stream: title block, OP, replies, paging rows and footer.
 *
 * Split out of [ThreadPage] so the page file stays within the project's file-size budget;
 * the page owns the chrome around it and the scrolling state it receives.
 */
@Composable
internal fun ThreadStream(
    state: ThreadState,
    listState: LazyListState,
    onEvent: (ThreadEvent) -> Unit,
    onAuthorClick: ((String) -> Unit)? = null,
    onOpenTopic: ((String) -> Unit)? = null,
) {
    val spacing = ThreadTheme.spacing
    when {
        // 搜索 / 树形是流级别的替代视图：它们自己加载与报错，不借用平铺流的分页骨架。
        state.topicSearch.active -> ThreadTopicSearchResults(state = state, onEvent = onEvent)
        state.viewMode == ThreadViewMode.Tree -> ThreadTree(
            state = state,
            listState = listState,
            onEvent = onEvent,
        )

        state.isInitialLoading -> Column(
            modifier = Modifier.fillMaxSize().padding(vertical = spacing.s4),
        ) {
            repeat(3) { ThreadSkeletonPost(modifier = Modifier.padding(horizontal = spacing.s5)) }
        }

        state.phase == ThreadPhase.Error -> ThreadErrorState(
            title = "帖子加载失败",
            message = state.errorMessage,
            onRetry = { onEvent(ThreadEvent.Retry) },
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s8),
        )

        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag(THREAD_STREAM_TAG),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            item(key = "thread-title") {
                ReadingColumn(state = state) {
                    ThreadTitleBlock(state = state)
                }
            }
            item(key = "thread-title-divider") { ThreadDivider() }
            val marker = state.reverseMarker
            if (marker != null) {
                item(key = "thread-reverse-marker") {
                    ReadingColumn(state = state) {
                        Text(
                            text = marker,
                            style = ThreadTheme.typography.micro,
                            color = ThreadTheme.colors.inkMuted,
                            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                        )
                    }
                }
            }
            if (state.hasPrevious) {
                item(key = "thread-load-previous") {
                    ReadingColumn(state = state) {
                        Column(Modifier.fillMaxWidth()) {
                            state.windowError?.takeIf { it.earlier }?.let { failure ->
                                ThreadBanner(
                                    message = "更早的楼层加载失败：${failure.message}",
                                    actionLabel = "重试",
                                    onAction = { onEvent(ThreadEvent.RetryWindow(earlier = true)) },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                if (state.loadingPage == ThreadPageLoad.Previous) {
                                    ThreadSpinner(size = 16.dp)
                                } else {
                                    ThreadButton(
                                        onClick = { onEvent(ThreadEvent.LoadPreviousPage) },
                                        text = "加载更早的楼层",
                                        variant = ThreadButtonVariant.Quiet,
                                        size = ThreadButtonSize.Compact,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            items(state.posts, key = { it.id }) { post ->
                ReadingColumn(state = state) {
                    ThreadPostItem(
                        post = post,
                        state = state,
                        onEvent = onEvent,
                        onAuthorClick = onAuthorClick,
                    )
                }
            }
            if (state.posts.size <= 1 && !state.isInitialLoading) {
                item(key = "thread-empty-replies") {
                    ReadingColumn(state = state) {
                        ThreadEmptyState(
                            reason = ThreadEmptyReason.NoContent,
                            title = "还没有回复",
                            body = if (state.poOnly) "只看楼主时没有更多楼层。" else "来抢沙发。",
                            primaryAction = if (state.canCompose && !state.poOnly) {
                                {
                                    ThreadButton(
                                        onClick = { onEvent(ThreadEvent.StartReply) },
                                        text = "回复",
                                        size = ThreadButtonSize.Compact,
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            state.pageErrors.forEach { failure ->
                item(key = "thread-page-error-${failure.page}") {
                    ReadingColumn(state = state) {
                        ThreadBanner(
                            message = "第 ${failure.page} 页加载失败：${failure.message}",
                            actionLabel = "重试",
                            onAction = { onEvent(ThreadEvent.RetryPage(failure.page)) },
                        )
                    }
                }
            }
            item(key = THREAD_FOOTER_KEY) {
                ReadingColumn(state = state) {
                    ThreadFooter(state = state, listState = listState, onEvent = onEvent)
                    if (onOpenTopic != null) {
                        ThreadSuggestedTopics(
                            topics = state.suggestedTopics,
                            onOpenTopic = onOpenTopic,
                        )
                    }
                }
            }
        }
    }
}
