package ai.saniou.thread.domain.model.inbox

import kotlin.time.Instant

/**
 * One server notification.
 *
 * [typeId] keeps the source's numeric type (Discourse notification ids 1..43, 800s, 900s) so the
 * UI can name a known kind and still degrade gracefully on an unknown one.
 */
data class NotificationItem(
    val id: String,
    val typeId: Int,
    val read: Boolean,
    val highPriority: Boolean = false,
    val createdAt: Instant,
    val topicId: String? = null,
    val postNumber: Int? = null,
    val slug: String? = null,
    val title: String? = null,
    val actorUsername: String? = null,
    val actorAvatar: String? = null,
    /**
     * Chat destination ids, present only when the notification payload carries them.
     *
     * Discourse chat notifications write `chat_channel_id` (and sometimes a message/thread
     * id) into `data`; a non-chat notification leaves these null instead of borrowing a
     * topic id that would open the wrong page.
     */
    val chatChannelId: String? = null,
    val chatMessageId: String? = null,
    val chatThreadId: String? = null,
    /**
     * Canonical page for this notification, when the source can build one from real
     * payload fields (Discourse: `{base}/t/{slug}/{topicId}[/{postNumber}]`). Null means
     * the source did not report an addressable page.
     */
    val canonicalUrl: String? = null,
    /** Opaque connector payload (`data` object, flattened to strings). */
    val data: Map<String, String> = emptyMap(),
)

/**
 * One notification page. [unreadCount] is the number of unread items visible in this page when the
 * server does not report an authoritative total.
 */
data class NotificationPage(
    val items: List<NotificationItem> = emptyList(),
    val total: Int = 0,
    val seenNotificationId: String? = null,
    val nextPage: Int? = null,
    val unreadCount: Int = 0,
) {
    val isEmpty: Boolean get() = items.isEmpty()
}
