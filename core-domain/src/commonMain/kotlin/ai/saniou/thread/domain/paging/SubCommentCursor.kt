package ai.saniou.thread.domain.paging

import ai.saniou.thread.domain.model.forum.SubCommentPage

/**
 * 楼中楼（子评论）的游标编解码。
 *
 * `SubCommentConnector.getSubComments(topicId, commentId, page)` 接受的是 **native 页码**
 * （Tieba `pbFloor` 的 `pn`，参考客户端首页传 1），页码基准属于连接器。v2 页面因此不保存
 * 页码、也不做 `page + 1`：它只把本类返回的游标原样传回来。
 *
 * 下一页页码优先用服务端回报的 `current_page`（Tieba `data.page.current_page`）；
 * 服务端没给时才退回"本次请求的页码"。`hasMore` 由连接器声明
 * （`current_page < total_page`），这里不推断，也不因为"满页"就造一个游标。
 *
 * 放在 domain 而不是 data：它只做字符串 <-> 页码的映射，没有 IO 依赖，UI 层直接使用，
 * 不必把 `core-data` 拉进表现层。
 */
object SubCommentCursor {

    private const val PREFIX = "subcomment:page:"

    /** 连接器首页的 native 页码（Tieba `pbFloor` 为 1）。 */
    const val FIRST_PAGE: Int = 1

    /** 把 native 页码编码成不透明游标。 */
    fun encode(page: Int): String = "$PREFIX$page"

    /**
     * 解码游标。
     *
     * 空游标表示从头开始；形状不合法时同样从首页开始，而不是抛错让整条楼中楼加载失败——
     * 游标只决定"从哪继续"，重启一次是安全的。
     */
    fun decode(cursor: String?): Int {
        if (cursor.isNullOrBlank()) return FIRST_PAGE
        val page = cursor.removePrefix(PREFIX).toIntOrNull()
        return page?.takeIf { it >= FIRST_PAGE } ?: FIRST_PAGE
    }

    /** 下一页游标；[SubCommentPage.hasMore] 为 false 时返回 null（不伪造）。 */
    fun next(requestedPage: Int, page: SubCommentPage): String? {
        if (!page.hasMore) return null
        val current = page.currentPage?.takeIf { it >= FIRST_PAGE } ?: requestedPage
        return encode(current + 1)
    }
}
