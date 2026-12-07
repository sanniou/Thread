package ai.saniou.thread.v2.dialect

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
class FeedDialectV2Test {

    @Test
    fun latestOnlySourceGetsOnlyTheDefaultFilterAndSort() {
        val dialect = feedDialectV2(SourceCapabilities(feed = FeedCapabilities.LatestOnly))

        assertEquals(listOf(FeedFilterKindV2.Latest), dialect.filters)
        assertEquals(listOf(FeedSortV2.LatestActivity), dialect.sorts)
    }

    @Test
    fun declaredFilterSetDrivesTheChips() {
        val capabilities = SourceCapabilities(
            feed = FeedCapabilities(
                filters = setOf(FeedFilter.LATEST, FeedFilter.HOT, FeedFilter.TOP),
            ),
        )

        val dialect = feedDialectV2(capabilities)

        // Every declared domain filter now has a chip; an undeclared one (UNREAD) has none.
        assertEquals(
            listOf(FeedFilterKindV2.Latest, FeedFilterKindV2.Hot, FeedFilterKindV2.Top),
            dialect.filters,
        )
        assertEquals(listOf(FeedSortV2.LatestActivity), dialect.sorts)
    }

    @Test
    fun sortOptionsRequireTheSortAxis() {
        val withSort = SourceCapabilities(
            feed = FeedCapabilities.LatestOnly.copy(supportsSort = true),
        )

        assertEquals(FeedSortV2.entries, feedDialectV2(withSort).sorts)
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

        assertEquals(listOf(FeedFilterKindV2.Latest), feedDialectV2(loggedIn).filters)
    }

    @Test
    fun everyAdvertisedChipMapsToItsDomainFilter() {
        // The product vocabulary and the connector vocabulary are 1:1, so no chip can exist
        // without a real request behind it.
        assertEquals(FeedFilter.LATEST, FeedFilterKindV2.Latest.toDomainFeedFilter())
        assertEquals(FeedFilter.NEW, FeedFilterKindV2.New.toDomainFeedFilter())
        assertEquals(FeedFilter.UNREAD, FeedFilterKindV2.Unread.toDomainFeedFilter())
        assertEquals(FeedFilter.UNSEEN, FeedFilterKindV2.Unseen.toDomainFeedFilter())
        assertEquals(FeedFilter.HOT, FeedFilterKindV2.Hot.toDomainFeedFilter())
        assertEquals(FeedFilter.TOP, FeedFilterKindV2.Top.toDomainFeedFilter())
    }
}
