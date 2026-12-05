package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * 阅读面的两种流式：平铺（服务端楼层顺序）与树形（嵌套话题插件）。
 *
 * 树形只对声明了 `supportsNestedTree` 的来源出现；默认平铺，所以没有插件的站点
 * 完全不知道这个开关存在。
 */
enum class ThreadViewModeV2 { Flat, Tree }

/**
 * 树形视图的一个节点，已由接线层把 [ai.saniou.thread.domain.source.NestedNode]
 * 映射成展示值。
 *
 * [childCount] 为 null 表示服务端没有报告数量：页面必须只显示"展开"而不带数字，
 * 不能把 null 当成 0，也不能编一个数字。0 是服务端确认的"没有子回复"。
 */
@Immutable
data class NestedNodeV2(
    val postId: String,
    val postNumber: Long,
    /** 展示层级：根为 0，直接子回复为 1，由渲染层按展开关系推导。 */
    val depth: Int,
    val authorName: String,
    val timeLabel: String,
    val body: String,
    val childCount: Int? = null,
    val parentPostNumber: Long? = null,
)

/**
 * 一个节点的子回复页。
 *
 * [nodes] 是已经读回来的全部子回复（服务端顺序，跨页合并时去重），
 * [nextToken] 是不透明的下一页令牌：null 表示服务端已经宣告结束。
 * [error] 只属于这一个节点，父节点与兄弟节点不受影响。
 */
@Immutable
data class NestedChildrenStateV2(
    val nodes: List<NestedNodeV2> = emptyList(),
    val nextToken: PageToken? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/** 从某个楼层进入时的祖先链（`getNestedContext`）。 */
@Immutable
data class NestedContextV2(
    val ancestors: List<NestedNodeV2> = emptyList(),
    val target: NestedNodeV2,
    /**
     * 服务端主动截断了祖先链。
     *
     * true 时页面必须在链条上方写明"上方祖先未全部显示"，不能把一条缺头的链
     * 当成完整上下文。
     */
    val ancestorsTruncated: Boolean = false,
)

/**
 * 树形阅读的完整状态。
 *
 * [sort] 是插件自己的排序键（`old` 为默认），原样传给连接器；
 * [expanded] 记录已展开的节点 post id，[children] 只保存按节点索引的子回复页。
 * 折叠会连同该节点已加载的整棵子树一起丢弃，重新展开时重新从第一页读。
 */
@Immutable
data class NestedTreeStateV2(
    val roots: List<NestedNodeV2> = emptyList(),
    val nextToken: PageToken? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val sort: String = "old",
    val expanded: Set<String> = emptySet(),
    val children: Map<String, NestedChildrenStateV2> = emptyMap(),
    /** 当前打开的祖先链；null 表示没有打开。 */
    val context: NestedContextV2? = null,
    /** 正在打开的祖先链所属楼层；失败后内联重试仍能请求同一条链。 */
    val contextPostNumber: Long? = null,
    val contextLoading: Boolean = false,
    val contextError: String? = null,
) {
    /** All loaded nodes (roots and every loaded child), for resolving one post id. */
    fun node(postId: String): NestedNodeV2? =
        roots.firstOrNull { it.postId == postId }
            ?: children.values.asSequence().flatMap { it.nodes.asSequence() }
                .firstOrNull { it.postId == postId }

    fun isExpanded(postId: String): Boolean = postId in expanded

    fun childrenOf(postId: String): NestedChildrenStateV2? = children[postId]
}