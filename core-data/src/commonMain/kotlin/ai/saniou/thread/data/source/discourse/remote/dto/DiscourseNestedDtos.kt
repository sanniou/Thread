package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 嵌套（树形）话题视图的响应体，字段形状来自参考客户端
 * `CFluxDo/lib/models/nested_topic.dart:20-140`。
 *
 * 三个端点都是**可选插件路由**，所以每个集合都默认空、每个可选字段都默认 null：
 * 缺字段不能变成"服务器报告了 0 条"。
 */
@Serializable
data class DiscourseNestedRootsResponse(
    val roots: List<DiscourseNestedNodeDto> = emptyList(),
    @SerialName("has_more_roots")
    val hasMoreRoots: Boolean = false,
)

@Serializable
data class DiscourseNestedChildrenResponse(
    val children: List<DiscourseNestedNodeDto> = emptyList(),
    @SerialName("has_more")
    val hasMore: Boolean = false,
)

@Serializable
data class DiscourseNestedContextResponse(
    @SerialName("ancestor_chain")
    val ancestorChain: List<DiscourseNestedNodeDto> = emptyList(),
    @SerialName("ancestors_truncated")
    val ancestorsTruncated: Boolean = false,
    @SerialName("target_post")
    val targetPost: DiscourseNestedNodeDto? = null,
)

/**
 * 一个树节点：`PostSerializer` 的读侧子集 + 树自身的三个字段。
 *
 * `direct_reply_count` / `total_descendant_count` 都是 **可空**的：只有服务端真的
 * 报告了计数时才有值，`null` 表示"没报告"，UI 不得显示"还有 N 条"。
 */
@Serializable
data class DiscourseNestedNodeDto(
    val id: Long,
    val username: String = "",
    @SerialName("post_number")
    val postNumber: Int = 0,
    @SerialName("reply_to_post_number")
    val replyToPostNumber: Int? = null,
    val cooked: String = "",
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("direct_reply_count")
    val directReplyCount: Int? = null,
    @SerialName("total_descendant_count")
    val totalDescendantCount: Int? = null,
    @SerialName("deleted_post_placeholder")
    val deletedPostPlaceholder: Boolean = false,
    val children: List<DiscourseNestedNodeDto> = emptyList(),
)
