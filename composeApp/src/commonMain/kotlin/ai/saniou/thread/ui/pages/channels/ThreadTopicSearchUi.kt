package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadSpinner
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.TopicSearchHit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal fun topicSearchHitTag(postId: String): String = "thread-topic-search-hit-$postId"

/**
 * 话题内搜索框（只有声明 `supportsTopicSearch` 的来源才渲染）。
 *
 * 输入是草稿，回车才请求；清空输入或点"清除"都回到普通楼层流。站内搜索是另一条连接器，
 * 返回跨主题结果，所以这里绝不拿它冒充本主题命中。
 */
@Composable
internal fun ThreadTopicSearchHeader(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val search = state.topicSearch
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = spacing.s16, end = spacing.s16, bottom = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadField(
            value = search.query,
            onValueChange = { text ->
                onEvent(ThreadEvent.TopicSearchChanged(text))
                if (text.isEmpty() && search.active) {
                    onEvent(ThreadEvent.ClearTopicSearch)
                }
            },
            modifier = Modifier.weight(1f),
            type = ThreadFieldType.Search,
            placeholder = "本主题内搜索",
            onSearch = { onEvent(ThreadEvent.SubmitTopicSearch) },
            fieldContentDescription = "本主题内搜索",
            fieldModifier = Modifier.testTag(TOPIC_SEARCH_FIELD_TAG),
        )
        ThreadButton(
            text = "搜索",
            onClick = { onEvent(ThreadEvent.SubmitTopicSearch) },
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
            enabled = search.query.isNotBlank() && !search.loading,
        )
        if (search.active) {
            ThreadButton(
                text = "清除",
                onClick = { onEvent(ThreadEvent.ClearTopicSearch) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/**
 * 本主题内搜索的结果页。
 *
 * 摘要来自服务端的高亮片段（可含 `<b>`），走同一套正文语法；点击命中走
 * [ThreadEvent.OpenTopicSearchHit]，由 reducer 回到平铺流并复用既有跳楼路径。
 */
@Composable
internal fun ThreadTopicSearchResults(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val search = state.topicSearch
    Column(modifier = modifier.fillMaxSize().testTag(THREAD_TOPIC_SEARCH_TAG)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s16, vertical = spacing.s12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            BasicText(
                text = "在本主题内搜索「${search.shownTerm.orEmpty()}」",
                style = typography.label.copy(color = colors.inkSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ThreadButton(
                text = "清除",
                onClick = { onEvent(ThreadEvent.ClearTopicSearch) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
        when {
            search.loading && search.hits.isEmpty() -> Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s24),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadSpinner(size = 16.dp)
            }

            search.error != null && search.hits.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = spacing.s24),
                contentAlignment = Alignment.Center,
            ) {
                ThreadEmpty(
                    title = "话题内搜索失败",
                    message = search.error,
                    kind = ThreadEmptyKind.Error,
                    actionLabel = "重试",
                    onAction = { onEvent(ThreadEvent.SubmitTopicSearch) },
                )
            }

            search.hits.isEmpty() -> Box(
                modifier = Modifier.fillMaxWidth().padding(top = spacing.s24),
                contentAlignment = Alignment.Center,
            ) {
                ThreadEmpty(
                    title = "本主题内没有匹配",
                    message = "换一个关键词，搜索仍只限定在本主题内。",
                )
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = spacing.s16,
                    end = spacing.s16,
                    bottom = spacing.s24,
                ),
            ) {
                items(search.hits, key = { it.postId }) { hit ->
                    TopicSearchHitRow(
                        hit = hit,
                        onClick = { onEvent(ThreadEvent.OpenTopicSearchHit(hit)) },
                    )
                }
                if (search.error != null) {
                    item(key = "topic-search-error") {
                        ReaderBanner(
                            message = "搜索下一页失败：${search.error}",
                            actionLabel = "重试",
                            onAction = { onEvent(ThreadEvent.LoadMoreTopicSearchHits) },
                            modifier = Modifier.padding(vertical = spacing.s8),
                        )
                    }
                }
                if (search.loading) {
                    item(key = "topic-search-loading") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s12),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            ThreadSpinner(size = 14.dp)
                        }
                    }
                }
                if (search.nextToken != null && !search.loading && search.error == null) {
                    item(key = "topic-search-more") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s12),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            ThreadButton(
                                text = "加载更多命中",
                                onClick = { onEvent(ThreadEvent.LoadMoreTopicSearchHits) },
                                variant = ThreadButtonVariant.Ghost,
                                size = ThreadButtonSize.Small,
                            )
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
            .padding(vertical = spacing.s8),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            BasicText(
                text = "#${hit.postNumber}",
                style = typography.label.copy(color = colors.accent),
                maxLines = 1,
            )
            hit.authorName?.let { author ->
                BasicText(
                    text = author,
                    style = typography.meta.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (hit.blurb.isNotBlank()) {
            ThreadRichBody(
                source = hit.blurb,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
