package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.dialect.toDomainFeedFilter
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedMergeCoordinator
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production adapter from the domain feed/search connectors to the feed port.
 *
 * Every source keeps its own opaque [PageToken]; [FeedMergeCoordinator] owns the
 * per-source buffers and emits one bounded UI page. A filter/sort change clears
 * the token map, so the next read starts each source at `PageAnchor.Start`
 * instead of reusing a page belonging to another query.
 *
 * Routing:
 * - A **keyword** query uses the source's token search page
 *   (`Source.getSearchPage`); a source without it fails honestly instead of
 *   returning an unfiltered feed or silently staying on page one.
 * - A **feed** query calls `Source.getFeedPageV2(request, feedRequest)`.
 *   Discourse maps the zero-based feed page inside its adapter; Tieba/NMB fall
 *   back to their timeline channel's token page. The page number never appears
 *   in this layer.
 * - Per-source failures travel in [FeedPageDataV2.failures]; successful sources
 *   keep their rows and tokens. The read only fails when every source failed.
 */
class DomainFeedDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val onOpen: (FeedItemV2) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val onNotInterested: suspend (FeedItemV2) -> Result<Unit> = { Result.success(Unit) },
    private val nowMs: () -> Long = { currentTimeMs() },
    private val mergePageSize: Int = FeedMergeCoordinator.DEFAULT_PAGE_SIZE,
) : FeedDependenciesV2 {

    private val merge = FeedMergeCoordinator(mergePageSize)

    override suspend fun sources(): List<FeedSourceV2> = feedSources().map { source ->
        FeedSourceV2(
            id = source.id,
            name = source.name,
            accent = SourceIdentityTableV2.accentFor(source.id),
            capabilities = source.capabilities,
        )
    }

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        load(query, append = false)

    override suspend fun load(query: FeedQueryV2, append: Boolean): Result<FeedPageDataV2> {
        val targets = targetSourceIds(query)
        if (targets.isEmpty()) {
            return Result.success(FeedPageDataV2(items = emptyList(), hasMore = false))
        }
        val keyword = query.keyword?.trim()?.takeIf { it.isNotBlank() }
        return if (keyword != null) {
            loadTokenPages(query, targets, append = append) { source, token ->
                loadSearchSource(source, keyword, token)
            }
        } else {
            loadTokenPages(query, targets, append = append) { source, token ->
                loadFeedSource(source, query, token)
            }
        }
    }

    override suspend fun hideNotInterested(item: FeedItemV2): Result<Unit> =
        onNotInterested(item)

    override fun copyToClipboard(text: String) = onCopy(text)

    override fun share(title: String, link: String) = onShare(title, link)

    override fun openItem(item: FeedItemV2) = onOpen(item)

    /**
     * Pulls one page from every source that has an empty buffer and can advance,
     * then drains at most one UI page. The loop repeats only while the drained
     * page is short and some source still has a token.
     */
    private suspend fun loadTokenPages(
        query: FeedQueryV2,
        targets: List<String>,
        append: Boolean,
        fetch: suspend (Source, PageToken?) -> Result<Page<FeedItemV2>>,
    ): Result<FeedPageDataV2> {
        merge.begin(query.fingerprint(), targets, query.tokens, restart = !append)
        val loaded = linkedSetOf<String>()
        val failures = linkedMapOf<String, FeedSourceFailureV2>()
        var lastOutcomes: List<SourceOutcome> = emptyList()
        var rounds = 0
        while (rounds < MAX_PULL_ROUNDS) {
            val pending = merge.targets()
            if (pending.isEmpty()) break
            val outcomes = supervisorScope {
                pending.map { cursor ->
                    async {
                        val source = sourceRepository.getSource(cursor.sourceId)
                        if (source == null) {
                            SourceOutcome.Failure(
                                cursor.sourceId,
                                "未知来源：${cursor.sourceId}",
                                IllegalStateException("未知来源：${cursor.sourceId}"),
                            )
                        } else {
                            fetch(source, cursor.next).fold(
                                onSuccess = { SourceOutcome.Success(cursor.sourceId, it) },
                                onFailure = {
                                    SourceOutcome.Failure(
                                        cursor.sourceId,
                                        it.message ?: "加载失败",
                                        it,
                                    )
                                },
                            )
                        }
                    }
                }.awaitAll()
            }
            lastOutcomes = outcomes
            outcomes.forEach { outcome ->
                when (outcome) {
                    is SourceOutcome.Success -> {
                        merge.accept(outcome.sourceId, outcome.page)
                        loaded += outcome.sourceId
                        failures.remove(outcome.sourceId)
                    }

                    is SourceOutcome.Failure -> {
                        merge.fail(outcome.sourceId)
                        failures[outcome.sourceId] = FeedSourceFailureV2(
                            sourceId = outcome.sourceId,
                            sourceName = sourceName(outcome.sourceId),
                            message = outcome.message,
                        )
                    }
                }
            }
            if (merge.bufferedCount() >= mergePageSize || !merge.canAdvance()) break
            rounds += 1
        }
        if (loaded.isEmpty() && failures.isNotEmpty()) {
            val single = lastOutcomes.singleOrNull() as? SourceOutcome.Failure
            return Result.failure(
                single?.cause ?: IllegalStateException(failureSummary(failures.values)),
            )
        }
        val merged = merge.drain(query.sort.takeUnless { query.keyword != null }?.comparator())
        return Result.success(
            FeedPageDataV2(
                items = merged.items,
                loadedSourceIds = loaded,
                tokens = merged.tokens,
                hasMore = merged.hasMore,
                totalItems = null,
                totalPages = null,
                failures = failures.values.toList(),
            ),
        )
    }

    private suspend fun loadFeedSource(
        source: Source,
        query: FeedQueryV2,
        token: PageToken?,
    ): Result<Page<FeedItemV2>> {
        val profile = source.pagingProfile(PagingSurfaces.FEED)
            ?: return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 未接入令牌分页"),
            )
        val feed = source.capabilities.feed
        val filter = query.filter.toDomainFeedFilter()
            ?: return Result.failure(
                UnsupportedOperationException(
                    "来源 '${source.name}' 未接入「${query.filter.label}」信息流",
                ),
            )
        query.rejection(source.id, feed, filter)?.let {
            return Result.failure(UnsupportedOperationException(it))
        }
        val categoryId = query.categoryId?.takeIf { feed.supportsCategories }
        val feedRequest = FeedRequest(
            filter = filter,
            page = 0,
            order = if (feed.supportsSort) query.sort.feedOrder else null,
            ascending = if (feed.supportsSort) false else null,
            period = query.period?.takeIf { feed.supportsPeriod },
            tags = query.tags.takeIf { feed.supportsTags }.orEmpty(),
            categoryId = categoryId,
            // A path-based category feed (`/c/{slug}/{id}/l/{filter}.json`) needs the slug; with the
            // numeric id alone the connector falls back to the category default view, losing the
            // read filter, period and tags.
            categorySlug = categoryId?.let { id ->
                query.categorySlug?.takeIf { it.isNotBlank() } ?: categorySlugFor(source, id)
            },
        )
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = query.fingerprint(),
        )
        return source.getFeedPageV2(request, feedRequest).map { page ->
            page.mapItems { it.toFeedItem(nowMs()) }
        }
    }

    private suspend fun loadSearchSource(
        source: Source,
        keyword: String,
        token: PageToken?,
    ): Result<Page<FeedItemV2>> {
        val profile = source.pagingProfile(PagingSurfaces.SEARCH)
            ?: return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 未接入令牌搜索"),
            )
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = pagingQueryFingerprint(
                "keyword" to keyword,
                "type" to SearchTypeFilter.TOPIC.value,
            ),
        )
        return source.getSearchPage(keyword, SearchTypeFilter.TOPIC, request).map { page ->
            page.mapItems { it.toFeedItem(nowMs()) }
        }
    }

    private fun failureSummary(failures: Collection<FeedSourceFailureV2>): String =
        failures.joinToString("；") { failure ->
            "${failure.sourceName}: ${failure.message}"
        }

    private fun FeedSortV2.comparator(): Comparator<FeedItemV2> = when (this) {
        FeedSortV2.LatestActivity -> compareByDescending { it.lastActivityMillis }
        FeedSortV2.Created -> compareByDescending { it.createdMillis }
        FeedSortV2.Replies -> compareByDescending { it.replyCount }
    }

    private fun FeedQueryV2.fingerprint(): String = pagingQueryFingerprint(
        "source" to sourceId,
        "filter" to filter.name,
        "sort" to sort.name,
        "keyword" to keyword?.trim()?.takeIf { it.isNotBlank() },
        "period" to period,
        "tags" to tags,
        "category" to categoryId,
        "category_slug" to categorySlug,
    )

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

    /**
     * Slug of a cached channel (`ChannelMapper.kt:103` fills it from the category payload).
     *
     * A category the cache does not know yet yields null, and the connector then reads the
     * category default view: an honest degradation instead of a fabricated slug.
     */
    private suspend fun categorySlugFor(source: Source, categoryId: String): String? =
        runCatching {
            source.observeChannels().first()
                .flattenChannels()
                .firstOrNull { it.id == categoryId }
                ?.slug
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()

    private fun List<Channel>.flattenChannels(): List<Channel> =
        flatMap { channel -> listOf(channel) + channel.children.flattenChannels() }

    private fun <T, R> Page<T>.mapItems(transform: (T) -> R): Page<R> = Page(
        items = items.map(transform),
        next = next,
        previous = previous,
        hasMore = hasMore,
        totalItems = totalItems,
        totalPages = totalPages,
        pageIndex = pageIndex,
    )

    private sealed interface SourceOutcome {
        val sourceId: String

        data class Success(
            override val sourceId: String,
            val page: Page<FeedItemV2>,
        ) : SourceOutcome

        data class Failure(
            override val sourceId: String,
            val message: String,
            val cause: Throwable,
        ) : SourceOutcome
    }

    private companion object {
        /** A short page may need a few small source pages to fill; bounded to stay finite. */
        const val MAX_PULL_ROUNDS = 8
    }
}

private val FeedSortV2.feedOrder: String
    get() = when (this) {
        FeedSortV2.LatestActivity -> "activity"
        FeedSortV2.Created -> "created"
        FeedSortV2.Replies -> "posts"
    }

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
