package ai.saniou.thread.feature.feed

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source

/**
 * The two token reads a feed page performs against one source.
 *
 * They are kept out of `DomainFeedDependencies` so that file stays a routing/preference
 * adapter, and so the request each path builds (`FeedRequest` for a feed, `PageRequest` for a
 * search) can be asserted directly. [mapTopic] is the shared `Topic → FeedItem` mapping the
 * caller supplies, because the message/URL shape belongs to the presentation layer.
 */
internal suspend fun loadFeedSourcePage(
    source: Source,
    query: FeedQuery,
    token: PageToken?,
    mapTopic: (Topic) -> FeedItem,
): Result<Page<FeedItem>> {
    val profile = source.pagingProfile(PagingSurfaces.FEED)
        ?: return Result.failure(
            UnsupportedOperationException("来源 '${source.name}' 未接入令牌分页"),
        )
    val feed = source.capabilities.feed
    query.rejection(source.name, feed)?.let {
        return Result.failure(UnsupportedOperationException(it))
    }
    val feedRequest = query.toFeedRequest(
        feed = feed,
        resolvedCategorySlug = query.categoryId?.let { id ->
            query.categorySlug?.takeIf { it.isNotBlank() } ?: categorySlugFor(source, id)
        },
    )
    val request = PageRequest(
        anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
        limit = profile.pageSize,
        queryFingerprint = query.fingerprint(),
    )
    return source.getFeedPage(request, feedRequest).map { page ->
        page.mapItems(mapTopic)
    }
}

/** Keyword read: the source's own token search page, never an unfiltered feed. */
internal suspend fun loadSearchSourcePage(
    source: Source,
    keyword: String,
    token: PageToken?,
    mapTopic: (Topic) -> FeedItem,
): Result<Page<FeedItem>> {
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
        page.mapItems(mapTopic)
    }
}
