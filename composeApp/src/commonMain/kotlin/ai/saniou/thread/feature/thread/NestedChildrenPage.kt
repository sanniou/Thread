package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * 一个节点的子回复页。
 *
 * [nextToken] 不透明、适配器私有；页面只把它原样交给下一次请求，绝不推导页码。
 */
@Immutable
data class NestedChildrenPage(
    val nodes: List<NestedNodeV2> = emptyList(),
    val nextToken: PageToken? = null,
)