package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.tieba.model.SearchForumBean
import ai.saniou.thread.data.source.tieba.model.SearchThreadBean
import ai.saniou.thread.data.source.tieba.model.SearchUserBean
import ai.saniou.thread.data.source.tieba.remote.AppHybridTiebaApi
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * Tieba 的令牌化搜索适配器（`Source.getSearchPage` 与富搜索页
 * `ForumSearchConnector.searchPage` 的实现体）。
 *
 * 端点证据：`AppHybridTiebaApi.searchThread`（`GET mo/q/search/thread`，`pn` 一基、
 * `rn` 显式页大小、`st` 排序、`tt` 过滤、`fname` 吧内搜索），返回
 * `SearchThreadBean.data.{has_more, current_page, post_list}`。
 *
 * 三条硬规则：
 * 1. `data.has_more` 是唯一的“还有下一页”信号——满页不是证据（最后一页也可能满）。
 * 2. 用户/吧命中来自 `searchUser`/`searchForum`，两者都是单页端点，只在第一页附带，
 *    不参与翻页；第二页请求不会重复请求它们。
 * 3. 排序/过滤只发声明过的值：`SearchSort.Latest` → `st=1`、`Relevance` → `st=2`、
 *    `Oldest` → `st=0`；`Likes`/`Views` 不在 Tieba 能力声明里，到这里是程序错误。
 */
internal class TiebaSearchAdapter(
    private val api: AppHybridTiebaApi,
    private val miniApi: MiniTiebaApi,
    private val pagingFamily: PagingFamily,
) {
    /**
     * 一页搜索结果。
     *
     * [spec] 参与令牌指纹：换了排序/过滤/类型后旧令牌必须过期，不能把“相关度第 2 页”
     * 当成“最新第 2 页”的续页。
     */
    suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): SearchHitPage {
        require(query.isNotBlank()) { "Search query must not be blank" }
        val tokens = pageTokens(query, spec, request)
        val page = tokens.nativePageOf(request)
        val response = api.searchThread(
            keyword = query,
            page = page,
            sort = spec.sort.tiebaSortCode(),
            filter = spec.typeFilter.tiebaFilterCode(),
            pageSize = tokens.pageSize,
            forumName = spec.filters.channelName?.takeIf(String::isNotBlank),
            referer = hybridSearchReferer(query),
        )
        response.ensureOk()
        val topics = response.data.postList.map { it.toTopic() }
        val hasMore = response.data.hasMore == 1
        val topicsPage = tokens.page(topics, page, hasMore)
        // 单页端点只在首页附带：第二页重复请求会把同一批用户/吧当成新结果。
        val isFirstPage = page == tokens.firstNativePage
        return SearchHitPage(
            topics = topicsPage,
            users = if (isFirstPage) searchUsers(query) else emptyList(),
            channels = if (isFirstPage) searchChannels(query) else emptyList(),
        )
    }

    /** 评论搜索走同一个端点，`tt=2`（主题 + 回复）。 */
    suspend fun searchCommentsPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Page<ai.saniou.thread.domain.model.forum.Comment> {
        require(query.isNotBlank()) { "Search query must not be blank" }
        val tokens = pageTokens(query, spec, request)
        val page = tokens.nativePageOf(request)
        val response = api.searchThread(
            keyword = query,
            page = page,
            sort = spec.sort.tiebaSortCode(),
            filter = TiebaSearchConnector.FILTER_ALL,
            pageSize = tokens.pageSize,
            forumName = spec.filters.channelName?.takeIf(String::isNotBlank),
            referer = hybridSearchReferer(query),
        )
        response.ensureOk()
        val comments = response.data.postList.map { it.toComment() }
        return tokens.page(comments, page, response.data.hasMore == 1)
    }

    /** 用户命中（单页端点）；失败不拖垮主题结果，调用方按空列表处理。 */
    suspend fun searchUsers(query: String): List<Author> = runCatching {
        val response = api.searchUser(keyword = query, referer = hybridSearchReferer(query))
        response.ensureOk()
        val exact = response.data?.exactMatch?.toAuthor()
        val fuzzy = response.data?.fuzzyMatch.orEmpty().mapNotNull { it.toAuthor() }
        buildList {
            exact?.let(::add)
            addAll(fuzzy.filterNot { it.id == exact?.id })
        }
    }.getOrDefault(emptyList())

    /** 吧命中（单页端点）；同上。 */
    suspend fun searchChannels(query: String): List<Channel> = runCatching {
        val response = api.searchForum(keyword = query, referer = hybridSearchReferer(query))
        response.ensureOk()
        val exact = response.data?.exactMatch?.toChannel()
        val fuzzy = response.data?.fuzzyMatch.orEmpty().mapNotNull { it.toChannel() }
        buildList {
            exact?.let(::add)
            addAll(fuzzy.filterNot { it.id == exact?.id })
        }
    }.getOrDefault(emptyList())

    /**
     * 吧内搜索（`MiniTiebaApi.searchPost`，`c/s/searchpost`）。
     *
     * 与全站搜索不同，这个端点给出 `total_count` / `total_page`，所以可以声明页数。
     */
    suspend fun searchChannelPage(
        channelId: String,
        channelName: String,
        query: String,
        request: PageRequest,
    ): Page<Topic> {
        val tokens = NumberedPageTokens(
            pagingFamily,
            PagingSurfaces.SEARCH,
            pagingQueryFingerprint(
                request,
                "keyword" to query,
                "channel" to channelId,
                "scope" to "in-channel",
            ),
        )
        val page = tokens.nativePageOf(request)
        val forumKw = channelName.ifBlank { channelId }
        val response = miniApi.searchPost(
            keyword = query,
            forumName = forumKw,
            page = page,
            pageSize = tokens.pageSize,
            only_thread = 0,
            sortMode = TiebaSearchConnector.SORT_RELEVANCE,
        )
        response.ensureOk()
        val topics = response.postList.orEmpty()
            .map { it.toTopic(channelId = channelId, channelName = forumKw) }
        val paging = response.page
        val totalPages = paging?.totalPage?.toIntOrNull()
        val hasMore = when {
            totalPages != null && totalPages > 0 -> page < totalPages
            paging?.hasMore != null -> paging.hasMore == "1"
            else -> topics.size >= tokens.pageSize
        }
        return tokens.page(
            items = topics,
            nativePage = page,
            hasMore = hasMore,
            totalItems = paging?.totalCount?.toLongOrNull(),
            totalPages = totalPages?.takeIf { it > 0 }?.toLong(),
        )
    }

    private fun pageTokens(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): NumberedPageTokens = NumberedPageTokens(
        pagingFamily,
        PagingSurfaces.SEARCH,
        pagingQueryFingerprint(
            request,
            "keyword" to query,
            "sort" to spec.sort.name,
            "type" to spec.typeFilter?.value,
            "filters" to spec.filters.fingerprint(),
        ),
    )
}

/** `SearchSort` → Tieba `st`。参考 `SearchThreadOrder { NEW(1), OLD(0), RELEVANT(2) }`。 */
internal fun SearchSort.tiebaSortCode(): Int = when (this) {
    SearchSort.Relevance -> 2
    SearchSort.Latest -> 1
    SearchSort.Oldest -> 0
    SearchSort.Likes, SearchSort.Views -> throw UnsupportedOperationException(
        "贴吧搜索不支持按 $label 排序",
    )
}

/** `SearchTypeFilter` → Tieba `tt`（1 只看主题 / 2 主题 + 回复）。 */
internal fun SearchTypeFilter?.tiebaFilterCode(): Int = when (this) {
    null, SearchTypeFilter.TOPIC -> TiebaSearchConnector.FILTER_ONLY_THREAD
    SearchTypeFilter.POST -> TiebaSearchConnector.FILTER_ALL
    SearchTypeFilter.USER, SearchTypeFilter.CATEGORY, SearchTypeFilter.TAG ->
        throw UnsupportedOperationException("贴吧搜索不支持按 ${this.value} 过滤")
}

/** 断言用：命中列表为空的响应（用于测试判定“零行”是真空还是缺陷）。 */
internal fun SearchThreadBean.hasRows(): Boolean = data.postList.isNotEmpty()

internal fun SearchUserBean.hasRows(): Boolean =
    data?.exactMatch != null || !data?.fuzzyMatch.isNullOrEmpty()

internal fun SearchForumBean.hasRows(): Boolean =
    data?.exactMatch != null || !data?.fuzzyMatch.isNullOrEmpty()
