package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.feature.search.SearchRequest
import ai.saniou.thread.feature.search.SearchSourceIssueKind
import ai.saniou.thread.feature.search.SearchSourceIssue

/**
 * Routes one source to the search endpoint it really has.
 *
 * This class exists because the old adapter had a single path — the grouped
 * `ForumSearchConnector.search(ForumSearchRequest)` — and Tieba/NMB do not implement it,
 * so they advertised `supportsSearch = true` and contributed zero rows. The order below is
 * what fixes that, and it is deliberately explicit about the failure it replaces:
 *
 * 1. **Rich token page** (`connector.searchPage`): the source pages its real endpoint and
 *    returns the grouped side payload the same request already carried (Discourse, Tieba).
 * 2. **Plain token page** (`source.getSearchPage`): the source pages, topics only; the
 *    grouped payload is fetched once for the first page (NMB's local cache path).
 * 3. **Grouped first page**: the source can only answer one page. It is still returned,
 *    but with an [SearchSourceIssueKind.Unsupported] issue so the UI says so instead of
 *    silently pretending page one is everything.
 *
 * A continuation with no token endpoint fails loudly ("不支持令牌搜索翻页") rather than
 * repeating page one forever.
 */
internal class SearchSourceRouter(
    private val registry: ConnectorRegistry,
) {
    suspend fun page(
        source: Source,
        query: String,
        request: SearchRequest,
        spec: SearchSpec,
    ): Result<SourcePage> {
        val token = request.tokens[source.id]
        val connector = registry.search(source.id)
        // A local-only source (NMB) has no remote endpoint at all; saying so is the honest
        // answer, and the UI offers its 本地缓存 mode instead.
        if (!source.capabilities.search.remote) {
            return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 只有本地缓存，没有远端搜索"),
            )
        }
        // Only offer what a source can honour: if the panel carries an axis this source
        // never declared (because the filter was set for another source), returning its
        // unfiltered rows would look like a filtered result. Say so instead.
        val unhonoured = spec.filters.axesMissingFrom(source.capabilities.search)
        if (unhonoured.isNotEmpty()) {
            return Result.failure(
                UnsupportedOperationException(
                    "来源 '${source.name}' 不支持筛选：${unhonoured.joinToString("、")}",
                ),
            )
        }
        val profile = source.pagingProfile(PagingSurfaces.SEARCH)
        if (profile != null && connector != null) {
            val pageRequest = searchPageRequest(
                query = query,
                tab = request.tab,
                spec = spec,
                token = token,
                limit = profile.pageSize,
            )
            val rich = runCatching { connector.searchPage(query, spec, pageRequest).getOrThrow() }
            rich.fold(
                onSuccess = { page ->
                    return Result.success(
                        SourcePage(page = page, nextToken = page.topics.next),
                    )
                },
                onFailure = { error ->
                    if (error !is UnsupportedOperationException) return Result.failure(error)
                },
            )
            val plain = runCatching {
                source.getSearchPage(query, spec.typeFilter, pageRequest).getOrThrow()
            }
            plain.fold(
                onSuccess = { page ->
                    // A first page still carries the grouped extras (posts/users/tags)
                    // that the plain topic page does not; a continuation does not.
                    val grouped = if (token == null) {
                        groupedPage(connector, query).getOrNull()
                    } else {
                        null
                    }
                    return Result.success(
                        SourcePage(
                            page = SearchHitPage(
                                topics = page,
                                posts = grouped?.posts.orEmpty(),
                                users = grouped?.users.orEmpty(),
                                channels = grouped?.categories.orEmpty(),
                                tags = grouped?.tags.orEmpty(),
                            ),
                            nextToken = page.next,
                        ),
                    )
                },
                onFailure = { error ->
                    if (error !is UnsupportedOperationException) return Result.failure(error)
                },
            )
        }

        if (token != null) {
            return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 不支持令牌搜索翻页"),
            )
        }
        val connectorOrFail = connector ?: return Result.failure(
            UnsupportedOperationException("来源 '${source.name}' 没有搜索接口"),
        )
        val grouped = groupedPage(connectorOrFail, query).getOrElse { return Result.failure(it) }
        return Result.success(
            SourcePage(
                page = SearchHitPage(
                    topics = Page(items = grouped.topics, next = null),
                    posts = grouped.posts,
                    users = grouped.users,
                    channels = grouped.categories,
                    tags = grouped.tags,
                ),
                nextToken = null,
                issue = SearchSourceIssue(
                    sourceId = source.id,
                    sourceName = source.name,
                    kind = SearchSourceIssueKind.Unsupported,
                    message = "该来源未接入令牌搜索，仅显示第一页",
                ),
            ),
        )
    }

    /**
     * One page of a source's **own** cache.
     *
     * Only a source that declares `local` and does *not* declare `remote` is routed here:
     * for such a source the cache table is the whole product (NMB), and its adapter can page
     * it with a real total. A source that also has a remote endpoint is never asked this way,
     * because its `searchPage` would silently hit the network and a 本地缓存 label would then
     * be a lie — those scopes go through [GlobalSearchRepository] instead.
     */
    suspend fun localPage(
        source: Source,
        query: String,
        request: SearchRequest,
        spec: SearchSpec,
    ): Result<SourcePage> {
        val capabilities = source.capabilities.search
        if (!capabilities.local || capabilities.remote) {
            return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 没有独立的本地检索"),
            )
        }
        val connector = registry.search(source.id)
            ?: return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 没有搜索接口"),
            )
        val profile = source.pagingProfile(PagingSurfaces.SEARCH)
            ?: return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 未接入搜索分页"),
            )
        val pageRequest = searchPageRequest(
            query = query,
            tab = request.tab,
            spec = spec.copy(mode = ai.saniou.thread.domain.model.search.SearchMode.Local),
            token = request.tokens[source.id],
            limit = profile.pageSize,
        )
        return connector.searchPage(
            query,
            spec.copy(mode = ai.saniou.thread.domain.model.search.SearchMode.Local),
            pageRequest,
        ).map { page ->
            SourcePage(page = page, nextToken = page.topics.next, isLocal = true)
        }
    }

    private suspend fun groupedPage(
        connector: ForumSearchConnector,
        query: String,
    ): Result<ForumSearchResult> = runCatching {
        connector.search(ForumSearchRequest(query, page = 1)).getOrThrow()
    }
}

/**
 * One source's contribution to a page.
 *
 * [nextToken] is null for an exhausted source, so the caller can build the continuation
 * map from exactly the sources that have more — a source missing from it is finished.
 */
internal data class SourcePage(
    val page: SearchHitPage,
    val nextToken: PageToken?,
    val isLocal: Boolean = false,
    val issue: SearchSourceIssue? = null,
)

/**
 * Filter axes that are set but not declared by the source.
 *
 * The panel only draws declared axes, so this is not a normal path: it fires when a filter
 * was set for one source and the reader then switches the scope. Returning rows anyway would
 * silently drop the filter, which is worse than naming it.
 */
internal fun SearchFilters.axesMissingFrom(capabilities: SearchCapabilities): List<String> {
    val missing = mutableListOf<String>()
    if (!author.isNullOrBlank() && !capabilities.authorFilter) missing += "作者"
    if (!categorySlug.isNullOrBlank() && !capabilities.categoryFilter) missing += "分类"
    if (tags.isNotEmpty() && !capabilities.tagFilter) missing += "标签"
    if (!status.isNullOrBlank() && !capabilities.statusFilter) missing += "状态"
    if ((!afterDate.isNullOrBlank() || !beforeDate.isNullOrBlank()) && !capabilities.dateRange) {
        missing += "日期"
    }
    if (inTitle && !capabilities.titleOnly) missing += "仅标题"
    if (!channelName.isNullOrBlank() && !capabilities.channelScope) missing += "板块范围"
    return missing
}
