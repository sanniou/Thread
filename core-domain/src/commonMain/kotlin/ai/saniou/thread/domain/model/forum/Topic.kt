package ai.saniou.thread.domain.model.forum

import ai.saniou.thread.domain.model.Tag
import kotlin.time.Instant

/**
 * 话题/主题模型 (原 Post)
 *
 * @param id 话题唯一ID
 * @param channelId 所属频道ID
 * @param channelName 所属频道名称
 * @param title 标题
 * @param content 内容
 * @param author 作者信息
 * @param createdAt 创建时间
 * @param commentCount 评论/回复数量 (原 replyCount)
 * @param images 图片列表
 * @param isLocal 是否本地记录
 * @param sourceName 来源标识
 * @param sourceUrl 来源URL
 * @param comments 评论列表 (原 replies)
 * @param remainingCount 剩余评论数
 * @param lastViewedCommentId 最后阅读的评论ID
 */
data class Topic(
    val id: String,
    val channelId: String,
    val channelName: String,

    val title: String?,
    val content: String,
    val summary: String?,

    val author: Author,

    val createdAt: Instant,

    val commentCount: Long,
    val agreeCount: Long? = null,
    val disagreeCount: Long? = null,
    val isCollected: Boolean? = null,
    val images: List<Image> = emptyList(),

    // 状态标记
    val isLocal: Boolean = false,

    // 来源信息
    val sourceId: String,
    val sourceName: String,
    val sourceUrl: String,

    // 详情页数据
    val comments: List<Comment> = emptyList(),
    val tags: List<Tag> = emptyList(),
    val lastViewedCommentId: String? = null,
    val lastReplyAt: Long? = null,

    /**
     * 本地访问时间（epoch millis）。`null` 表示从未读过。
     *
     * 列表的“已读/未读”只看这一个字段；它不是来源字段，所以刷新详情/列表时
     * 由 upsert 保留（`upsertTopic` 不覆盖 `lastVisitedAt`）。
     */
    val lastVisitedAt: Long? = null,

    /**
     * 主题级投票（Tieba `thread.poll_info` / `origin_thread_info.poll_info`）。
     *
     * 只在读取该主题时由来源的真实负载填充：它不是话题列表字段，也不参与本地
     * 持久化模型（数据库行没有投票列），所以缓存层必须显式保留它。
     */
    val poll: Poll? = null,

    /**
     * post-voting（问答）标记；`null` = 站点没开插件或负载没有该字段。
     *
     * 只有 [TopicVoting.isQa] 为 true 时才允许出现"答案"排序与投票 UI。
     */
    val voting: TopicVoting? = null,

    /**
     * 回复数是否是来源真的给的。
     *
     * 用户动态、搜索这类负载只带主题 id/标题，不带回复数；把它们映射成 `0` 会在列表上
     * 打印「0 回复」，这是一条编造的事实。`false` 表示“不知道”，列表渲染热度/时间而不是
     * 一个数字。默认 `true`，因为绝大多数读取路径确实带了 `replyCount`。
     */
    val commentCountKnown: Boolean = true,

    /**
     * 创建时间是否是来源真的给的。
     *
     * 版块详情、关联串这类负载只带"最后回复时间"，把它当创建时间会让一条 2015 年的串
     * 显示成"1 分钟前"。`false` 表示时间未知，列表不渲染时间标签。
     */
    val createdAtKnown: Boolean = true,
)
