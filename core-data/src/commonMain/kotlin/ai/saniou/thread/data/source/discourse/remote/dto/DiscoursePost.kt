package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscoursePost(
    val id: Long,
    val name: String? = null,
    val username: String = "",
    @SerialName("avatar_template")
    val avatarTemplate: String = "",
    @SerialName("cooked")
    val cooked: String = "", // HTML content
    @SerialName("raw")
    val raw: String? = null,
    @SerialName("excerpt")
    val excerpt: String? = null,
    @SerialName("created_at")
    val createdAt: String = "",
    @SerialName("updated_at")
    val updatedAt: String? = null,
    @SerialName("post_number")
    val postNumber: Int = 1,
    @SerialName("reply_to_post_number")
    val replyToPostNumber: Int? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("topic_slug")
    val topicSlug: String? = null,
    @SerialName("reply_count")
    val replyCount: Int = 0,
    @SerialName("quote_count")
    val quoteCount: Int = 0,
    val reads: Int = 0,
    val score: Double? = null,
    val yours: Boolean = false,
    val bookmarked: Boolean = false,
    val hidden: Boolean = false,
    val deleted: Boolean = false,
    val admin: Boolean = false,
    val moderator: Boolean = false,
    @SerialName("trust_level")
    val trustLevel: Int? = null,
    @SerialName("can_edit")
    val canEdit: Boolean = false,
    @SerialName("can_delete")
    val canDelete: Boolean = false,
    @SerialName("can_recover")
    val canRecover: Boolean = false,
    @SerialName("can_flag")
    val canFlag: Boolean = false,
    @SerialName("actions_summary")
    val actionsSummary: List<DiscoursePostActionSummary> = emptyList(),
)

/** One reaction slot of a post (`likes`, `flag`, ...). */
@Serializable
data class DiscoursePostActionSummary(
    val id: Int,
    val count: Int? = null,
    val acted: Boolean? = null,
    @SerialName("can_act")
    val canAct: Boolean? = null,
    @SerialName("can_undo")
    val canUndo: Boolean? = null,
    @SerialName("hidden")
    val hidden: Boolean? = null,
)
