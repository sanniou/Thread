package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /tag/{tag}/notifications.json` payload.
 *
 * `TagsController#notifications` always renders `tag_notification`; an unset tag answers
 * `notification_level = 1` (regular), so the level is not nullable in this DTO.
 */
@Serializable
data class DiscourseTagNotificationResponse(
    @SerialName("tag_notification")
    val tagNotification: DiscourseTagNotification,
)

@Serializable
data class DiscourseTagNotification(
    val id: Long? = null,
    val name: String = "",
    @SerialName("notification_level")
    val notificationLevel: Int = 1,
)
