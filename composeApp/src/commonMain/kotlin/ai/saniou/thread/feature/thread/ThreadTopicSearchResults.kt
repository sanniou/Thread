package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val THREAD_TOPIC_SEARCH_TAG = "thread-thread-topic-search"

/** One hit row's test tag; the row itself is the click target. */
internal fun topicSearchHitTag(postId: String): String = "thread-topic-search-hit-$postId"

/**
 * 本主题内搜索的结果页。
 *
 * 摘要来自服务端的高亮片段（可含 `<b>`），走 [ThreadRichBody] 的同一套语法；作者为 null
 * 时不渲染作者行。点击命中走 [ThreadEvent.OpenTopicSearchHit]，由 reducer 回到平铺流并
 * 复用既有的跳楼路径——结果页不自己计算楼层位置。
 *
 * 空结果只说明"本主题内没有匹配"，不是全站空状态；清除后回到普通楼层流。
 */
@Composable
internal fun ThreadTopicSearchResults(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val search = state.topicSearch
    val listState = rememberLazyListState()

    Column(modifier = Modifier.fillMaxSize().testTag(THREAD_TOPIC_SEARCH_TAG)) {
        ReadingColumn(state = state) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Text(
                    text = "在本主题内搜索「${search.shownTerm.orEmpty()}」",
                    style = typography.label,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = { onEvent(ThreadEvent.ClearTopicSearch) },
                    text = "清除",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
        when {
            search.loading && search.hits.isEmpty() -> Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s6),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadSpinner(size = 16.dp)
            }

            search.error != null && search.hits.isEmpty() -> ThreadErrorState(
                title = "话题内搜索失败",
                message = search.error,
                onRetry = { onEvent(ThreadEvent.SubmitTopicSearch) },
                modifier = Modifier.fillMaxWidth().padding(top = spacing.s6),
            )

            search.hits.isEmpty() -> ThreadEmptyState(
                reason = ThreadEmptyReason.NoContent,
                title = "本主题内没有匹配",
                body = "换一个关键词，搜索仍只限定在本主题内。",
                modifier = Modifier.fillMaxWidth().padding(top = spacing.s6),
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = spacing.s5),
            ) {
                items(search.hits, key = { it.postId }) { hit ->
                    ReadingColumn(state = state) {
                        TopicSearchHitRow(
                            hit = hit,
                            onClick = { onEvent(ThreadEvent.OpenTopicSearchHit(hit)) },
                        )
                    }
                }
                if (search.error != null) {
                    item(key = "topic-search-error") {
                        ReadingColumn(state = state) {
                            ThreadBanner(
                                message = "搜索下一页失败：${search.error}",
                                actionLabel = "重试",
                                onAction = { onEvent(ThreadEvent.LoadMoreTopicSearchHits) },
                            )
                        }
                    }
                }
                if (search.loading) {
                    item(key = "topic-search-loading") {
                        ReadingColumn(state = state) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                ThreadSpinner(size = 14.dp)
                            }
                        }
                    }
                }
                if (search.nextToken != null && !search.loading && search.error == null) {
                    item(key = "topic-search-more") {
                        ReadingColumn(state = state) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                ThreadButton(
                                    onClick = { onEvent(ThreadEvent.LoadMoreTopicSearchHits) },
                                    text = "加载更多命中",
                                    variant = ThreadButtonVariant.Quiet,
                                    size = ThreadButtonSize.Compact,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicSearchHitRow(hit: TopicSearchHit, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(topicSearchHitTag(hit.postId))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            Text(
                text = "#${hit.postNumber}",
                style = typography.numeric,
                color = colors.accent,
                maxLines = 1,
            )
            hit.authorName?.let { author ->
                Text(
                    text = author,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (hit.blurb.isNotBlank()) {
            ThreadRichBody(
                source = hit.blurb,
                style = typography.uiBody,
                color = colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
