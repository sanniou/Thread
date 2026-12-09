package ai.saniou.thread.feature.dialect

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The capability matrix that decides which chips and sort options a source sees.
 * Every expectation is driven by the declared [FeedCapabilities], never by a
 * source id or a login flag.
 */
class FeedDialectTest {

    @Test
    fun latestOnlySourceGetsOnlyTheDefaultFilterAndSort() {
        val dialect = feedDialect(SourceCapabilities(feed = FeedCapabilities.LatestOnly))

        assertEquals(listOf(FeedFilterKind.Latest), dialect.filters)
        assertEquals(listOf(FeedSort.LatestActivity), dialect.sorts)
    }

    @Test
    fun declaredFilterSetDrivesTheChips() {
        val capabilities = SourceCapabilities(
            feed = FeedCapabilities(
                filters = setOf(FeedFilter.LATEST, FeedFilter.HOT, FeedFilter.TOP),
            ),
        )

        val dialect = feedDialect(capabilities)

        // Every declared domain filter now has a chip; an undeclared one (UNREAD) has none.
        assertEquals(
            listOf(FeedFilterKind.Latest, FeedFilterKind.Hot, FeedFilterKind.Top),
            dialect.filters,
        )
        assertEquals(listOf(FeedSort.LatestActivity), dialect.sorts)
    }

    @Test
    fun sortOptionsRequireTheSortAxis() {
        val withSort = SourceCapabilities(
            feed = FeedCapabilities.LatestOnly.copy(supportsSort = true),
        )

        assertEquals(FeedSort.entries, feedDialect(withSort).sorts)
    }

    @Test
    fun aLatestOnlySourceStillAdvertisesOnlyItsOwnChip() {
        // “关注” is not a filter any more: Tieba serves it as its own trend tab, which the feed
        // offers as a scope chip instead. A latest-only source therefore has exactly one chip.
        val loggedIn = SourceCapabilities(
            supportsLogin = true,
            supportsTopicTracking = true,
            feed = FeedCapabilities.LatestOnly,
        )

        assertEquals(listOf(FeedFilterKind.Latest), feedDialect(loggedIn).filters)
    }

    @Test
    fun everyAdvertisedChipMapsToItsDomainFilter() {
        // The product vocabulary and the connector vocabulary are 1:1, so no chip can exist
        // without a real request behind it.
        assertEquals(FeedFilter.LATEST, FeedFilterKind.Latest.toDomainFeedFilter())
        assertEquals(FeedFilter.NEW, FeedFilterKind.New.toDomainFeedFilter())
        assertEquals(FeedFilter.UNREAD, FeedFilterKind.Unread.toDomainFeedFilter())
        assertEquals(FeedFilter.UNSEEN, FeedFilterKind.Unseen.toDomainFeedFilter())
        assertEquals(FeedFilter.HOT, FeedFilterKind.Hot.toDomainFeedFilter())
        assertEquals(FeedFilter.TOP, FeedFilterKind.Top.toDomainFeedFilter())
    }
}
