package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNotificationsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.model.inbox.NotificationItem
import ai.saniou.thread.domain.model.inbox.NotificationPage
import ai.saniou.thread.domain.source.NotificationConnector

/** Discourse notifications: paged list, recent slice, read state and unread count. */
class DiscourseNotificationConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : NotificationConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun getNotifications(page: Int, limit: Int): Result<NotificationPage> =
        discourseCall {
            context.api.getNotifications(
                page = page,
                limit = limit,
                recent = null,
                silent = null,
            )
        }.map { it.toDomainPage(nextPage = if (it.notifications.size >= limit) page + 1 else null) }

    override suspend fun getRecentNotifications(limit: Int, silent: Boolean): Result<NotificationPage> =
        discourseCall {
            context.api.getNotifications(
                limit = limit,
                recent = true,
                silent = silent.takeIf { it },
            )
        }.map { it.toDomainPage(nextPage = null) }

    override suspend fun markRead(id: String?): Result<Unit> = discourseCall {
        context.api.markNotificationsRead(id = id?.toLongOrNull())
    }.map { }

    override suspend fun unreadCount(): Result<Int> = discourseCall {
        context.api.getNotifications(
            limit = UNREAD_SCAN_LIMIT,
            recent = true,
            silent = true,
        )
    }.map { page -> page.notifications.count { !it.read } }

    private fun DiscourseNotificationsResponse.toDomainPage(
        nextPage: Int?,
    ): NotificationPage {
        val items: List<NotificationItem> = notifications.map { it.toDomain(context.baseUrl) }
        return NotificationPage(
            items = items,
            total = totalRowsNotifications,
            seenNotificationId = seenNotificationId?.toString(),
            nextPage = nextPage,
            unreadCount = items.count { !it.read },
        )
    }

    private companion object {
        const val UNREAD_SCAN_LIMIT = 60
    }
}
