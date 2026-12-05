package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.forum.BoostMutation
import ai.saniou.thread.domain.model.forum.PostBoost
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * Boost（`discourse-boosts` 插件）：读者给一个楼层追加一段"推荐/扩写"。
 *
 * 契约要点：
 * 1. 插件是**可选**的：站点没装插件时 `POST` 会 404，所以入口只能由
 *    `SourceCapabilities.supportsBoost` **且** 楼层负载的 `can_boost` 共同决定。
 * 2. `raw` 是 composer 语法（Markdown），服务端上限 600 字符；超限由服务端拒绝，
 *    错误文本原样呈现，客户端不截断也不静默改写。
 * 3. 写操作的成功必须以服务端确认或返回的本体为准：`{success:"OK"}` 时返回
 *    [BoostMutation.Accepted]（本地需要重新读取），返回本体时返回
 *    [BoostMutation.Confirmed]。
 */
interface BoostConnector : SourceConnector {
    suspend fun createBoost(postId: String, raw: String): Result<BoostMutation>

    suspend fun deleteBoost(boostId: String): Result<Unit>

    suspend fun getBoost(boostId: String): Result<PostBoost>

    /** 举报一条 Boost；`flagTypeId` 来自站点的举报理由列表。 */
    suspend fun flagBoost(boostId: String, flagTypeId: Int, message: String? = null): Result<Unit>

    /**
     * 某个用户发出的 Boost，游标分页（服务端每页 20，`before_boost_id`）。
     *
     * 这里不暴露 `before_boost_id`：分页令牌由适配器拥有（与全项目同一条规则），
     * 未实现时默认失败，绝不返回空页冒充"没有 Boost"。
     */
    suspend fun getUserBoosts(username: String, request: PageRequest): Result<Page<PostBoost>> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' cannot page boosts"))
}

/**
 * post-voting（问答）插件的投票读写。
 *
 * 读侧（票数/方向）随楼层负载一起回来，不需要本连接器；本连接器只负责写。
 * 站点没开插件时整个连接器不注册，`supportsPostVoting` 保持 false。
 */
interface PostVotingConnector : SourceConnector {
    /**
     * 投票。[direction] 只接受 `"up"` / `"down"`；服务端在反方向投票时自动改票。
     *
     * 响应通常只有 `{success:"OK"}`，所以返回服务端**重新读取后**的状态由调用方
     * 决定；这里的 [PostVoting] 只在服务端确实返回了票数时才带真实数字，
     * 否则保持 `voteCount = 0` 且 `canVote` 沿用已知值 —— 调用方不得把 0 当作
     * "票数清零"。
     */
    suspend fun vote(postId: String, direction: String): Result<PostVoting>

    /** 撤销投票；超出站点时间窗时服务端 403，错误原样返回。 */
    suspend fun removeVote(postId: String): Result<PostVoting>
}

/**
 * 嵌套（树形）话题视图（Discourse `/n/topic/...` 插件路由）。
 *
 * 三个端点都是插件路由：404 必须表达成"该站点未启用嵌套视图"，不能当成空树。
 * 分页令牌由适配器拥有：调用方只传/收 [PageRequest] 与 [Page.next]。
 */
interface NestedThreadConnector : SourceConnector {
    suspend fun getNestedRoots(topicId: String, sort: String, request: PageRequest): Result<Page<NestedNode>>

    /** 从某一楼层进入时的祖先链 + 目标子树。 */
    suspend fun getNestedContext(topicId: String, postNumber: Long, sort: String): Result<NestedNode>

    suspend fun getNestedChildren(
        topicId: String,
        postNumber: Long,
        sort: String,
        depth: Int,
        request: PageRequest,
    ): Result<Page<NestedNode>>
}

/**
 * 树形视图的一个节点。
 *
 * [depth] 是**服务端报告的相对深度**（`depth=1` 请求下的直接子节点为 1），不是
 * 客户端推算的缩进层级；[childCount] 为 null 表示服务端没有报告，此时 UI 不能
 * 显示"还有 N 条"。
 */
data class NestedNode(
    val postId: String,
    val postNumber: Long,
    val parentPostNumber: Long? = null,
    val depth: Int = 0,
    val authorName: String,
    val createdAtMillis: Long? = null,
    val cooked: String,
    val childCount: Int? = null,
)
