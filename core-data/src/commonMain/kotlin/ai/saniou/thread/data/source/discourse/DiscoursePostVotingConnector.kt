package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toVotingAfterMutation
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.domain.source.PostVotingConnector
import ai.saniou.thread.network.HttpStatusException
import io.ktor.client.request.delete
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess

/**
 * Post voting (问答) through `plugins/discourse-post-voting`.
 *
 * Verified contract:
 * - `POST /post_voting/vote` with a form body `post_id`, `direction` (`up` | `down`). The server
 *   flips an existing vote in the other direction itself (`VoteManager.vote` deletes the old row
 *   and creates the new one), so "change my vote" is the same call as "vote".
 * - `DELETE /post_voting/vote` with a form body `post_id`.
 * - Both answer with `{"success":"OK"}` — **no counts at all**.
 *
 * Because the acknowledgement carries no numbers, every mutation is followed by a re-read of
 * `GET /posts/{id}.json`, whose `post_voting_vote_count` (= `post.qa_vote_count`) is the server's
 * real aggregate. One extra request per vote is the price of never inventing a number; the
 * direction comes from the mutation the server just accepted, because a bare post payload has no
 * `@topic_view` and therefore cannot carry `post_voting_user_voted_direction`.
 *
 * A failed re-read fails the whole call: the reader then rolls its optimistic count back instead
 * of painting a count the server never confirmed.
 */
class DiscoursePostVotingConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PostVotingConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun vote(postId: String, direction: String): Result<PostVoting> {
        // `PostVotingVote` validates `direction` against `%w[up down]`; anything else is a client
        // bug, not a server answer, so it never reaches the wire.
        val voted = when (direction) {
            "up" -> UP
            "down" -> DOWN
            else -> return Result.failure(
                IllegalArgumentException("投票方向必须是 up 或 down，收到 $direction"),
            )
        }
        return discourseCall {
            context.api.castPostVote(postId = postId, direction = direction)
        }.fold(
            onSuccess = { reread(postId, voted) },
            onFailure = { Result.failure(it) },
        )
    }

    override suspend fun removeVote(postId: String): Result<PostVoting> =
        runCatching { removeVoteOnWire(postId) }.fold(
            onSuccess = { reread(postId, direction = null) },
            onFailure = { Result.failure(it) },
        )

    /**
     * `DELETE /post_voting/vote` with a form body `post_id`.
     *
     * Issued on the shared Ktor client because Ktorfit rejects `@FormUrlEncoded` on a method
     * without a body (`@DELETE` emits none), and the plugin's controller reads `params[:post_id]`
     * from that body. Cookies and `User-Api-Key` come from the client's own plugins, so this
     * call is authenticated exactly like the Ktorfit ones.
     *
     * A non-2xx becomes an [HttpStatusException], so the 403 outside the undo window reaches
     * the reader with the server's text (`vote.error.undo_vote_action_window`) intact.
     */
    private suspend fun removeVoteOnWire(postId: String) {
        val client = context.httpClient ?: error("该来源未接入帖子投票")
        val response = client.delete(endpoint()) {
            setBody(FormDataContent(Parameters.build { append("post_id", postId) }))
            contentType(ContentType.Application.FormUrlEncoded)
        }
        if (!response.status.isSuccess()) {
            throw HttpStatusException(
                statusCode = response.status.value,
                responseBody = runCatching { response.bodyAsText() }.getOrDefault(""),
            )
        }
    }

    private fun endpoint(): String = "${context.baseUrl.trimEnd('/')}/post_voting/vote"

    /**
     * Re-reads the post after a confirmed mutation.
     *
     * [direction] is the vote the server just accepted (`null` after a removal), used because the
     * re-read cannot report it: `post_voting_user_voted_direction` is serialized only when the
     * serializer has a `@topic_view`, which `GET /posts/{id}.json` does not build.
     */
    private suspend fun reread(postId: String, direction: Int?): Result<PostVoting> =
        discourseCall { context.api.getPost(postId) }
            .mapCatching { post ->
                // `null` means the re-read did not carry the plugin's count. The mutation was
                // accepted, but the reader must not be shown a number the server never sent,
                // so the whole call fails and the optimistic count is rolled back.
                post.toVotingAfterMutation(direction)
                    ?: throw IllegalStateException(
                        "投票已提交，但服务端未返回票数；请刷新后重试",
                    )
            }

    private companion object {
        const val UP = 1
        const val DOWN = -1
    }
}
