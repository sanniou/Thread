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

@Serializable
data class DiscourseCreatePostResponse(
    val id: Long,
    @SerialName("topic_id") val topicId: Long,
    @SerialName("post_number") val postNumber: Int,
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
