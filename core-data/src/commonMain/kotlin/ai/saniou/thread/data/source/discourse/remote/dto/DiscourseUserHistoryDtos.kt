package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /discourse-reactions/posts/reactions.json?username=&before_reaction_user_id=`.
 *
 * The plugin answers either a bare array or an object wrapping the same rows under
 * `reactions` / `posts` (CFluxDo `lib/models/user_action.dart:105-127` decodes both), so the
 * connector reads the raw body through the tolerant decoder in
 * `DiscourseUserHistoryConnector` rather than a fixed envelope here.
 *
 * One row. `post` nests the target summary; `reaction.reaction_value` is the emoji key.
 * `post_number` is absent on some plugin versions, so it stays nullable — a row without it
 * cannot claim to be a reply.
 */
@Serializable
data class DiscourseUserReactionDto(
    val id: Long = 0,
    @SerialName("post_id")
    val postId: Long? = null,
    val post: DiscourseUserReactionPostDto? = null,
    val reaction: DiscourseUserReactionValueDto? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
)

/** Target post summary of one reaction row. */
@Serializable
data class DiscourseUserReactionPostDto(
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("post_number")
    val postNumber: Int? = null,
    @SerialName("topic_title")
    val topicTitle: String? = null,
    val excerpt: String? = null,
    val slug: String? = null,
)

/** The emoji slot of a reaction row (`reaction_value` is the palette key, e.g. `+1`). */
@Serializable
data class DiscourseUserReactionValueDto(
    @SerialName("reaction_value")
    val reactionValue: String? = null,
    @SerialName("id")
    val id: String? = null,
)

/**
 * `GET /solution/by_user.json?username=&offset=` (`discourse-solved`).
 *
 * Shape from CFluxDo `lib/models/user_action.dart:225-236`. `offset` is the only paging
 * parameter and the payload carries no end marker, which is why the connector reports a single
 * page and never derives "more" from a full page.
 */
@Serializable
data class DiscourseUserSolvedResponse(
    @SerialName("user_solved_posts")
    val userSolvedPosts: List<DiscourseUserSolvedPostDto> = emptyList(),
)

/** One accepted answer of the user. */
@Serializable
data class DiscourseUserSolvedPostDto(
    @SerialName("post_id")
    val postId: Long? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("post_number")
    val postNumber: Int? = null,
    @SerialName("topic_title")
    val topicTitle: String? = null,
    val excerpt: String? = null,
    val slug: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
)

/**
 * `GET /posts/{username}/pending.json` (`PendingPostSerializer`).
 *
 * Shape from CFluxDo `lib/models/pending_post.dart:14-51`: `raw_text` here, `raw` in the
 * topic/enqueued serializers. `topic_id` is null exactly for a queued **new topic**.
 */
@Serializable
data class DiscoursePendingPostsResponse(
    @SerialName("pending_posts")
    val pendingPosts: List<DiscoursePendingPostDto> = emptyList(),
)

/** One queued post of the signed-in user. */
@Serializable
data class DiscoursePendingPostDto(
    val id: Long? = null,
    val raw: String? = null,
    @SerialName("raw_text")
    val rawText: String? = null,
    val title: String? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("category_id")
    val categoryId: Long? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
)

/** Body of `PUT /follow/{username}` — Discourse needs no fields, only the verb and path. */
@Serializable
data class DiscourseFollowRequest(val dummy: String? = null)
