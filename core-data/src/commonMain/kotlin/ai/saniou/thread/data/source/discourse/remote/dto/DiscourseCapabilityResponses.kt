package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscourseSearchPost(
    val id: Long,
    val name: String? = null,
    val username: String,
    @SerialName("avatar_template") val avatarTemplate: String = "",
    val cooked: String = "",
    @SerialName("blurb") val blurb: String = "",
    @SerialName("created_at") val createdAt: String,
    @SerialName("post_number") val postNumber: Int = 0,
    @SerialName("topic_id") val topicId: Long,
    @SerialName("topic_slug") val topicSlug: String? = null,
)

@Serializable
data class DiscourseUserActionsResponse(
    @SerialName("user_actions") val userActions: List<DiscourseUserAction> = emptyList(),
)

@Serializable
data class DiscourseUserAction(
    val excerpt: String = "",
    @SerialName("created_at") val createdAt: String,
    @SerialName("avatar_template") val avatarTemplate: String = "",
    val slug: String = "",
    @SerialName("topic_id") val topicId: Long,
    @SerialName("post_number") val postNumber: Int = 1,
    @SerialName("post_id") val postId: Long? = null,
    val title: String = "",
    val username: String,
    val name: String? = null,
)

/**
 * `POST /posts.json` response.
 *
 * Discourse returns the created post at the top level
 * (`posts_controller.rb` assigns `json_obj = json_obj[:post]`), but a moderated site answers
 * `{action: "enqueued", pending_count, pending_post}` instead of a post. Both shapes are decoded
 * here and [isEnqueued] tells the connector which one it got, mirroring CFluxDo's
 * `PostEnqueuedException` (`_posts.dart:38-44`).
 */
@Serializable
data class DiscourseCreatePostResponse(
    val id: Long? = null,
    @SerialName("topic_id") val topicId: Long? = null,
    @SerialName("post_number") val postNumber: Int? = null,
    /** `"enqueued"` when the post was queued for moderation; null on a published post. */
    val action: String? = null,
    @SerialName("pending_count") val pendingCount: Int? = null,
    /** Some sites wrap the created post under `post`. */
    val post: DiscourseCreatedPost? = null,
) {
    val isEnqueued: Boolean get() = action == "enqueued"

    val createdPostId: Long? get() = post?.id ?: id

    val createdTopicId: Long? get() = post?.topicId ?: topicId

    val createdPostNumber: Int? get() = post?.postNumber ?: postNumber
}

/** The post object a create call may nest under `post`. */
@Serializable
data class DiscourseCreatedPost(
    val id: Long? = null,
    @SerialName("topic_id") val topicId: Long? = null,
    @SerialName("post_number") val postNumber: Int? = null,
)

/**
 * `PUT /posts/{id}.json` answer.
 *
 * Discourse wraps the updated post under `post`; the envelope is tolerant because an older
 * site (or a plugin) may return the post fields at the top level instead. Only the fields the
 * editor needs are modelled — a missing `post` object still decodes to a successful update,
 * since the HTTP status already proved the write.
 */
@Serializable
data class DiscourseUpdatePostResponse(
    val post: DiscourseUpdatedPost? = null,
    /** Fallback when a site answers with the post fields unwrapped. */
    val id: Long? = null,
    val raw: String? = null,
    val cooked: String? = null,
) {
    val updatedPost: DiscourseUpdatedPost?
        get() = post ?: id?.let { DiscourseUpdatedPost(id = it, raw = raw, cooked = cooked) }
}

/** The subset of `PostSerializer` an in-place edit needs to confirm. */
@Serializable
data class DiscourseUpdatedPost(
    val id: Long? = null,
    val raw: String? = null,
    val cooked: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val version: Int? = null,
)

@Serializable
data class DiscourseUploadResponse(
    val id: Long,
    val url: String,
    @SerialName("short_url") val shortUrl: String? = null,
    @SerialName("short_path") val shortPath: String? = null,
    @SerialName("original_filename") val originalFilename: String = "",
    @SerialName("content_type") val contentType: String? = null,
    val filesize: Long = 0,
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("thumbnail_width") val thumbnailWidth: Int? = null,
    @SerialName("thumbnail_height") val thumbnailHeight: Int? = null,
    @SerialName("retain_hours") val retainHours: String? = null,
)
