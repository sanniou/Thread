package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.chat.PrivateMessageFolder
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.network.SaniouResult

/**
 * Discourse private messages are regular topics with `archetype=private_message`.
 *
 * The mailbox endpoints are keyed by the current username, which is resolved from
 * `/session/current.json` and cached for the connector's lifetime.
 */
class DiscoursePrivateMessageConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PrivateMessageConnector {
    override val sourceId: String get() = context.sourceId

    private var cachedUsername: String? = null

    override suspend fun list(
        folder: PrivateMessageFolder,
        page: Int,
    ): Result<PagedResult<Topic>> = try {
        val username = currentUsername()
        val response = when (folder) {
            PrivateMessageFolder.Inbox -> call { context.api.getPrivateMessages(username, page) }
            PrivateMessageFolder.Sent -> call { context.api.getSentPrivateMessages(username, page) }
            PrivateMessageFolder.Archive ->
                call { context.api.getArchivedPrivateMessages(username, page) }
        }
        val users = response.users.associateBy { it.id }
        val topics = response.topicList.topics.map { topic ->
            topic.toDomainTopic(
                usersMap = users,
                sourceId = context.sourceId,
                sourceName = context.sourceName,
                sourceBaseUrl = context.baseUrl,
            )
        }
        Result.success(
            PagedResult(
                data = topics,
                prevCursor = if (page > 0) (page - 1).toString() else null,
                nextCursor = if (response.topicList.moreTopicsUrl != null) {
                    (page + 1).toString()
                } else {
                    null
                },
            ),
        )
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun compose(
        targetRecipients: List<String>,
        title: String,
        body: String,
    ): Result<PostResult> {
        require(targetRecipients.isNotEmpty()) { "At least one private-message recipient is required" }
        require(title.isNotBlank()) { "Private messages require a title" }
        return discourseCall {
            context.api.createPost(
                raw = body,
                title = title,
                archetype = PRIVATE_MESSAGE_ARCHETYPE,
                targetRecipients = targetRecipients.joinToString(","),
            )
        }.map { response ->
            PostResult(
                sourceId = context.sourceId,
                postId = response.id.toString(),
                topicId = response.topicId.toString(),
            )
        }
    }

    override suspend fun archive(topicId: String, archive: Boolean): Result<Unit> =
        discourseCall {
            if (archive) {
                context.api.archivePrivateMessage(topicId)
            } else {
                context.api.movePrivateMessageToInbox(topicId)
            }
        }.map { }

    private suspend fun currentUsername(): String {
        cachedUsername?.let { return it }
        val username = call {
            context.api.getCurrentSession()
        }.currentUser?.username?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException(
                "Discourse did not return a current user; sign in with a User API Key first",
            )
        cachedUsername = username
        return username
    }

    private suspend fun <T> call(block: suspend () -> SaniouResult<T>): T =
        when (val result = block()) {
            is SaniouResult.Success -> result.data
            is SaniouResult.Error -> throw result.ex.asException()
        }

    private companion object {
        const val PRIVATE_MESSAGE_ARCHETYPE = "private_message"
    }
}
