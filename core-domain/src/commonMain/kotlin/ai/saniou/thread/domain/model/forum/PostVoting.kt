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
 * 话题（topic）上的投票状态，来自两个**不同**的插件：
 *
 * - `isQa` 来自 `is_post_voting`（`discourse-post-voting`），只控制问答话题的答案排序；
 * - [voteCount] / [canVote] / [userVoted] 来自 `vote_count` / `can_vote` / `user_voted`
 *   （`discourse-topic-voting`），只控制**话题本身**的赞成票。
 *
 * 两个插件互不依赖，所以字段分开保存：站点可以只有问答、只有话题投票，或两者都有。
 * 插件没装时对应字段保持 `null`/`false`，UI 不画任何入口。
 */
data class TopicVoting(
    val isQa: Boolean = false,
    /** 服务端报告的话题票数（`vote_count`），没有该字段时为 null。 */
    val voteCount: Long? = null,
    /** 当前用户对话题首帖的投票方向（`post_voting_user_voted_direction`）。 */
    val userVotedDirection: String? = null,
    /** `discourse-topic-voting`：当前读者可以给这个话题投票（`can_vote`）。 */
    val canVote: Boolean = false,
    /** `discourse-topic-voting`：当前读者已经投过这个话题（`user_voted`）。 */
    val userVoted: Boolean = false,
)
