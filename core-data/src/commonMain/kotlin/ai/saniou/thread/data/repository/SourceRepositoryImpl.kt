package ai.saniou.thread.data.repository

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.feed.SourceFeedFailure
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.SourceCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

class SourceRepositoryImpl(
    private val catalog: SourceCatalog,
) : SourceRepository {

    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = supervisorScope {
        require(page > 0) { "page must be positive" }

        val selectedSources = catalog.availableSources.value.filter { source ->
            source.capabilities.supportsFeedAggregation &&
                (sourceIds == null || source.id in sourceIds)
        }
        if (selectedSources.isEmpty()) {
            return@supervisorScope Result.success(AggregatedFeedPage(emptyList(), hasMore = false))
        }

        val results = selectedSources.map { source ->
            async {
                source to runCatching {
                    source.getFeedPageByCursor(source.getFeedCursor(page)).getOrThrow()
                }
            }
        }.awaitAll()

        val failures = results.mapNotNull { (source, result) ->
            result.exceptionOrNull()?.let { error ->
                SourceFeedFailure(
                    sourceId = source.id,
                    sourceName = source.name,
                    message = error.message ?: error::class.simpleName ?: "Unknown error",
                )
            }
        }
        val successfulPages = results.mapNotNull { (_, result) -> result.getOrNull() }
        val topics = successfulPages
            .flatMap { it.data }
            .distinctBy { "${it.sourceId}:${it.id}" }
            .sortedByDescending { it.createdAt }

        if (topics.isEmpty() && failures.size == selectedSources.size) {
            val summary = failures.joinToString { "${it.sourceName}: ${it.message}" }
            return@supervisorScope Result.failure(IllegalStateException(summary))
        }

        Result.success(
            AggregatedFeedPage(
                topics = topics,
                failures = failures,
                hasMore = successfulPages.any { it.nextCursor != null },
            )
        )
    }

    /**
     * The same aggregation through each source's own filter read.
     *
     * A source that does not declare [filter] is skipped, not failed: it has no such feed, and
     * a synthesised one would be a lie. Sources are read through `getFeedPage` — the token path
     * the feed page uses — so the request the connector receives is the same one the feed's own
     * 热门 chip sends.
     */
    override suspend fun getAggregatedFeedFiltered(
        page: Int,
        filter: FeedFilter,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = supervisorScope {
        require(page > 0) { "page must be positive" }

        val selectedSources = catalog.availableSources.value.filter { source ->
            source.capabilities.supportsFeedAggregation &&
                source.capabilities.feed.supports(filter) &&
                source.pagingProfile(PagingSurfaces.FEED) != null &&
                (sourceIds == null || source.id in sourceIds)
        }
        if (selectedSources.isEmpty()) {
            return@supervisorScope Result.success(AggregatedFeedPage(emptyList(), hasMore = false))
        }

        val results = selectedSources.map { source ->
            async {
                source to runCatching {
                    val profile = source.pagingProfile(PagingSurfaces.FEED)!!
                    source.getFeedPage(
                        request = PageRequest(
                            // The 1-based index is the caller's page; the token primitive is
                            // the only place that turns it into a native page number.
                            anchor = PageAnchor.Index(page),
                            limit = profile.pageSize,
                            queryFingerprint = pagingQueryFingerprint("filter" to filter.name),
                        ),
                        // The page number is connector-owned; the token is the page.
                        feedRequest = FeedRequest(filter = filter, page = 0),
                    ).getOrThrow()
                }
            }
        }.awaitAll()

        val failures = results.mapNotNull { (source, result) ->
            result.exceptionOrNull()?.let { error ->
                SourceFeedFailure(
                    sourceId = source.id,
                    sourceName = source.name,
                    message = error.message ?: error::class.simpleName ?: "Unknown error",
                )
            }
        }
        val topics = results.mapNotNull { (_, result) -> result.getOrNull() }
            .flatMap { it.items }
            .distinctBy { "${it.sourceId}:${it.id}" }
            .sortedByDescending { it.createdAt }

        if (topics.isEmpty() && failures.size == selectedSources.size) {
            val summary = failures.joinToString { "${it.sourceName}: ${it.message}" }
            return@supervisorScope Result.failure(IllegalStateException(summary))
        }

        Result.success(
            AggregatedFeedPage(
                topics = topics,
                failures = failures,
                hasMore = results.mapNotNull { (_, result) -> result.getOrNull() }
                    .any { it.hasMore },
            )
        )
    }

    override fun getAvailableSources(): List<Source> {
        return catalog.availableSources.value
    }

    override fun observeAvailableSources(): Flow<List<Source>> = catalog.availableSources

    override fun getSource(sourceId: String): Source? {
        return catalog.source(sourceId)
    }
}
