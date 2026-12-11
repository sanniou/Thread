package ai.saniou.thread.domain.paging

import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.search.SearchSpec

/**
 * 本机 keyset 表面的「一页请求」构造器：UI 与仓库/适配器共用的唯一入口。
 *
 * 令牌绑定的查询指纹只能由这里产生。页面（composeApp 的 library / inbox / search）
 * 手写一个字符串是最容易被改坏的写法：仓库用 [LocalPagingQueries] 复核，UI 用
 * 自己的字面量，两边永远对不上，首页就变成 `StalePageToken`。
 *
 * 页大小也放在这里：surface 的页大小是令牌契约的一部分，请求与校验必须一致。
 */
object LocalPageRequests {

    /** 书架（历史 / 稍后读）每页行数。 */
    const val LIBRARY_PAGE_SIZE: Int = 30

    /** 消息每页行数。 */
    const val INBOX_PAGE_SIZE: Int = 40

    /** 搜索每页行数。 */
    const val SEARCH_PAGE_SIZE: Int = 20

    /** 历史：类型 chip 是唯一的过滤条件；`null` 表示全部。 */
    fun history(
        typeFilter: String?,
        anchor: PageAnchor = PageAnchor.Start,
        limit: Int = LIBRARY_PAGE_SIZE,
    ): PageRequest = PageRequest(
        anchor = anchor,
        limit = limit,
        queryFingerprint = LocalPagingQueries.history(typeFilter),
    )

    /** 稍后读：没有过滤条件，指纹只绑定 surface。 */
    fun readLater(
        anchor: PageAnchor = PageAnchor.Start,
        limit: Int = LIBRARY_PAGE_SIZE,
    ): PageRequest = PageRequest(
        anchor = anchor,
        limit = limit,
        queryFingerprint = LocalPagingQueries.readLater(),
    )

    /** 消息：四个筛选 chip 映射出的仓库过滤条件。 */
    fun inbox(
        filter: InboxFilter,
        anchor: PageAnchor = PageAnchor.Start,
        limit: Int = INBOX_PAGE_SIZE,
    ): PageRequest = PageRequest(
        anchor = anchor,
        limit = limit,
        queryFingerprint = LocalPagingQueries.inbox(filter),
    )

    /**
     * 搜索：关键词 + 标签页的查询规格。
     *
     * 搜索适配器把调用方指纹折进令牌，不逐字比较；这里仍给出一个规范串，
     * 使同一组 `(query, spec)` 在整条翻页路径上得到同一个令牌绑定。
     */
    fun search(
        query: String,
        spec: SearchSpec,
        anchor: PageAnchor = PageAnchor.Start,
        limit: Int = SEARCH_PAGE_SIZE,
    ): PageRequest = PageRequest(
        anchor = anchor,
        limit = limit,
        queryFingerprint = pagingQueryFingerprint(
            "query" to query,
            "type" to spec.typeFilter?.value,
            "sort" to spec.sort.name,
            "mode" to spec.mode.name,
            "filters" to spec.filters.fingerprint(),
        ),
    )
}
