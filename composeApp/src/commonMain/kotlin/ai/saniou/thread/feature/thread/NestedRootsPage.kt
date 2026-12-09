package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * 一页树形根节点。
 *
 * [nextToken] 由适配器编码（Discourse 的 `page` 是零基），页面只原样保存；
 * null 表示服务端明确没有下一页根节点。
 */
@Immutable
data class NestedRootsPage(
    val roots: List<NestedNodeV2> = emptyList(),
    val nextToken: PageToken? = null,
)