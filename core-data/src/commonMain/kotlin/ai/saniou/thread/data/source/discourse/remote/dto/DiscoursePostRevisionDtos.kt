package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * `PostRevisionSerializer` payload (`GET /posts/{id}/revisions/{version}.json`).
 *
 * The navigation fields are the server's own neighbours, so the sheet never guesses which
 * version came before. `body_changes` is the plugin's `Hash#diff` result: `inline` is the
 * single-column HTML with `<ins>/<del>`, the two `side_by_side*` variants are the desktop
 * comparison.
 */
@Serializable
data class DiscoursePostRevisionDto(
    @SerialName("post_id")
    val postId: Long? = null,
    @SerialName("first_revision")
    val firstRevision: Int = 1,
    @SerialName("previous_revision")
    val previousRevision: Int? = null,
    @SerialName("current_revision")
    val currentRevision: Int = 1,
    @SerialName("next_revision")
    val nextRevision: Int? = null,
    @SerialName("last_revision")
    val lastRevision: Int = 1,
    @SerialName("current_version")
    val currentVersion: Int = 1,
    @SerialName("version_count")
    val versionCount: Int = 1,
    val username: String = "",
    @SerialName("display_username")
    val displayUsername: String? = null,
    @SerialName("acting_user_name")
    val actingUserName: String? = null,
    @SerialName("avatar_template")
    val avatarTemplate: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("edit_reason")
    val editReason: String? = null,
    @SerialName("previous_hidden")
    val previousHidden: Boolean = false,
    @SerialName("current_hidden")
    val currentHidden: Boolean = false,
    @SerialName("can_edit")
    val canEdit: Boolean = false,
    @SerialName("diff_error")
    val diffError: Boolean = false,
    @SerialName("body_changes")
    val bodyChanges: DiscourseRevisionBodyChangesDto? = null,
    @SerialName("title_changes")
    val titleChanges: JsonElement? = null,
    @SerialName("tags_changes")
    val tagsChanges: JsonElement? = null,
    @SerialName("category_id_changes")
    val categoryIdChanges: JsonElement? = null,
    @SerialName("reply_to_post_number_changes")
    val replyToPostNumberChanges: JsonElement? = null,
    @SerialName("wiki_changes")
    val wikiChanges: JsonElement? = null,
    @SerialName("locale_changes")
    val localeChanges: JsonElement? = null,
)

@Serializable
data class DiscourseRevisionBodyChangesDto(
    val inline: String? = null,
    @SerialName("side_by_side")
    val sideBySide: String? = null,
    @SerialName("side_by_side_markdown")
    val sideBySideMarkdown: String? = null,
)

/**
 * Reads one `Hash#diff` field.
 *
 * Discourse serializes a change either as `[previous, current]` (most fields) or as
 * `{previous: …, current: …}` (body changes); both shapes are accepted, and an absent value
 * stays `null` instead of inventing an empty string.
 */
internal fun JsonElement?.toRevisionChange(): Pair<String?, String?>? {
    val element = this ?: return null
    return when (element) {
        is kotlinx.serialization.json.JsonArray -> {
            if (element.size < 2) return null
            element[0].asText() to element[1].asText()
        }

        is JsonObject -> {
            element["previous"].asText() to element["current"].asText()
        }

        else -> null
    }
}

private fun JsonElement?.asText(): String? {
    val primitive = (this as? JsonPrimitive) ?: return null
    return primitive.contentOrNull?.takeIf(String::isNotEmpty)
}

/** `discourse-ai` `/discourse-ai/summarization/t/{id}` envelope. */
@Serializable
data class DiscourseTopicSummaryEnvelopeDto(
    @SerialName("ai_topic_summary")
    val summary: DiscourseTopicSummaryDto? = null,
)

/**
 * The plugin's `TopicSummarySerializer`.
 *
 * `done == false` means the answer is still streaming through MessageBus; `error`/`message`
 * are the plugin's own failure frame and must be surfaced instead of an empty summary.
 */
@Serializable
data class DiscourseTopicSummaryDto(
    @SerialName("summarized_text")
    val text: String? = null,
    val algorithm: String? = null,
    val outdated: Boolean = false,
    @SerialName("can_regenerate")
    val canRegenerate: Boolean = false,
    @SerialName("new_posts_since_summary")
    val newPostsSinceSummary: Int = 0,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    val done: Boolean = true,
    val error: Boolean = false,
    val message: String? = null,
)
