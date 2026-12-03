package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.dialect.toDomainFeedFilter
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production adapter from the domain feed/search connectors to the feed port.
 *
 * Routing:
 * - A **keyword** query uses the source's [ForumSearchConnector] (`searchTopics`
 *   is Paging-3 based, so the one-shot `search(ForumSearchRequest)` endpoint is
 *   used instead) and maps the returned topics into feed rows. The feed filter
 *   and sort do not apply in search mode: the search endpoint has no such
 *   parameters. The server's relevance order is preserved for one source; with
 *   several sources the per-source hits are concatenated in catalog order and
 *   deduped by `"<sourceId>:<topicId>"`. A source without a search connector
 *   fails the read instead of silently returning an unfiltered feed.
 * - A **single source** read calls `ConnectorRegistry.feed(sourceId).getFeedPage`
 *   with `filter`/`order`/`ascending`/`page` mapped from [FeedQueryV2]. Only axes
 *   the source declares in [ai.saniou.thread.domain.model.forum.FeedCapabilities]
 *   are forwarded; a request carrying an undeclared filter, sort, period, tag or
 *   category fails instead of being silently narrowed. The fallback
 *   `SourceRepository.getAggregatedFeed` is used only for the plain `Latest` /
 *   `LatestActivity` request, because the aggregate has neither a filter nor an
 *   order parameter.
 * - An **all-sources** read queries every feed connector concurrently, dedupes by
 *   `"<sourceId>:<topicId>"` and merges by the selected sort. One broken source
 *   does not blank the page: successes still render, the failed sources travel in
 *   [FeedPageDataV2.failures], and the read only fails when every source failed.
 *   [FeedQueryV2.sourceIds] narrows the read to a retry subset.
 *
 * Mapping notes:
 * - `FeedFilterKindV2.Following` has no domain feed equivalent (`FeedFilter` has
 *   no followed-topics member), so the dialect never advertises it; a direct
 *   caller gets a failure instead of rows under a `NEW`/`UNREAD` label.
 * - `FeedSortV2.Replies` maps to Discourse `order=posts`. There is no "views"
 *   sort in the v2 vocabulary, so none is forwarded.
 * - `FeedQueryV2.page` is zero-based (the feed store starts at 0); the connector
 *   receives it unchanged. `getAggregatedFeed` is one-based, so it gets `page + 1`.
 */
class DomainFeedDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry? = null,
    private val onOpen: (FeedItemV2) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val onNotInterested: suspend (FeedItemV2) -> Result<Unit> = { Result.success(Unit) },
    private val nowMs: () -> Long = { currentTimeMs() },
) : FeedDependenciesV2 {

    override suspend fun sources(): List<FeedSourceV2> = feedSources().map { source ->
        FeedSourceV2(
            id = source.id,
            name = source.name,
            accent = SourceIdentityTableV2.accentFor(source.id),
            capabilities = source.capabilities,
        )
    }

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> {
        val now = nowMs()
        val targets = targetSourceIds(query)
        if (targets.isEmpty()) {
            return Result.success(FeedPageDataV2(items = emptyList(), hasMore = false))
        }
        val keyword = query.keyword?.trim()?.takeIf { it.isNotBlank() }
        return if (keyword != null) {
            loadSearch(keyword, targets, query.page, now)
        } else {
            loadFeed(query, targets, now)
        }
    }

    override suspend fun hideNotInterested(item: FeedItemV2): Result<Unit> =
        onNotInterested(item)

    override fun copyToClipboard(text: String) = onCopy(text)

    override fun share(title: String, link: String) = onShare(title, link)

    override fun openItem(item: FeedItemV2) = onOpen(item)

    private suspend fun loadFeed(
        query: FeedQueryV2,
        targets: List<String>,
        now: Long,
    ): Result<FeedPageDataV2> {
        if (targets.size == 1) {
            val sourceId = targets.single()
            return loadSourceFeed(sourceId, query).map { slice ->
                feedPage(slice.topics, setOf(sourceId), slice.hasMore, now)
            }
        }

        // The aggregate endpoint has no filter, order, period, tag or category axis,
        // so only a genuinely plain read may use it.
        val plainLatest = query.filter == FeedFilterKindV2.Latest &&
            query.sort == FeedSortV2.LatestActivity &&
            query.period == null &&
            query.tags.isEmpty() &&
            query.categoryId == null
        if (plainLatest && targets.none { registry?.feed(it) != null }) {
            return loadAggregated(targets, query, now)
        }

        val outcomes = supervisorScope {
            targets.map { sourceId ->
                async { loadSourceFeed(sourceId, query).toOutcome(sourceId) }
            }.awaitAll()
        }
        return mergeOutcomes(outcomes, query.sort, now)
    }

    /**
     * One aggregate call when no target exposes a feed connector and the request is
     * the plain latest read. The repository already fans out and reports failures;
     * the successes still render when only some sources failed.
     */
    private suspend fun loadAggregated(
        targets: List<String>,
        query: FeedQueryV2,
        now: Long,
    ): Result<FeedPageDataV2> = sourceRepository
        .getAggregatedFeed(page = query.page + 1, sourceIds = targets.toSet())
        .map { page ->
            val failed = page.failures.mapTo(mutableSetOf()) { it.sourceId }
            feedPage(
                topics = page.topics,
                loadedSourceIds = targets.toSet() - failed,
                hasMore = page.hasMore,
                now = now,
                failures = page.failures.map {
                    FeedSourceFailureV2(it.sourceId, it.sourceName, it.message)
                },
            )
        }

    private suspend fun loadSourceFeed(
        sourceId: String,
        query: FeedQueryV2,
    ): Result<FeedSlice> {
        val feed = feedCapabilities(sourceId)
        val connector = registry?.feed(sourceId)
        if (connector != null) {
            val filter = query.filter.toDomainFeedFilter()
                ?: return Result.failure(
                    UnsupportedOperationException(
                        "来源 '${sourceName(sourceId)}' 未接入「${query.filter.label}」信息流",
                    ),
                )
            query.rejection(sourceId, feed, filter)?.let {
                return Result.failure(UnsupportedOperationException(it))
            }
            return connector.getFeedPage(
                FeedRequest(
                    filter = filter,
                    page = query.page,
                    order = if (feed.supportsSort) query.sort.feedOrder else null,
                    ascending = if (feed.supportsSort) false else null,
                    period = query.period?.takeIf { feed.supportsPeriod },
                    tags = query.tags.takeIf { feed.supportsTags }.orEmpty(),
                    categoryId = query.categoryId?.takeIf { feed.supportsCategories },
                ),
            ).map { page -> FeedSlice(topics = page.data, hasMore = page.nextCursor != null) }
        }

        // No connector: the aggregate endpoint can only honour the plain latest read.
        if (query.filter != FeedFilterKindV2.Latest ||
            query.sort != FeedSortV2.LatestActivity ||
            query.period != null ||
            query.tags.isNotEmpty() ||
            query.categoryId != null
        ) {
            return Result.failure(
                UnsupportedOperationException(
                    "来源 '${sourceName(sourceId)}' 未接入筛选/排序",
                ),
            )
        }
        return sourceRepository
            .getAggregatedFeed(page = query.page + 1, sourceIds = setOf(sourceId))
            .map { page -> FeedSlice(topics = page.topics, hasMore = page.hasMore) }
    }

    private suspend fun loadSearch(
        keyword: String,
        targets: List<String>,
        page: Int,
        now: Long,
    ): Result<FeedPageDataV2> {
        if (targets.size == 1) {
            val sourceId = targets.single()
            return searchSource(sourceId, keyword, page).map { found ->
                feedPage(found.topics, setOf(sourceId), found.topics.isNotEmpty(), now)
            }
        }

        val outcomes = supervisorScope {
            targets.map { sourceId ->
                async { searchSource(sourceId, keyword, page).toSearchOutcome(sourceId) }
            }.awaitAll()
        }
        return mergeOutcomes(outcomes, sort = null, now)
    }

    private suspend fun searchSource(
        sourceId: String,
        keyword: String,
        page: Int,
    ): Result<ForumSearchResult> {
        val connector = registry?.search(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException(
                    "来源 '${sourceName(sourceId)}' 未接入关键词搜索",
                ),
            )
        // Feed pages are zero-based, `ForumSearchRequest` is one-based.
        return connector.search(
            ForumSearchRequest(
                query = keyword,
                page = page + 1,
                typeFilter = SearchTypeFilter.TOPIC,
            ),
        )
    }

    /**
     * Merge per-source outcomes. A null [sort] keeps the server order (search
     * relevance); a feed read orders the deduped rows by the selected sort. The
     * read fails only when every source failed, so one broken source cannot
     * blank the page.
     */
    private fun mergeOutcomes(
        outcomes: List<SourceOutcome>,
        sort: FeedSortV2?,
        now: Long,
    ): Result<FeedPageDataV2> {
        val topics = LinkedHashMap<String, Topic>()
        val failures = mutableListOf<SourceOutcome.Failure>()
        val loaded = linkedSetOf<String>()
        var hasMore = false
        outcomes.forEach { outcome ->
            when (outcome) {
                is SourceOutcome.Success -> {
                    loaded += outcome.sourceId
                    hasMore = hasMore || outcome.hasMore
                    outcome.topics.forEach { topic -> topics.putIfAbsent(topic.key, topic) }
                }

                is SourceOutcome.Failure -> failures += outcome
            }
        }
        if (loaded.isEmpty() && failures.isNotEmpty()) {
            return Result.failure(IllegalStateException(failureSummary(failures)))
        }
        val merged = if (sort == null) {
            topics.values.toList()
        } else {
            topics.values.sortedWith(mergeComparator(sort))
        }
        return Result.success(
            feedPage(
                topics = merged,
                loadedSourceIds = loaded,
                hasMore = hasMore,
                now = now,
                failures = failures.map {
                    FeedSourceFailureV2(it.sourceId, sourceName(it.sourceId), it.message)
                },
            ),
        )
    }

    private fun Result<FeedSlice>.toOutcome(sourceId: String): SourceOutcome = fold(
        onSuccess = { SourceOutcome.Success(sourceId, it.topics, it.hasMore) },
        onFailure = { SourceOutcome.Failure(sourceId, it.message ?: "加载失败") },
    )

    private fun Result<ForumSearchResult>.toSearchOutcome(sourceId: String): SourceOutcome = fold(
        // No topic page count exists on the search endpoint, so a non-empty page
        // is the only honest "maybe more" signal.
        onSuccess = { SourceOutcome.Success(sourceId, it.topics, it.topics.isNotEmpty()) },
        onFailure = { SourceOutcome.Failure(sourceId, it.message ?: "搜索失败") },
    )

    private fun feedPage(
        topics: List<Topic>,
        loadedSourceIds: Set<String>,
        hasMore: Boolean,
        now: Long,
        failures: List<FeedSourceFailureV2> = emptyList(),
    ): FeedPageDataV2 = FeedPageDataV2(
        items = topics.distinctBy { it.key }.map { it.toFeedItem(now) },
        loadedSourceIds = loadedSourceIds,
        hasMore = hasMore,
        failures = failures,
    )

    private fun failureSummary(failures: List<SourceOutcome.Failure>): String =
        failures.joinToString("；") { failure ->
            "${sourceName(failure.sourceId)}: ${failure.message}"
        }

    private fun mergeComparator(sort: FeedSortV2): Comparator<Topic> = when (sort) {
        FeedSortV2.LatestActivity -> recencyComparator()
        FeedSortV2.Created -> compareByDescending { it.createdMillis() }
        FeedSortV2.Replies -> compareByDescending<Topic> { it.commentCount }
    }

    private fun feedSources() = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsFeedAggregation }

    private fun targetSourceIds(query: FeedQueryV2): List<String> {
        val available = feedSources().map { it.id }
        val scoped = if (query.sourceIds.isEmpty()) {
            available
        } else {
            available.filter { it in query.sourceIds }
        }
        val sourceId = query.sourceId ?: return scoped
        val matching = scoped.filter { it == sourceId }
        if (matching.isNotEmpty()) return matching
        // A source outside the aggregate catalog can still be read by id, but only
        // when the caller did not restrict the read to an explicit retry subset.
        return if (query.sourceIds.isEmpty()) {
            listOfNotNull(sourceRepository.getSource(sourceId)?.id)
        } else {
            emptyList()
        }
    }

    private fun feedCapabilities(sourceId: String): FeedCapabilities =
        sourceRepository.getSource(sourceId)?.capabilities?.feed
            ?: FeedCapabilities.LatestOnly

    /**
     * Why [this] query cannot be forwarded to a source with [feed] capabilities.
     * The reducer clamps first; this guard keeps direct callers and stale UI from
     * sending an axis the connector would silently ignore.
     */
    private fun FeedQueryV2.rejection(
        sourceId: String,
        feed: FeedCapabilities,
        filter: FeedFilter,
    ): String? {
        val name = sourceName(sourceId)
        return when {
            !feed.supports(filter) -> "来源 '$name' 不支持「${this.filter.label}」筛选"
            sort != FeedSortV2.LatestActivity && !feed.supportsSort ->
                "来源 '$name' 不支持「${sort.label}」排序"
            period != null && !feed.supportsPeriod -> "来源 '$name' 不支持时间范围筛选"
            tags.isNotEmpty() && !feed.supportsTags -> "来源 '$name' 不支持标签筛选"
            categoryId != null && !feed.supportsCategories -> "来源 '$name' 不支持分类筛选"
            else -> null
        }
    }

    private fun sourceName(sourceId: String): String =
        sourceRepository.getSource(sourceId)?.name ?: sourceId
}

private data class FeedSlice(
    val topics: List<Topic>,
    val hasMore: Boolean,
)

private sealed interface SourceOutcome {
    val sourceId: String

    data class Success(
        override val sourceId: String,
        val topics: List<Topic>,
        val hasMore: Boolean,
    ) : SourceOutcome

    data class Failure(
        override val sourceId: String,
        val message: String,
    ) : SourceOutcome
}

private val Topic.key: String get() = "$sourceId:$id"

private val FeedSortV2.feedOrder: String
    get() = when (this) {
        FeedSortV2.LatestActivity -> "activity"
        FeedSortV2.Created -> "created"
        FeedSortV2.Replies -> "posts"
    }

@OptIn(ExperimentalTime::class)
private fun Topic.createdMillis(): Long = createdAt.toEpochMilliseconds()

@OptIn(ExperimentalTime::class)
private fun recencyComparator(): Comparator<Topic> = compareByDescending { topic ->
    topic.lastReplyAt ?: topic.createdAt.toEpochMilliseconds()
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
