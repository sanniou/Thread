package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Poll payload serialized on a post by `plugins/poll` (`PollSerializer`).
 *
 * Verified against Discourse `plugins/poll/app/serializers/poll_serializer.rb`:
 * - `type`: `regular` | `multiple` | `number`
 * - `status`: `open` | `closed`
 * - `options[].id` is the option **digest** (a string), not a number, and is what
 *   `PUT /polls/vote` expects in `options[]`
 * - `options[].votes` is only serialized when the reader may see results
 * - `voters` is the total vote count (`voters_count + anonymous_voters`)
 * - `close` is the close timestamp; `title` is the poll's optional title
 */
@Serializable
data class DiscoursePollDto(
    val id: Long? = null,
    val name: String,
    val type: String = "regular",
    val status: String = "open",
    val results: String? = null,
    val title: String? = null,
    val close: String? = null,
    val min: Int? = null,
    val max: Int? = null,
    val step: Int? = null,
    val voters: Long = 0,
    @SerialName("chart_type")
    val chartType: String? = null,
    val options: List<DiscoursePollOptionDto> = emptyList(),
) {
    val isMultiSelect: Boolean get() = type == "multiple" || type == "number"
    val isClosed: Boolean get() = status == "closed"
}

@Serializable
data class DiscoursePollOptionDto(
    val id: String = "",
    val html: String = "",
    val votes: Long? = null,
)

/** `{ "poll": {...}, "vote": ["digest"] }` from `PUT /polls/vote`. */
@Serializable
data class DiscoursePollVoteResponse(
    val poll: DiscoursePollDto? = null,
    val vote: List<String> = emptyList(),
)

/** One aggregated reaction on a post (`discourse-reactions` post serializer). */
@Serializable
data class DiscourseReactionDto(
    val id: String = "",
    val type: String? = null,
    val count: Long = 0,
)

/** The signed-in reader's own reaction (`current_user_reaction`). */
@Serializable
data class DiscourseCurrentReactionDto(
    val id: String = "",
    val type: String? = null,
    @SerialName("can_undo")
    val canUndo: Boolean? = null,
)

/** One accepted answer returned by `POST /solution/accept` (`AcceptedAnswerSerializer`). */
@Serializable
data class DiscourseAcceptedAnswerDto(
    val id: Long,
    @SerialName("post_number")
    val postNumber: Int = 0,
)
