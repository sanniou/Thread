package ai.saniou.thread.domain.model.forum

import kotlin.time.Instant

/**
 * 评论/回复模型 (原 ThreadReply)
 *
 * @param id 评论ID
 * @param topicId 所属话题ID (原 threadId)
 * @param author 作者信息
 * @param createdAt 创建时间
 * @param title 标题 (通常为空)
 * @param content 内容
 * @param images 图片列表
 * @param isAdmin 是否管理员
 * @param floor 楼层号；`0` 表示该来源没有楼层（例如 NMB 的回复只有 post id）
 * @param replyToId 回复目标ID (可选，用于引用回复)
 */
data class Comment(
    val id: String,
    val topicId: String,
    val author: Author,
    val createdAt: Instant,
    val title: String?,
    val content: String,
    val images: List<Image> = emptyList(),
    val isAdmin: Boolean,
    val floor: Long,
    val replyToId: String? = null,
    val sourceId: String? = null,
    val agreeCount: Long? = null,
    val disagreeCount: Long? = null,
    val subCommentCount: Int = 0,
    val authorLevel: Int? = null,
    val isPo: Boolean = false,
    val subCommentsPreview: List<Comment> = emptyList(), // 楼中楼预览 (前N条)
    /** Plugin-derived state (polls, reactions, accepted answer); empty for plain sources. */
    val extras: PostExtras = PostExtras(),
    /**
     * `discourse-boosts` 插件的 Boost 列表，来自楼层负载本身。
     *
     * 空列表表示"服务端没有带 Boost"，而不是"该楼层不能被 Boost"；后者由
     * [canBoost] 单独表达，两者不能互相推导。
     */
    val boosts: List<PostBoost> = emptyList(),
    /** 服务端是否允许当前用户为该楼层创建 Boost（`can_boost`）。 */
    val canBoost: Boolean = false,
    /**
     * post-voting（问答）插件给该楼层的投票状态；`null` = 站点没开插件。
     *
     * 用可空类型而不是全零对象：全零会让 UI 画出"0 票，可投票"，
     * 而服务端根本不接受投票。
     */
    val voting: PostVoting? = null,
    /**
     * The server flags this floor as deleted (`deleted`).
     *
     * A deleted floor is still in the stream: Discourse keeps it in place and lets its author
     * or a moderator restore it. The reader renders the placeholder instead of the body, so a
     * missing body never reads as a rendering bug.
     */
    val isDeleted: Boolean = false,
    /**
     * The server says this reader may restore the deleted floor (`can_recover`).
     *
     * Only meaningful together with [isDeleted]; a payload that reports neither is a floor
     * nobody can restore, which is the honest default.
     */
    val canRecover: Boolean = false,
    /**
     * 悄悄话（Discourse `post_type == 4`）：只有版主/管理员看得到的楼层。
     *
     * 服务端已经把非员工看不到的楼层过滤掉了；能收到这一位只说明读者有查看权限，
     * 页面据此画「悄悄话」标记，绝不把它当成“所有人可见”。
     */
    val isWhisper: Boolean = false,
    /**
     * The source's own display reference when [floor] is not an ordinal.
     *
     * NMB has no floor: a reply is addressed by its post id and the reference client
     * prints `No.<id>`. Keeping that label here (instead of overloading [floor]) lets
     * identity chips show the real reference while the rail, totals and jumps keep
     * treating this post as “no ordinal floor”. Tieba leaves this null and uses `#<floor>`.
     */
    val postLabel: String? = null,
)
