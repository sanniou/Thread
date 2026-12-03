package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicDetailResponse
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainWindow
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.model.forum.TopicWindow
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.domain.source.TopicTrackingConnector
import ai.saniou.thread.network.SaniouResult

/**
 * Topic read windows and post lookup. The reference reader loads a window of posts around a target
 * floor and keeps the full id stream, so the UI can jump by `post_number` without reloading.
 */
class DiscourseTopicStreamConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : TopicStreamConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun getTopicWindow(request: TopicWindowRequest): Result<TopicWindow> =
        try {
            val categoryNames = context.resolveCategoryNames()
            val response = fetchTopic(request)
            Result.success(
                response.toDomainWindow(
                    sourceId = context.sourceId,
                    sourceName = context.sourceName,
                    sourceBaseUrl = context.baseUrl,
                    categoryNames = categoryNames,
                ),
            )
        } catch (error: Exception) {
            Result.failure(error)
        }

    override suspend fun getPostWindow(
        topicId: String,
        postIds: List<String>,
        postNumber: Int?,
        ascending: Boolean,
        includeSuggested: Boolean,
    ): Result<TopicWindow> = try {
        val response = when (val result = context.api.getTopicPosts(
            id = topicId,
            postIds = postIds,
            postNumber = postNumber,
            ascending = ascending.takeIf { postIds.isNotEmpty() },
            includeSuggested = includeSuggested.takeIf { it },
        )) {
            is SaniouResult.Success -> result.data
            is SaniouResult.Error -> throw result.ex.asException()
        }
        Result.success(
            response.toDomainWindow(
                sourceId = context.sourceId,
                sourceName = context.sourceName,
                sourceBaseUrl = context.baseUrl,
            ),
        )
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun getPostByNumber(topicId: String, postNumber: Int): Result<Comment> =
        discourseCall { context.api.getPostByNumber(topicId, postNumber) }.map { post ->
            post.toDomainComment(
                sourceId = context.sourceId,
                sourceName = context.sourceName,
                threadId = post.topicId?.toString() ?: topicId,
                sourceBaseUrl = context.baseUrl,
            )
        }

    private suspend fun fetchTopic(request: TopicWindowRequest): DiscourseTopicDetailResponse {
        val topicId = request.topicId
        val slug = request.slug
        val postNumber = request.postNumber
        val result = when {
            !topicId.isNullOrBlank() && postNumber != null ->
                context.api.getTopicAtPost(
                    id = topicId,
                    postNumber = postNumber,
                    trackVisit = request.trackVisit.takeIf { it },
                    filter = request.filter,
                    usernameFilters = request.usernameFilters,
                    filterTopLevelReplies = request.filterTopLevelReplies.takeIf { it },
                )

            !topicId.isNullOrBlank() -> context.api.getTopic(
                id = topicId,
                postNumber = null,
                trackVisit = request.trackVisit.takeIf { it },
                filter = request.filter,
                usernameFilters = request.usernameFilters,
                filterTopLevelReplies = request.filterTopLevelReplies.takeIf { it },
            )

            else -> context.api.getTopicBySlug(
                slug = slug.orEmpty(),
                postNumber = postNumber,
                trackVisit = request.trackVisit.takeIf { it },
            )
        }
        return when (result) {
            is SaniouResult.Success -> result.data
            is SaniouResult.Error -> throw result.ex.asException()
        }
    }
}

/** Topic read state and subscription level. */
class DiscourseTopicTrackingConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : TopicTrackingConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun trackVisit(topicId: String): Result<Unit> =
        discourseCall { context.api.trackTopicVisit(topicId) }.map { }

    override suspend fun markUnread(topicId: String, all: Boolean): Result<Unit> =
        discourseCall {
            context.api.markTopicUnread(topicId, last = if (all) null else 1)
        }.map { }

    override suspend fun setNotificationLevel(
        topicId: String,
        level: TopicNotificationLevel,
    ): Result<Unit> = discourseCall {
        context.api.setTopicNotificationLevel(topicId, level.apiValue)
    }.map { }
}

internal fun Throwable.asException(): Exception = this as? Exception
    ?: RuntimeException(message, this)
