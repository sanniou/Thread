package ai.saniou.thread.domain.model.forum

import kotlin.time.Instant

/**
 * 一条 Boost（`discourse-boosts` 插件）：读者对某个楼层的一次"扩写/推荐"。
 *
 * 字段只来自服务端负载，不做本地推导：
 * - [cooked] 是服务端渲染好的 HTML，阅读端用与正文同一个 `BodyMarkupV2` 渲染；
 * - [canDelete] / [canFlag] 是服务端给出的当前用户权限，UI 只能据此决定是否
 *   显示删除/举报入口——不要用"作者是否是自己"来推断，管理员也能删别人的。
 *
 * [id] 是 Boost 自身 id（不是楼层 id）；一个楼层可以有 0..n 条 Boost。
 */
data class PostBoost(
    val id: String,
    val cooked: String,
    val authorId: String,
    val authorName: String,
    val authorAvatarUrl: String? = null,
    val canDelete: Boolean = false,
    val canFlag: Boolean = false,
    /**
     * 当前用户对该 Boost 的举报状态，服务端原样返回（`user_flag_status`）。
     *
     * `null` 表示服务端没有报告该字段（插件版本不同），不能当成"未举报"。
     */
    val userFlagStatus: Int? = null,
    /**
     * 服务端给出的发布时间；`null` 表示该负载没有这一字段（例如楼层内的 Boost 列表），
     * 此时调用方不得用"现在"顶替。
     */
    val createdAt: Instant? = null,
)

/**
 * 一条 Boost 写操作之后服务端确认的结果。
 *
 * 服务端只回 `{success: "OK"}` 时不构造本类型——那说明它没有返回 Boost 本体，
 * 调用方要么重新读取（[PostBoost] 从楼层负载回来），要么如实报告"已提交，待刷新"。
 */
sealed interface BoostMutation {
    /** 服务端返回了 Boost 本体，可直接替换本地行。 */
    data class Confirmed(val boost: PostBoost) : BoostMutation

    /** 服务端接受了写操作但没有回本体（`{success:"OK"}`），本地状态需要重新读取。 */
    data object Accepted : BoostMutation
}
