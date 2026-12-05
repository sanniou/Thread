package ai.saniou.thread.domain.model.forum

/**
 * post-voting（问答）插件给一个楼层带来的投票状态。
 *
 * 只有插件序列化了这些字段时才有值，所以每个字段都保留"服务端没报告"这一状态：
 * - [voteCount] 为 0 表示服务端报告了 0 票，不代表"没有投票功能"；
 * - [voteDirection] 为 `null` 表示当前用户**没有投过票**，而 `-1` / `1` 是服务端
 *   给出的真实方向。是否允许投票看 [canVote]，不看方向。
 *
 * 站点关掉插件时整个对象为 `null`（[Comment.voting]），而不是一个全零对象：
 * 全零对象会让 UI 画出"0 票，可投票"，而服务端根本不接受投票。
 */
data class PostVoting(
    val voteCount: Long = 0,
    /** 当前用户的投票方向：`1` 赞成，`-1` 反对，`null` 未投票。 */
    val voteDirection: Int? = null,
    /**
     * 服务端是否允许当前用户投票（`post_voting_has_votes` 之外还要看权限与时间窗）。
     *
     * 默认 false：只有服务端明确说可投时 UI 才显示投票控件；撤销投票可能因为
     * 时间窗过期被服务端 403，那条错误必须原样呈现。
     */
    val canVote: Boolean = false,
)

/**
 * 问答话题（post-voting）在 [Topic] 上的标记。
 *
 * [isQa] 来自 `is_post_voting`：只有它为 true 时才允许出现"答案"排序与投票 UI。
 */
data class TopicVoting(
    val isQa: Boolean = false,
    /** 服务端报告的票数（`post_voting_vote_count`），没有该字段时为 null。 */
    val voteCount: Long? = null,
    /** 当前用户对话题首帖的投票方向（`post_voting_user_voted_direction`）。 */
    val userVotedDirection: String? = null,
)
