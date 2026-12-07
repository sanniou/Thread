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
 *
 * 投票人 / 评论是本插件的**附带**能力，默认全部失败：没有实现这些端点的适配器
 * 必须诚实地报错，而不是返回空列表冒充“还没有人评论”。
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

    /** 赞成/反对的投票人（服务端最多返回最近约 20 条，`total` 是真实总数）。 */
    suspend fun voters(postId: String): Result<PostVotingVoters> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' cannot list Q&A voters"))

    /** 答案下的评论；[lastCommentId] 为 0 取第一批，否则取该 id 之后的增量。 */
    suspend fun comments(postId: String, lastCommentId: Long = 0L): Result<List<PostVotingComment>> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' cannot list Q&A comments"))

    /** 发表一条答案评论，返回服务端生成的那一行。 */
    suspend fun createComment(postId: String, raw: String): Result<PostVotingComment> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' cannot comment on a Q&A answer"))

    /** 给一条答案评论点赞 / 取消赞（评论只有赞，没有踩）。 */
    suspend fun voteComment(commentId: Long, vote: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("Source '$sourceId' cannot vote on a Q&A comment"))
}

/** One user who voted on a Q&A answer (`GET /post_voting/voters`). */
data class PostVotedUser(
    val id: Long = 0,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
    /** `up` or `down`, verbatim from the plugin. */
    val direction: String = "up",
)

/** Voters page: the plugin caps the rows but reports the real total. */
data class PostVotingVoters(
    val voters: List<PostVotedUser> = emptyList(),
    val total: Int = 0,
)

/** One Q&A answer comment (`discourse-post-voting` comments). */
data class PostVotingComment(
    val id: Long = 0,
    val username: String = "",
    val name: String? = null,
    val avatarUrl: String? = null,
    val raw: String = "",
    val cooked: String = "",
    val createdAt: String? = null,
    val voteCount: Long = 0,
    val userVoted: Boolean = false,
)

/** One reader who voted on the topic itself (`discourse-topic-voting`). */
data class TopicVotedUser(
    val id: Long = 0,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/**
 * `discourse-topic-voting` state after a vote / unvote.
 *
 * `can_vote`, `vote_count` and `votes_left` are the plugin's own response fields; `voted`
 * is not in the payload, so the connector derives it from the call the server accepted
 * (vote => true, unvote => false) — never from a local guess about the count.
 */
data class TopicVoteState(
    val canVote: Boolean = false,
    val voted: Boolean = false,
    val voteCount: Long = 0,
    val votesLeft: Long = 0,
)

/**
 * Topic-level upvote (`discourse-topic-voting`).
 *
 * Routes (CFluxDo `lib/services/discourse/_voting.dart`): `POST /voting/vote` with form
 * `topic_id`, `POST /voting/unvote` with form `topic_id`, and `GET /voting/who?topic_id=`.
 * The two mutations return the plugin's `VoteResponse`; the who endpoint returns an array.
 * A site without the plugin answers 404, so the connector is only registered when the
 * source advertises [ai.saniou.thread.domain.model.SourceCapabilities.supportsTopicVote].
 */
interface TopicVoteConnector : SourceConnector {
    suspend fun vote(topicId: String): Result<TopicVoteState>

    suspend fun unvote(topicId: String): Result<TopicVoteState>

    suspend fun voters(topicId: String): Result<List<TopicVotedUser>>
}

/**
 * 嵌套（树形）话题视图（Discourse `/n/topic/...` 插件路由）。
 *
 * 三个端点都是插件路由：404 必须表达成"该站点未启用嵌套视图"，不能当成空树。
 * 分页令牌由适配器拥有：调用方只传/收 [PageRequest] 与 [Page.next]。
 */
interface NestedThreadConnector : SourceConnector {
    suspend fun getNestedRoots(topicId: String, sort: String, request: PageRequest): Result<Page<NestedNode>>

    /**
     * 从某一楼层进入时的祖先链 + 目标节点。
     *
     * 返回 [NestedContext] 而不是单个节点：进入深楼层时阅读端要画出祖先链（服务端
     * 可能截断，用 [NestedContext.ancestorsTruncated] 如实告知），只返回目标节点
     * 会让"我为什么在这条回复下面"这个上下文丢失。
     */
    suspend fun getNestedContext(topicId: String, postNumber: Long, sort: String): Result<NestedContext>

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

/**
 * 一次嵌套视图"从某楼层进入"的结果。
 *
 * [ancestors] 按从根到父的顺序排列，只包含服务端真实返回的节点；
 * [ancestorsTruncated] 为 true 表示服务端主动截断了祖先链（深楼层常见），
 * 此时 UI 必须说明"上方祖先未全部显示"，而不是假装链条完整。
 */
data class NestedContext(
    val ancestors: List<NestedNode> = emptyList(),
    val target: NestedNode,
    val ancestorsTruncated: Boolean = false,
)

/**
 * 话题内搜索：在**一个话题**里按关键词找楼层（Discourse `GET /search.json?q=term+topic:N`）。
 *
 * 这是独立的窄端口，不复用 [ForumSearchConnector]：站内搜索的语义是"跨站点分组结果"，
 * 而这里只要一个话题内的楼层命中，且必须绑定该话题（服务端用 `topic:` 过滤器收窄）。
 * 参考客户端把查询拼成 `term topic:<id>` 并传 `type_filter=topic`
 * （CFluxDo `lib/providers/topic_search_provider.dart:114-119`），页码从 1 开始。
 */
interface TopicSearchConnector : SourceConnector {
    suspend fun searchInTopic(topicId: String, term: String, request: PageRequest): Result<Page<TopicSearchHit>>
}

/**
 * 话题内搜索的一条命中。
 *
 * [blurb] 是服务端高亮过的摘要片段（可能含 `<b>` 等内联标签）；[username] 为 null
 * 表示服务端没有给出作者，此时 UI 不得凭空填一个名字。
 */
data class TopicSearchHit(
    val postNumber: Long,
    val postId: String,
    val blurb: String,
    val username: String? = null,
)
