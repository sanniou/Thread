package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseLatestPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.source.FeedConnector
import ai.saniou.thread.network.SaniouResult
import androidx.paging.Pager
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

/**
 * Discourse topic feeds: latest/new/unread/unseen/hot/top, category, subcategory, tag and generic
 * read filters, plus dismiss-new/unread actions.
 */
class DiscourseFeedConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : FeedConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun getFeedPage(request: FeedRequest): Result<PagedResult<Topic>> = try {
        val response = fetch(request)
        val users = response.users.associateBy { it.id }
        val categoryNames = context.resolveCategoryNames()
        val topics = response.topicList.topics.map { topic ->
            topic.toDomainTopic(users, context.sourceId, context.sourceName, context.baseUrl, categoryNames)
        }
        val moreTopics = response.topicList.moreTopicsUrl
        val nextCursor = if (topics.isEmpty() || moreTopics == null) {
            null
        } else {
            (request.page + 1).toString()
        }
        Result.success(
            PagedResult(
                data = topics,
                prevCursor = if (request.page > 0) (request.page - 1).toString() else null,
                nextCursor = nextCursor,
            ),
        )
    } catch (error: Exception) {
        Result.failure(error)
    }

    override fun getFeedPager(request: FeedRequest): Flow<PagingData<Topic>> = Pager(
        config = threadPagingConfig(DISCOURSE_PAGE_SIZE),
        pagingSourceFactory = {
            DiscourseFeedPagingSource(request) { page -> getFeedPage(page) }
        },
    ).flow

    override suspend fun dismissNewTopics(categoryId: String?): Result<Unit> =
        discourseCall { context.api.dismissNewTopics(categoryId) }.map { }

    /**
     * Bulk dismiss. An empty [topicIds] is not a no-op here: the server selects the set with
     * `filter=unread`, which is exactly the "clear everything unread" request.
     */
    override suspend fun dismissUnreadTopics(topicIds: List<String>, operation: String): Result<Unit> =
        discourseCall { context.api.dismissUnreadTopics(topicIds, operation) }.map { }

    private suspend fun fetch(request: FeedRequest): DiscourseLatestPostsResponse {
        val tags = request.tags
        val categoryId = request.categoryId
        val categorySlug = request.categorySlug
        val parentCategorySlug = request.parentCategorySlug
        val filterPath = request.filterPath
        val api = context.api
        // Discourse pages are zero-based, so the first page omits the parameter entirely instead
        // of sending `page=0` (which defeats URL-level caching).
        val page = request.page.takeIf { it > 0 }
        val result = when {
            request.topicIds.isNotEmpty() -> api.getLatestTopics(
                page = page,
                order = request.order,
                ascending = request.ascending,
                topicIds = request.topicIds.joinToString(","),
            )

            categoryId != null && !categorySlug.isNullOrBlank() -> {
                if (!parentCategorySlug.isNullOrBlank()) {
                    api.getSubcategoryFeed(
                        parentSlug = parentCategorySlug,
                        slug = categorySlug,
                        id = categoryId,
                        filter = request.filter.path,
                        page = page,
                        period = request.period,
                        order = request.order,
                        ascending = request.ascending,
                        subset = request.subset,
                        tags = tags,
                    )
                } else {
                    api.getCategoryFeed(
                        slug = categorySlug,
                        id = categoryId,
                        filter = request.filter.path,
                        page = page,
                        period = request.period,
                        order = request.order,
                        ascending = request.ascending,
                        subset = request.subset,
                        tags = tags,
                    )
                }
            }

            categoryId != null -> api.getCategoryTopics(
                id = categoryId,
                page = page,
            )

            tags.isNotEmpty() -> api.getTagFeed(
                tag = tags.first(),
                filter = request.filter.path,
                page = page,
                period = request.period,
                order = request.order,
                ascending = request.ascending,
                tags = tags.drop(1),
                matchAllTags = request.matchAllTags.takeIf { tags.size > 1 },
            )

            filterPath != null -> api.getFilteredTopics(
                filter = filterPath,
                page = page,
                order = request.order,
                ascending = request.ascending,
                subset = request.subset,
            )

            request.filter == FeedFilter.LATEST -> api.getLatestTopics(
                page = page,
                order = request.order,
                ascending = request.ascending,
            )

            request.filter == FeedFilter.NEW -> api.getNewTopics(
                page = page,
                order = request.order,
                ascending = request.ascending,
                subset = request.subset,
            )

            request.filter == FeedFilter.UNREAD -> api.getUnreadTopics(
                page = page,
                order = request.order,
                ascending = request.ascending,
            )

            request.filter == FeedFilter.UNSEEN -> api.getUnseenTopics(
                page = page,
                order = request.order,
                ascending = request.ascending,
            )

            request.filter == FeedFilter.HOT -> api.getHotTopics(
                page = page,
                order = request.order,
                ascending = request.ascending,
            )

            else -> api.getTopTopics(
                page = page,
                period = request.period,
                order = request.order,
                ascending = request.ascending,
            )
        }
        return when (result) {
            is SaniouResult.Success -> result.data
            is SaniouResult.Error -> throw result.ex as? Exception
                ?: RuntimeException(result.ex.message, result.ex)
        }
    }
}
