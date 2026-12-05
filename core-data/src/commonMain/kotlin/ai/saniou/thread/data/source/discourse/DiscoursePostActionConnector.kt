package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.source.PostActionConnector

/** Post like/unlike, flag reasons, reporting, delete and recover. */
class DiscoursePostActionConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PostActionConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun like(topicId: String, postId: String): Result<Unit> = discourseCall {
        context.api.createPostAction(id = postId, postActionTypeId = LIKE_ACTION_ID)
    }.map { }

    override suspend fun unlike(topicId: String, postId: String): Result<Unit> = discourseCall {
        context.api.deletePostAction(id = postId, postActionTypeId = LIKE_ACTION_ID)
    }.map { }

    override suspend fun flagReasons(): Result<List<PostFlagReason>> =
        discourseCall { context.api.getPostActionTypes() }.map { response ->
            response.postActionTypes.filter { it.isFlag }.map { it.toDomain() }
        }

    override suspend fun report(request: PostReport): Result<Unit> = discourseCall {
        context.api.createPostAction(
            id = request.postId,
            postActionTypeId = request.reasonId,
            message = request.message?.takeIf(String::isNotBlank),
            flagTopic = request.flagTopic.takeIf { it },
        )
    }.map { }

    override suspend fun deletePost(postId: String): Result<Unit> =
        discourseCall { context.api.deletePost(postId) }.map { }

    override suspend fun recoverPost(postId: String): Result<Unit> =
        discourseCall { context.api.recoverPost(postId) }.map { }

    /**
     * `PUT /posts/{id}.json` with `post[raw]`.
     *
     * The response envelope is tolerated but not required: Discourse answers
     * `{"post": {...}}`, and an HTTP 2xx already proves the write. A 403/422 surfaces as a
     * failure carrying the server's message, which the page shows while keeping the draft.
     */
    override suspend fun editPost(postId: String, raw: String): Result<Unit> = discourseCall {
        context.api.updatePost(id = postId, raw = raw)
    }.map { }

    private companion object {
        /** Discourse `PostActionType` id for a plain like. */
        const val LIKE_ACTION_ID = 2
    }
}
