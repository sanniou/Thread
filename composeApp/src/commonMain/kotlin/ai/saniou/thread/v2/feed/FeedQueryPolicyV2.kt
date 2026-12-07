package ai.saniou.thread.v2.feed

import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.dialect.toDomainFeedFilter

/**
 * `FeedQueryV2` → the domain `FeedRequest` one connector read is built from.
 *
 * Every axis is forwarded only when the source declares it, and the trend scope never reaches
 * this function (it reads the source's `TrendSource` instead). Keeping the mapping here means the
 * request shape is unit-testable without a repository, and the wiring file stays a thin adapter.
 */
internal fun FeedQueryV2.toFeedRequest(
    feed: FeedCapabilities,
    resolvedCategorySlug: String?,
): FeedRequest {
    val category = categoryId?.takeIf { feed.supportsCategories }
    return FeedRequest(
        filter = filter.toDomainFeedFilter(),
        // The page number is connector-owned; the token is the page.
        page = 0,
        order = if (feed.supportsSort) sort.feedOrder else null,
        ascending = if (feed.supportsSort) false else null,
        period = period?.takeIf { feed.supportsPeriod },
        tags = tags.takeIf { feed.supportsTags }.orEmpty(),
        // `matchAllTags` without tags is rejected by `FeedRequest`'s own require().
        matchAllTags = matchAllTags && tags.size > 1 && feed.supportsTags,
        subset = subset?.wire?.takeIf {
            feed.supportsSubset && filter == FeedFilterKindV2.New
        },
        categoryId = category,
        // A path-based category feed (`/c/{slug}/{id}/l/{filter}.json`) needs the slug; with the
        // numeric id alone the connector falls back to the category default view, losing the
        // read filter, period and tags.
        categorySlug = category?.let { id ->
            categorySlug?.takeIf { it.isNotBlank() } ?: resolvedCategorySlug
        },
    )
}

/**
 * Why [this] query cannot be forwarded to a source with [feed] capabilities.
 * The reducer clamps first; this guard keeps direct callers and stale UI from
 * sending an axis the connector would silently ignore.
 */
internal fun FeedQueryV2.rejection(sourceName: String, feed: FeedCapabilities): String? = when {
    !feed.supports(filter.toDomainFeedFilter()) ->
        "来源 '$sourceName' 不支持「${filter.label}」筛选"
    sort != FeedSortV2.LatestActivity && !feed.supportsSort ->
        "来源 '$sourceName' 不支持「${sort.label}」排序"
    period != null && !feed.supportsPeriod -> "来源 '$sourceName' 不支持时间范围筛选"
    tags.isNotEmpty() && !feed.supportsTags -> "来源 '$sourceName' 不支持标签筛选"
    categoryId != null && !feed.supportsCategories -> "来源 '$sourceName' 不支持分类筛选"
    subset != null && !feed.supportsSubset -> "来源 '$sourceName' 不支持「${subset.label}」"
    else -> null
}

/** Merge/query identity: a token (or cached page) belongs to exactly this read. */
internal fun FeedQueryV2.fingerprint(): String = pagingQueryFingerprint(
    "source" to sourceId,
    "filter" to filter.name,
    "sort" to sort.name,
    "keyword" to keyword?.trim()?.takeIf { it.isNotBlank() },
    "period" to period,
    "tags" to tags,
    "match_all_tags" to matchAllTags,
    "subset" to subset?.wire,
    "category" to categoryId,
    "category_slug" to categorySlug,
    "trend" to trendTabId,
)

/** Connector order column for a sort; Discourse's own names. */
internal val FeedSortV2.feedOrder: String
    get() = when (this) {
        FeedSortV2.LatestActivity -> "activity"
        FeedSortV2.Created -> "created"
        FeedSortV2.Replies -> "posts"
    }
