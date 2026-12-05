package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val TOPIC_SEARCH_FIELD_TAG = "v2-topic-search-field"

/**
 * 话题内搜索框（只有声明 `supportsTopicSearch` 的来源才渲染）。
 *
 * 输入是草稿，回车才请求；清空输入或点"清除"都回到普通楼层流。站内搜索是另一条连接器、
 * 返回跨主题结果，所以这里绝不拿它冒充本主题命中。
 */
@Composable
internal fun ThreadTopicSearchHeaderV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s5, end = spacing.s5, bottom = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        // The field takes the remaining width but never more than 420dp; the clear/search
        // buttons stay reachable on a phone instead of being pushed past the row edge.
        Box(modifier = Modifier.weight(1f)) {
            ThreadSearchField(
                value = state.topicSearch.query,
                onValueChange = { text ->
                    onEvent(ThreadEventV2.TopicSearchChanged(text))
                    if (text.isEmpty() && state.topicSearch.active) {
                        onEvent(ThreadEventV2.ClearTopicSearch)
                    }
                },
                placeholder = "本主题内搜索",
                onSearch = { onEvent(ThreadEventV2.SubmitTopicSearch) },
                loading = state.topicSearch.loading,
                clearContentDescription = "清除搜索",
                modifier = Modifier.widthIn(max = 420.dp),
                fieldModifier = Modifier.testTag(TOPIC_SEARCH_FIELD_TAG),
            )
        }
        // 桌面没有软键盘：回车之外必须有可点击的提交路径，否则鼠标用户无法发起搜索。
        ThreadButton(
            onClick = { onEvent(ThreadEventV2.SubmitTopicSearch) },
            text = "搜索",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = state.topicSearch.query.isNotBlank() && !state.topicSearch.loading,
        )
        if (state.topicSearch.active) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ClearTopicSearch) },
                text = "清除",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}
