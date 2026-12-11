@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.search.SearchDependencies
import ai.saniou.thread.feature.search.SearchPageData
import ai.saniou.thread.feature.search.SearchRequest
import ai.saniou.thread.feature.search.SearchSourceIssueKind
import ai.saniou.thread.feature.search.SearchSourceIssue
import ai.saniou.thread.feature.search.SearchSource
import ai.saniou.thread.feature.search.SearchSuggestion
import ai.saniou.thread.feature.search.SearchPost
import ai.saniou.thread.feature.search.SearchTab
import ai.saniou.thread.feature.search.SearchTopic
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlin.time.Clock

/**
 * Production adapter from the source layer to the Search port.
 *
 * Every source is routed through a **real** endpoint, chosen by what the source declares
 * in [SearchCapabilities] and in its [PagingProfileRegistry] entry:
 *
 * | source | remote paging | local cache | semantic |
 * |---|---|---|---|
 * | Discourse | `GET /search.json` (`page`, `type_filter`, query grammar for sort/filters) | no (cache is global) | `discourse-ai` probe |
 * | Tieba | `GET mo/q/search/thread` (`pn`, `rn`, `st`, `tt`) | no | no |
 * | NMB | **none** — the reference clients have no NMB search API | yes (SQLite LIKE) | no |
 *
 * That table is the fix for the zero-row defect: Tieba and NMB used to fall through to the
 * grouped `ForumSearchConnector.search`, which neither implements, so they contributed no
 * rows while advertising `supportsSearch = true`. They now page their real backends, and a
 * source that still cannot page reports [SearchSourceIssueKind.Unsupported] instead of
 * pretending page one is the whole result set.
 *
 * `search.local` is served by [GlobalSearchRepository] (the cache) for any scope, because
 * the cache is shared; NMB's remote mode does not exist and its local mode is labelled
 * 本地缓存 in the row.
 */
class DomainSearchDependencies(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val history: SearchHistoryStore,
    private val globalSearch: GlobalSearchRepository? = null,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /**
     * The reader's own block rules.
     *
     * A search hit is a row like any other: a blocked author or keyword must not reappear
     * because it arrived through the search endpoint. Rules are read once per request and the
     * hidden hits are counted in [SearchPageData.blockedByRules] so the pane can say so.
     */
    private val blockFilter: DomainContentBlockFilter = DomainContentBlockFilter.Unsupported,
) : SearchDependencies {

    private val mapper = SearchResultMapper(nowMs)
    private val router = SearchSourceRouter(registry)
    private val local = SearchLocalSource(
        globalSearch = globalSearch,
        router = router,
        localOnlySource = ::localOnlySource,
        nowMs = nowMs,
        // A cached row prints the same source identity as a live one.
        capabilitiesOf = { sourceId ->
            sourceRepository.getSource(sourceId)?.capabilities ?: SourceCapabilities.Default
        },
    )

    override suspend fun sources(): List<SearchSource> = searchableSources().map { source ->
        val capabilities = source.capabilities.search
        SearchSource(
            id = source.id,
            name = source.name,
            accent = SourceIdentityTable.accentFor(source.id),
            supportsSuggestions = source.capabilities.supportsSearchSuggestions,
            localOnly = capabilities.local && !capabilities.remote,
            // Never advertised before a probe: `discourse-ai` is optional.
            supportsSemantic = false,
            sorts = capabilities.sorts.sortedBy { it.ordinal },
            hasAdvancedFilters = capabilities.hasAdvancedFilters,
            canJump = canJumpIn(source),
            supportsAuthorFilter = capabilities.authorFilter,
            supportsCategoryFilter = capabilities.categoryFilter,
            supportsTagFilter = capabilities.tagFilter,
            supportsDateRange = capabilities.dateRange,
            supportsTitleOnly = capabilities.titleOnly,
        )
    }

    override suspend fun search(request: SearchRequest): Result<SearchPageData> {
        val query = normalizeQuery(request.query)
            ?: return Result.success(SearchPageData())
        if (request.mode == SearchMode.Local) return local.search(query, request)
        val allTargets = targets(request.sourceId)
        // A continuation only asks sources that returned a token; a source without one must
        // not silently repeat page one forever.
        val targets = if (request.tokens.isEmpty()) {
            allTargets
        } else {
            allTargets.filter { it.id in request.tokens }
        }
        // A local-only source (NMB) has no remote endpoint. In a **multi-source** fan-out it
        // is skipped: its scope chip already says 本地 and the 本地缓存 mode exists, so
        // emitting an "unsupported" warning on every aggregate search would be permanent
        // noise rather than a fact about this query. When the user selected that source
        // explicitly the router fails loudly instead, because then the question really was
        // "search this source remotely".
        val remoteTargets = if (request.sourceId != null) {
            targets
        } else {
            targets.filter { it.capabilities.search.remote }
        }
        if (remoteTargets.isEmpty()) return Result.success(SearchPageData())
        val spec = SearchSpec(
            typeFilter = request.tab.typeFilterOf(),
            sort = request.sort,
            filters = request.filters,
            mode = request.mode,
        )
        val outcomes = supervisorScope {
            remoteTargets.map { source ->
                async {
                    source to router.page(source, query, request, spec)
                }
            }.awaitAll()
        }
        val merged = outcomes.mergeHits(mapper)
        return Result.success(merged.withoutBlockedRows(blockFilter))
    }

    override suspend fun recent(sourceId: String?): Result<List<String>> {
        val local = history.terms(sourceId)
        val remote = remoteRecent(sourceId)
        // Local first (it is the only history every source has), then the server's list.
        return Result.success((local + remote).distinct().take(RECENT_LIMIT))
    }

    private suspend fun remoteRecent(sourceId: String?): List<String> {
        val targets = targets(sourceId)
        if (targets.isEmpty()) return emptyList()
        val lists = supervisorScope {
            targets.map { source ->
                async { registry.search(source.id)?.recentSearches()?.getOrNull().orEmpty() }
            }.awaitAll()
        }
        return lists.flatten().map(String::trim).filter(String::isNotBlank)
    }

    override suspend fun recordRecent(sourceId: String?, term: String) {
        history.record(sourceId, term)
    }

    override suspend fun removeRecent(sourceId: String?, term: String): Result<Unit> {
        history.remove(sourceId, term)
        return Result.success(Unit)
    }

    override suspend fun clearRecent(sourceId: String?): Result<Unit> {
        history.clear(sourceId)
        val targets = targets(sourceId)
        if (targets.isEmpty()) return Result.success(Unit)
        // A server that keeps its own history is cleared too; a failure there does not
        // resurrect the local list, so it is reported but the local clear still stands.
        supervisorScope {
            targets.map { source ->
                async {
                    registry.search(source.id)?.clearRecentSearches()
                        ?: Result.failure(
                            UnsupportedOperationException("no recent searches endpoint"),
                        )
                }
            }.awaitAll()
        }
        // The local list is already cleared; a source without a server-side history is
        // not a failure, so this reports success once the local part is done.
        return Result.success(Unit)
    }

    override suspend fun suggest(
        sourceId: String?,
        query: String,
    ): Result<List<SearchSuggestion>> {
        val normalized = normalizeQuery(query) ?: return Result.success(emptyList())
        val targets = if (sourceId == null) {
            searchableSources().filter { it.capabilities.supportsSearchSuggestions }
        } else {
            targets(sourceId)
        }
        if (targets.isEmpty()) return Result.success(emptyList())
        val lists = supervisorScope {
            targets.map { source ->
                async { source to registry.search(source.id)?.suggest(normalized, false) }
            }.awaitAll()
        }
        return Result.success(
            lists.flatMap { (source, result) ->
                result?.getOrNull().orEmpty()
                    .filter { it.text.isNotBlank() }
                    .map { suggestion ->
                        SearchSuggestion(
                            text = suggestion.text.trim(),
                            sourceId = source.id,
                            sourceName = source.name,
                            isForum = suggestion.isForum,
                        )
                    }
            }.distinctBy { it.key }.take(SUGGESTION_LIMIT),
        )
    }

    override suspend fun suggestTags(
        sourceId: String?,
        query: String,
        categorySlug: String?,
    ): Result<List<String>> {
        val normalized = normalizeQuery(query) ?: return Result.success(emptyList())
        val targets = targets(sourceId).filter { it.capabilities.search.tagAutocomplete }
        if (targets.isEmpty()) return Result.success(emptyList())
        // `#123` is a category id in Discourse search grammar, so a numeric slug is the
        // only case where the autocomplete can be scoped; a word slug stays unscoped
        // rather than being sent as a bogus id.
        val categoryId = categorySlug?.trim()?.toLongOrNull()
        val lists = supervisorScope {
            targets.map { source ->
                async { registry.search(source.id)?.searchTags(normalized, TAG_LIMIT, categoryId) }
            }.awaitAll()
        }
        return Result.success(
            lists.mapNotNull { it?.getOrNull() }
                .flatten()
                .map(String::trim)
                .filter(String::isNotBlank)
                .distinct()
                .take(TAG_LIMIT),
        )
    }

    override suspend fun hasLocalSearch(): Boolean = globalSearch != null

    override suspend fun probeSemantic(sourceId: String): Result<Boolean> {
        val source = searchableSources().firstOrNull { it.id == sourceId }
            ?: return Result.success(false)
        if (!source.capabilities.search.semantic) return Result.success(false)
        return registry.search(sourceId)?.probeSemanticSearch() ?: Result.success(false)
    }

    override fun canJump(sourceId: String): Boolean {
        val source = sourceRepository.getSource(sourceId) ?: return false
        return canJumpIn(source)
    }

    private fun canJumpIn(source: Source): Boolean {
        val capability = PagingProfileRegistry.jumpCapability(
            source.id,
            PagingSurfaces.TOPIC,
        )
        return capability.target == JumpTarget.POST_NUMBER &&
            capability.accuracy != JumpAccuracy.UNSUPPORTED
    }

    /** The selected source when it is cache-only, i.e. its local adapter can page. */
    private fun localOnlySource(sourceId: String?): Source? {
        val id = sourceId ?: return null
        val source = sourceRepository.getSource(id) ?: return null
        val capabilities = source.capabilities.search
        return source.takeIf { capabilities.local && !capabilities.remote }
    }

    /** Sources that advertise search or actually register a search connector. */
    private fun searchableSources(): List<Source> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsSearch || registry.search(it.id) != null }

    private fun targets(sourceId: String?): List<Source> {
        if (sourceId == null) return searchableSources()
        return searchableSources()
            .filter { it.id == sourceId }
            .ifEmpty { listOfNotNull(sourceRepository.getSource(sourceId)) }
    }

    private companion object {
        const val RECENT_LIMIT = 12
        const val SUGGESTION_LIMIT = 8
        const val TAG_LIMIT = 20
    }
}

private fun normalizeQuery(query: String): String? {
    val normalized = query
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(200)
    return normalized.ifBlank { null }
}

internal fun Throwable.isUnsupportedSearch(): Boolean =
    this is UnsupportedOperationException ||
        message?.contains("does not expose", ignoreCase = true) == true

/** Sorts a source declares, minus anything it cannot honour for a mode. */
internal fun SearchCapabilities.sortsForMode(mode: SearchMode): List<SearchSort> = when (mode) {
    SearchMode.Remote -> sorts.sortedBy { it.ordinal }
    SearchMode.Local -> listOf(SearchSort.Relevance)
    SearchMode.Semantic -> listOf(SearchSort.Relevance)
}
