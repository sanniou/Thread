package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSkeletonPost
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * Split out of [ThreadPageV2] so the page file stays within the project's file-size budget;
 * the page owns the chrome around it and the scrolling state it receives.
 */
@Composable
internal fun ThreadStreamV2(
    state: ThreadStateV2,
    listState: LazyListState,
    onEvent: (ThreadEventV2) -> Unit,
    onAuthorClick: ((String) -> Unit)? = null,
    onOpenTopic: ((String) -> Unit)? = null,
) {
    val spacing = ThreadThemeV2.spacing
    when {
        // 搜索 / 树形是流级别的替代视图：它们自己加载与报错，不借用平铺流的分页骨架。
        state.topicSearch.active -> ThreadTopicSearchResultsV2(state = state, onEvent = onEvent)
        state.viewMode == ThreadViewModeV2.Tree -> ThreadTreeV2(
            state = state,
            listState = listState,
            onEvent = onEvent,
        )

        state.isInitialLoading -> Column(
            modifier = Modifier.fillMaxSize().padding(vertical = spacing.s4),
        ) {
            repeat(3) { ThreadSkeletonPost(modifier = Modifier.padding(horizontal = spacing.s5)) }
        }

        state.phase == ThreadPhaseV2.Error -> ThreadErrorState(
            title = "帖子加载失败",
            message = state.errorMessage,
            onRetry = { onEvent(ThreadEventV2.Retry) },
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s8),
        )

        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag(THREAD_STREAM_TAG),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            item(key = "thread-title") {
                ReadingColumnV2(state = state) {
                    ThreadTitleBlockV2(state = state)
                }
            }
            item(key = "thread-title-divider") { ThreadDivider() }
            val marker = state.reverseMarker
            if (marker != null) {
                item(key = "thread-reverse-marker") {
                    ReadingColumnV2(state = state) {
                        Text(
                            text = marker,
                            style = ThreadThemeV2.typography.micro,
                            color = ThreadThemeV2.colors.inkMuted,
                            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                        )
                    }
                }
            }
            if (state.hasPrevious) {
                item(key = "thread-load-previous") {
                    ReadingColumnV2(state = state) {
                        Column(Modifier.fillMaxWidth()) {
                            state.windowError?.takeIf { it.earlier }?.let { failure ->
                                ThreadBannerV2(
                                    message = "更早的楼层加载失败：${failure.message}",
                                    actionLabel = "重试",
                                    onAction = { onEvent(ThreadEventV2.RetryWindow(earlier = true)) },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                if (state.loadingPage == ThreadPageLoadV2.Previous) {
                                    ThreadSpinner(size = 16.dp)
                                } else {
                                    ThreadButton(
                                        onClick = { onEvent(ThreadEventV2.LoadPreviousPage) },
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
                ReadingColumnV2(state = state) {
                    ThreadPostItemV2(
                        post = post,
                        state = state,
                        onEvent = onEvent,
                        onAuthorClick = onAuthorClick,
                    )
                }
            }
            if (state.posts.size <= 1 && !state.isInitialLoading) {
                item(key = "thread-empty-replies") {
                    ReadingColumnV2(state = state) {
                        ThreadEmptyState(
                            reason = ThreadEmptyReasonV2.NoContent,
                            title = "还没有回复",
                            body = if (state.poOnly) "只看楼主时没有更多楼层。" else "来抢沙发。",
                            primaryAction = if (state.canCompose && !state.poOnly) {
                                {
                                    ThreadButton(
                                        onClick = { onEvent(ThreadEventV2.StartReply) },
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
                    ReadingColumnV2(state = state) {
                        ThreadBannerV2(
                            message = "第 ${failure.page} 页加载失败：${failure.message}",
                            actionLabel = "重试",
                            onAction = { onEvent(ThreadEventV2.RetryPage(failure.page)) },
                        )
                    }
                }
            }
            item(key = THREAD_FOOTER_KEY) {
                ReadingColumnV2(state = state) {
                    ThreadFooterV2(state = state, listState = listState, onEvent = onEvent)
                    if (onOpenTopic != null) {
                        ThreadSuggestedTopicsV2(
                            topics = state.suggestedTopics,
                            onOpenTopic = onOpenTopic,
                        )
                    }
                }
            }
        }
    }
}
