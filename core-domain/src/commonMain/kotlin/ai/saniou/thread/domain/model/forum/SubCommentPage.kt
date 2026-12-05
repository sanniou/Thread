package ai.saniou.thread.domain.model.forum

/**
 * 一页楼中楼（子评论）。
 *
 * [hasMore] 由 source 用自己的分页信号回答（Tieba 是 `data.page.current_page < total_page`），
 * 调用方不得再用"条数是否等于页大小"推断——满页不是证据（最后一页也可能满），
 * 而小于页大小的页也可能还有下一页。
 *
 * @property comments 本页子评论
 * @property hasMore 服务端/适配器声明的"还有下一页"
 * @property currentPage 服务端回报的当前页（仅当它明确给出时）
 * @property totalPages 服务端回报的总页数（仅当它明确给出时）
 */
data class SubCommentPage(
    val comments: List<Comment>,
    val hasMore: Boolean,
    val currentPage: Int? = null,
    val totalPages: Int? = null,
)
