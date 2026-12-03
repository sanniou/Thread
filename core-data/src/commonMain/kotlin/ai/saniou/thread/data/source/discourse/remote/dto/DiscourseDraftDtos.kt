package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class DiscourseDraftsResponse(
    val drafts: List<DiscourseDraft> = emptyList(),
    @SerialName("has_more")
    val hasMore: Boolean = false,
)

@Serializable
data class DiscourseDraft(
    @SerialName("draft_key")
    val draftKey: String = "",
    /** Composer payload: an object on some serializers, a JSON string on others. */
    val data: JsonElement? = null,
    @SerialName("draft_sequence")
    val draftSequence: Int = 0,
    val title: String? = null,
    val excerpt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    val username: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    val archetype: String? = null,
)

@Serializable
data class DiscourseDraftResponse(
    val draft: JsonElement? = null,
    @SerialName("draft_sequence")
    val draftSequence: Int = 0,
)

@Serializable
data class DiscourseDraftSaveResponse(
    @SerialName("draft_sequence")
    val draftSequence: Int = 0,
)
