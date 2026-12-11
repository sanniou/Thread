@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.feature.search.SearchPageData
import ai.saniou.thread.feature.search.SearchRequest
import ai.saniou.thread.feature.search.SearchSourceIssueKind
import ai.saniou.thread.feature.search.SearchSourceIssue

/**
 * `search.local` — the cache half of the Search port.
 *
 * Two different things answer to the name 本地缓存, and they are not interchangeable:
 *
 * 1. A source whose whole product *is* its cache (NMB) pages through its own adapter, which
 *    has a real total and a real cursor. That is [pageOwnCache].
 * 2. Every other source shares one global cache, read through [GlobalSearchRepository]. That
 *    repository cannot page — it returns the newest N per type — so a local search through
 *    it honestly offers no continuation.
 *
 * Rows are labelled 本地缓存 by [toLocalTopic]/[toLocalPost]; nothing here is presented as a
 * server result.
 */
internal class SearchLocalSource(
    private val globalSearch: GlobalSearchRepository?,
    private val router: SearchSourceRouter,
    private val localOnlySource: (String?) -> Source?,
    private val nowMs: () -> Long,
    /**
     * The source's own declarations, so a cached row prints the same dialect as a live one
     * (A岛/NMB hides the 无名氏/无标题 sentinels and paints no avatar disc).
     */
    private val capabilitiesOf: (String) -> SourceCapabilities = { SourceCapabilities.Default },
) {
    private val mapper = SearchResultMapper(nowMs)

    suspend fun search(query: String, request: SearchRequest): Result<SearchPageData> {
        localOnlySource(request.sourceId)?.let { source ->
            return pageOwnCache(source, query, request)
        }
        return pageSharedCache(query, request)
    }

    /** NMB: the cache table is the product, so its adapter can page with a real total. */
    private suspend fun pageOwnCache(
        source: Source,
        query: String,
        request: SearchRequest,
    ): Result<SearchPageData> {
        val spec = SearchSpec(
            typeFilter = request.tab.typeFilterOf(),
            sort = SearchSort.Relevance,
            filters = request.filters,
            mode = SearchMode.Local,
        )
        val page = router.localPage(source, query, request, spec).getOrElse { error ->
            return Result.success(SearchPageData(issues = listOf(error.toIssue(source))))
        }
        return Result.success(listOf(source to Result.success(page)).mergeHits(mapper))
    }

    /**
     * Every source with a remote endpoint shares one cache table.
     *
     * The cache is not per-source, so this is a single read and not a fan-out; a scoped
     * search filters the rows itself, because otherwise selecting 贴吧 and switching to
     * 本地缓存 would show A岛 hits under a 贴吧 chip. Type filters come from the tab, so
     * 主题/回复 page independently instead of sharing one merged cursor.
     */
    private suspend fun pageSharedCache(
        query: String,
        request: SearchRequest,
    ): Result<SearchPageData> {
        val repository = globalSearch ?: return Result.success(
            SearchPageData(
                issues = listOf(
                    SearchSourceIssue(
                        sourceId = LOCAL_SCOPE_ID,
                        sourceName = "本地缓存",
                        kind = SearchSourceIssueKind.Unsupported,
                        message = "本地检索未接入",
                    ),
                ),
            ),
        )
        val types = request.tab.localTypes()
        if (types.isEmpty()) return Result.success(SearchPageData())
        val response: GlobalSearchResponse = repository.search(
            query = query,
            types = types,
            // Ask for the repository's maximum: a scoped search filters the other sources'
            // rows out locally, so reading only one page worth would under-fill the pane.
            limitPerType = LOCAL_FETCH_PER_TYPE,
        )
        val scoped = request.sourceId?.let { scope ->
            response.results.filter { it.sourceId == scope }
        } ?: response.results
        return Result.success(
            SearchPageData(
                topics = scoped
                    .filter { it.type == GlobalSearchType.TOPIC }
                    .take(LOCAL_PAGE_SIZE)
                    .map { it.toLocalTopic(nowMs(), capabilitiesOf(it.sourceId)) },
                posts = scoped
                    .filter { it.type == GlobalSearchType.COMMENT }
                    .take(LOCAL_PAGE_SIZE)
                    .map { it.toLocalPost(nowMs(), capabilitiesOf(it.sourceId)) },
                // The cache has no paging contract: the repository returns the newest N per
                // type, so there is honestly no continuation to offer.
                tokens = emptyMap(),
                hasMore = false,
            ),
        )
    }

    private fun Throwable.toIssue(source: Source): SearchSourceIssue = SearchSourceIssue(
        sourceId = source.id,
        sourceName = source.name,
        kind = if (this is UnsupportedOperationException) {
            SearchSourceIssueKind.Unsupported
        } else {
            SearchSourceIssueKind.Failed
        },
        message = message ?: "本地检索失败",
    )

    companion object {
        const val LOCAL_PAGE_SIZE = 30

        /**
         * Per-type read size for a shared-cache search. Matches
         * `GlobalSearchRepositoryImpl.MAX_LIMIT_PER_TYPE`; the repository rejects more, and
         * the extra rows are what make a source-scoped local page still look full.
         */
        const val LOCAL_FETCH_PER_TYPE = 50L

        /** Scope id used when the whole cache is the scope, not one source. */
        const val LOCAL_SCOPE_ID = "local"
    }
}
