package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class DiscourseNotificationsResponse(
    val notifications: List<DiscourseNotification> = emptyList(),
    @SerialName("total_rows_notifications")
    val totalRowsNotifications: Int = 0,
    @SerialName("seen_notification_id")
    val seenNotificationId: Long? = null,
    @SerialName("load_more_notifications")
    val loadMoreNotifications: String? = null,
)

@Serializable
data class DiscourseNotification(
    val id: Long,
    @SerialName("user_id")
    val userId: Long = 0,
    @SerialName("notification_type")
    val notificationType: Int = 0,
    val read: Boolean = false,
    @SerialName("high_priority")
    val highPriority: Boolean = false,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("post_number")
    val postNumber: Int? = null,
    @SerialName("topic_id")
    val topicId: Long? = null,
    val slug: String? = null,
    @SerialName("fancy_title")
    val fancyTitle: String? = null,
    @SerialName("acting_user_avatar_template")
    val actingUserAvatarTemplate: String? = null,
    @SerialName("data")
    val data: JsonElement? = null,
)

/** `{"success":"OK"}` style acknowledgement used by write endpoints without a body contract. */
@Serializable
data class DiscourseBasicResponse(
    val success: JsonElement? = null,
    val id: Long? = null,
)
