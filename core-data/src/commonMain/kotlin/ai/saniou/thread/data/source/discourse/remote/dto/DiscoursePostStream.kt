package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscoursePostStream(
    val posts: List<DiscoursePost> = emptyList(),
    val stream: List<Long>? = null,
)

/** Reply-shaped topic payload used by `/t/{id}/posts.json`-style windows. */
@Serializable
data class DiscourseTopicPostsResponse(
    @SerialName("post_stream")
    val postStream: DiscoursePostStream = DiscoursePostStream(),
    val id: Long? = null,
    val slug: String = "",
    val title: String? = null,
    @SerialName("highest_post_number")
    val highestPostNumber: Int? = null,
    @SerialName("suggested_topics")
    val suggestedTopics: List<DiscourseTopic> = emptyList(),
)
