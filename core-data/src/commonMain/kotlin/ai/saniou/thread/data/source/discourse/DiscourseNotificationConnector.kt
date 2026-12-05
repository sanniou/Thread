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
                // The server pages by `offset`, never by `page`; page 2+ used to re-serve page 1.
                // The first page omits it, exactly like the reference client's first call.
                offset = (page * limit).takeIf { it > 0 },
                limit = limit,
                recent = null,
                silent = null,
            )
        }.map { it.toDomainPage(nextPage = it.nextPageOf(page, limit)) }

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

    /**
     * Next page index, or null on the last page.
     *
     * The server states its own position: `load_more_notifications` is present exactly while more
     * rows exist, and `total_rows_notifications` bounds the page count. Only when the payload
     * carries neither (an older or sliced response) does "a full page means more" apply.
     */
    private fun DiscourseNotificationsResponse.nextPageOf(page: Int, limit: Int): Int? {
        // The server states its own position; trust it before any local heuristic.
        val moreFlag = loadMoreNotifications
        if (moreFlag != null) return if (moreFlag.isBlank()) null else page + 1
        val total = totalRowsNotifications.takeIf { it > 0 }
        if (total != null) return if ((page + 1) * limit >= total) null else page + 1
        // Neither field present (an older or sliced payload): a short page is the only signal left.
        return if (notifications.size >= limit) page + 1 else null
    }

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
