package ai.saniou.thread.ui.app

import ai.saniou.thread.ui.shell.ThreadDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Pins the rail badge boundary: 消息 and 版块 publish their persisted totals, 动态 publishes
 * none.
 *
 * The reader article cache does persist unread rows of its own (`ArticleEntity.isRead`,
 * counted per source by `getArticleCounts` and aggregated by `getReaderCacheStats`), but those
 * rows are not the ones the 动态 connector query returns; only the separate `TimelineItem`
 * timeline merges them. The map therefore has no 动态 key for any input — the cache's count
 * has no path into a badge.
 */
class ThreadRailUnreadBadgesTest {

    @Test
    fun inboxAndChannelsKeepTheirRealTotals() {
        val badges = threadRailUnreadBadges(inboxUnread = 3, channelsUnread = 7)

        assertEquals(3, badges[ThreadDestination.Inbox])
        assertEquals(7, badges[ThreadDestination.Channels])
        assertEquals(
            setOf(ThreadDestination.Inbox, ThreadDestination.Channels),
            badges.keys,
        )
    }

    @Test
    fun dynamicNeverCarriesABadge() {
        val badges = threadRailUnreadBadges(inboxUnread = 3, channelsUnread = 7)

        assertFalse(ThreadDestination.Feed in badges)
        assertEquals(null, badges[ThreadDestination.Feed])
    }

    @Test
    fun aZeroTotalPaintsNoBadge() {
        assertEquals(emptyMap(), threadRailUnreadBadges(inboxUnread = 0, channelsUnread = 0))
    }
}
