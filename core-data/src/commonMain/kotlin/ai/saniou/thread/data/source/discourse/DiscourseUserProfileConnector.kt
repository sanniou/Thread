package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainItem
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.domain.model.user.UserSummary
import ai.saniou.thread.domain.source.UserProfileConnector

/** Public profile, card, summary, activity stream and authored topics of a Discourse user. */
class DiscourseUserProfileConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : UserProfileConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun getProfile(username: String): Result<UserProfile> =
        discourseCall { context.api.getUser(username) }
            .map { it.user.toDomain(context.baseUrl) }

    override suspend fun getCard(username: String, topicId: String?): Result<UserProfile> =
        discourseCall { context.api.getUserCard(username, topicId) }
            .map { it.user.toDomain(context.baseUrl) }

    override suspend fun getSummary(username: String): Result<UserSummary> =
        discourseCall { context.api.getUserSummary(username) }
            .map {
                it.toDomain(
                    username = username,
                    sourceId = context.sourceId,
                    sourceName = context.sourceName,
                    sourceBaseUrl = context.baseUrl,
                )
            }

    override suspend fun getActions(
        username: String,
        filter: String?,
        offset: Int,
    ): Result<List<UserActionItem>> =
        discourseCall { context.api.getUserActions(username, filter, offset) }
            .map { response -> response.userActions.map { it.toDomainItem(context.baseUrl) } }

    override suspend fun getCreatedTopics(username: String, page: Int): Result<PagedResult<Topic>> =
        discourseCall { context.api.getCreatedTopics(username, page) }.map { response ->
            val users = response.users.associateBy { it.id }
            val categoryNames = context.resolveCategoryNames()
            val topics = response.topicList.topics.map { topic ->
                topic.toDomainTopic(
                    users,
                    context.sourceId,
                    context.sourceName,
                    context.baseUrl,
                    categoryNames,
                )
            }
            PagedResult(
                data = topics,
                prevCursor = if (page > 0) (page - 1).toString() else null,
                nextCursor = if (response.topicList.moreTopicsUrl != null) {
                    (page + 1).toString()
                } else {
                    null
                },
            )
        }
}
