package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toPostExtras
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.source.PollVotingConnector
import ai.saniou.thread.domain.source.PostReactionConnector
import ai.saniou.thread.domain.source.PostReactionState
import ai.saniou.thread.domain.source.SolvedConnector

/**
 * Poll voting through `plugins/poll`.
 *
 * Verified contract: `PUT /polls/vote` with `post_id`, `poll_name` and `options[]` (option
 * digests) returns `{ poll, vote }`; `DELETE /polls/vote` with `post_id`/`poll_name` returns
 * `{ poll }`. The returned [Poll] is the server's fresh aggregate — the reader never computes
 * results locally.
 */
class DiscoursePollVotingConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PollVotingConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun vote(
        topicId: String,
        postId: String,
        pollName: String,
        optionIds: List<String>,
    ): Result<Poll> = discourseCall {
        context.api.votePoll(postId = postId, pollName = pollName, options = optionIds)
    }.mapCatching { response ->
        requireNotNull(response.poll) { "服务器未返回投票结果" }.toDomain(response.vote)
    }

    override suspend fun removeVote(
        topicId: String,
        postId: String,
        pollName: String,
    ): Result<Poll> = discourseCall {
        context.api.removePollVote(postId = postId, pollName = pollName)
    }.mapCatching { response ->
        requireNotNull(response.poll) { "服务器未返回投票结果" }.toDomain()
    }
}

/**
 * Emoji reactions through `discourse-reactions`.
 *
 * The palette is not hardcoded: the topic payload's `valid_reactions` tells the reader which
 * reactions the site enables. Toggling is one call — `PUT
 * /discourse-reactions/posts/{post_id}/custom-reactions/{reaction}/toggle.json` — and the
 * response is the full post payload, so the counts come from the server rather than from a
 * local guess.
 */
class DiscoursePostReactionConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PostReactionConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun toggleReaction(
        topicId: String,
        postId: String,
        reaction: String,
    ): Result<PostReactionState> = discourseCall {
        context.api.togglePostReaction(postId = postId, reaction = reaction)
    }.map { post ->
        val extras = post.toPostExtras()
        PostReactionState(
            reactions = extras.reactions,
            currentReaction = extras.currentReaction,
        )
    }
}

/**
 * Accepted answers through `discourse-solved`.
 *
 * Verified routes: `POST /solution/accept` and `POST /solution/unaccept`, both taking the post
 * id as `id`. The reader only offers the action when the post payload carries
 * `can_accept_answer`/`can_unaccept_answer`, which the plugin adds.
 */
class DiscourseSolvedConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : SolvedConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun acceptAnswer(topicId: String, postId: String): Result<Unit> =
        discourseCall { context.api.acceptAnswer(postId) }.map { }

    override suspend fun unacceptAnswer(topicId: String, postId: String): Result<Unit> =
        discourseCall { context.api.unacceptAnswer(postId) }.map { }

}
