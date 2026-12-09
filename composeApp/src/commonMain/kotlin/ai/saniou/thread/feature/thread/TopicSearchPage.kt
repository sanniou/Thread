package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * 一条话题内搜索命中。
 *
 * [blurb] 是服务端高亮过的摘要片段（可能带 `<b>`），[authorName] 为 null 表示服务端
 * 没有给出作者：页面不补名字，只少显示一行。
 */
@Immutable
data class TopicSearchHitV2(
    val postNumber: Long,
    val postId: String,
    val blurb: String,
    val authorName: String? = null,
)

/**
 * 一页话题内搜索命中。
 *
 * [nextToken] 不透明；null 表示服务端没有更多命中。
 */
@Immutable
data class TopicSearchPage(
    val hits: List<TopicSearchHitV2> = emptyList(),
    val nextToken: PageToken? = null,
)