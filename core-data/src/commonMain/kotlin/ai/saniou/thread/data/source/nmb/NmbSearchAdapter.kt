package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * NMB 的“搜索”适配器：**本机缓存检索，不是远端搜索**。
 *
 * 参考客户端证据：`lightdao` 与 NMB 官方 App 都没有帖子/回复搜索接口
 * （`NmbXdApi` 只有 getForumList/showf/timeline/thread/po/ref/feed）。参考客户端里
 * 唯一像搜索的东西是 `lib/utils/google_cse_api.dart` 的 Google 自定义搜索——那是第三方
 * 网页搜索，不是 A 岛的服务端能力。所以本适配器只查本地 SQLite：
 * `topicQueries.searchTopics` / `commentQueries.searchComments`，两者都是
 * `LIKE '%query%'` + `LIMIT/OFFSET`。
 *
 * 诚实性约束：`SearchHitPage` 的行来自缓存，UI 必须标注 本地缓存；适配器不把它包装成
 * 服务端结果，也不伪造总数以外的元数据（`countSearchTopics` 是本地命中条数）。
 */
internal class NmbSearchAdapter(
    private val db: Database,
    private val pagingFamily: PagingFamily,
) {
    /**
     * 一页本地命中，按 [SearchSpec.typeFilter] 选主题或回复。
     *
     * 主题与回复是两张表（`Topic` / `Comment`），所以“一页”只能属于其中一种；`All`
     * 由调用方（v2 适配器）分别取一页再合并，令牌指纹里的 `kind` 保证两边的游标不串。
     */
    fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): SearchHitPage = when (spec.typeFilter) {
        SearchTypeFilter.POST -> {
            val page = searchCommentsPage(query, spec, request)
            SearchHitPage(
                topics = Page(
                    items = emptyList(),
                    next = page.next,
                    previous = page.previous,
                    totalItems = page.totalItems,
                ),
                posts = page.items,
            )
        }
        SearchTypeFilter.USER, SearchTypeFilter.CATEGORY, SearchTypeFilter.TAG ->
            throw UnsupportedOperationException("NMB 本地缓存没有用户/板块/标签检索")
        // null / TOPIC：缓存里只有主题是可分页的“搜索结果”。
        null, SearchTypeFilter.TOPIC -> searchTopicsPage(query, spec, request)
    }

    /** 一页本地主题命中。 */
    fun searchTopicsPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): SearchHitPage {
        val tokens = pageTokens(query, spec, request, "topic")
        val nativePage = tokens.nativePageOf(request)
        val limit = tokens.pageSize.toLong()
        val offset = (nativePage - tokens.firstNativePage).toLong() * limit
        val rows = db.topicQueries.searchTopics(query, limit, offset).executeAsList()
        val total = db.topicQueries.countSearchTopics(query).executeAsOne()
        val topics = rows.map { entity ->
            entity.toDomain(db.commentQueries, db.imageQueries)
        }
        return SearchHitPage(
            topics = tokens.page(
                items = topics,
                nativePage = nativePage,
                // 本地命中数已知：只有真的还有剩余行时才给 next，不靠“满页”猜测。
                hasMore = offset + rows.size < total,
                totalItems = total,
            ),
        )
    }

    /** 一页本地回复命中。 */
    fun searchCommentsPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Page<Comment> {
        val tokens = pageTokens(query, spec, request, "comment")
        val nativePage = tokens.nativePageOf(request)
        val limit = tokens.pageSize.toLong()
        val offset = (nativePage - tokens.firstNativePage).toLong() * limit
        val rows = db.commentQueries.searchComments(query, limit, offset).executeAsList()
        val total = db.commentQueries.countSearchComments(query).executeAsOne()
        val comments = rows.map { it.toDomain(db.imageQueries, db.commentQueries) }
        return tokens.page(
            items = comments,
            nativePage = nativePage,
            hasMore = offset + rows.size < total,
            totalItems = total,
        )
    }

    /**
     * 令牌指纹按 kind 分开：主题页的令牌不能被当成回复页的续页。
     * `spec` 也参与指纹（本地模式只有一种排序，但保留位保证以后加排序时旧令牌失效）。
     */
    private fun pageTokens(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
        kind: String,
    ): NumberedPageTokens = NumberedPageTokens(
        pagingFamily,
        PagingSurfaces.SEARCH,
        pagingQueryFingerprint(
            request,
            "keyword" to query,
            "kind" to kind,
            "sort" to spec.sort.name,
        ),
    )
}
