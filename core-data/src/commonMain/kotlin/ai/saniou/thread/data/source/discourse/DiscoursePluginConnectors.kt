package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toPostExtras
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.source.AssignConnector
import ai.saniou.thread.domain.source.PolicyConnector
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

/**
 * Topic assignment through `discourse-assign`.
 *
 * Verified contract: `PUT /assign/assign` with `target_type=Topic`, `target_id`, and either
 * `username` or `group_name`; `PUT /assign/unassign` with the same target pair. The plugin's
 * controller runs `requires_plugin` and `ensure_assign_allowed`, so a site without the plugin
 * answers 404 and a reader without the right answers 403 — [isPluginUnavailable] turns the first
 * into a message the reader can act on, and everything else keeps the server's own text.
 */
class DiscourseAssignConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : AssignConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun claimTopic(topicId: String): Result<Unit> =
        discourseCall { context.api.claimTopic(topicId) }
            .map { }
            .recoverCatching { error -> throw error.asAssignFailure() }

    override suspend fun assignTopic(topicId: String, username: String): Result<Unit> =
        assign(topicId = topicId, username = username, groupName = null)

    override suspend fun assignTopicToGroup(topicId: String, groupName: String): Result<Unit> =
        assign(topicId = topicId, username = null, groupName = groupName)

    override suspend fun unassignTopic(topicId: String): Result<Unit> =
        discourseCall {
            context.api.unassign(targetType = TARGET_TOPIC, targetId = topicId)
        }.map { }.recoverCatching { error -> throw error.asAssignFailure() }

    private suspend fun assign(
        topicId: String,
        username: String?,
        groupName: String?,
    ): Result<Unit> = discourseCall {
        context.api.assign(
            targetType = TARGET_TOPIC,
            targetId = topicId,
            username = username,
            groupName = groupName,
        )
    }.map { }.recoverCatching { error -> throw error.asAssignFailure() }

    /**
     * A 404 is the plugin's own "not installed" answer; anything else is the server's message.
     *
     * The distinction matters for the reader: "站点未启用指派" is a fact about the site, while a
     * 403 is a fact about them, and only the second is worth retrying after asking a moderator.
     */
    private fun Throwable.asAssignFailure(): Throwable =
        if (isPluginUnavailable()) {
            UnsupportedOperationException("该站点未启用指派插件（discourse-assign）", this)
        } else {
            this
        }

    private companion object {
        const val TARGET_TOPIC = "Topic"
    }
}

/**
 * Accept-a-policy through `discourse-policy`.
 *
 * Verified contract: `PUT /policy/accept` and `PUT /policy/unaccept`, both taking `post_id` as a
 * form field. `requires_plugin` plus `SiteSetting.policy_enabled` make an uninstalled site answer
 * 404; a reader whose groups are not in the policy gets a JSON error from the controller.
 */
class DiscoursePolicyConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : PolicyConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun accept(postId: String): Result<Unit> =
        discourseCall { context.api.acceptPolicy(postId) }
            .map { }
            .recoverCatching { error -> throw error.asPolicyFailure() }

    override suspend fun revoke(postId: String): Result<Unit> =
        discourseCall { context.api.revokePolicy(postId) }
            .map { }
            .recoverCatching { error -> throw error.asPolicyFailure() }

    private fun Throwable.asPolicyFailure(): Throwable =
        if (isPluginUnavailable()) {
            UnsupportedOperationException("该站点未启用约定插件（discourse-policy）", this)
        } else {
            this
        }
}
