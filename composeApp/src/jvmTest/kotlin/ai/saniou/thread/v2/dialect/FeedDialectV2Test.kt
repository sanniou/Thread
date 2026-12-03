package ai.saniou.thread.v2.dialect

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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

        // TOP has no v2 chip; LATEST/HOT do, and UNREAD is not declared.
        assertEquals(listOf(FeedFilterKindV2.Latest, FeedFilterKindV2.Hot), dialect.filters)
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
    fun followingIsNeverAdvertisedWithoutADomainEquivalent() {
        val loggedIn = SourceCapabilities(
            supportsLogin = true,
            supportsTopicTracking = true,
            feed = FeedCapabilities.LatestOnly,
        )

        val dialect = feedDialectV2(loggedIn)

        assertTrue(FeedFilterKindV2.Following !in dialect.filters)
        assertNull(FeedFilterKindV2.Following.toDomainFeedFilter())
    }

    @Test
    fun everyAdvertisedChipMapsToItsDomainFilter() {
        assertEquals(FeedFilter.LATEST, FeedFilterKindV2.Latest.toDomainFeedFilter())
        assertEquals(FeedFilter.HOT, FeedFilterKindV2.Hot.toDomainFeedFilter())
        assertEquals(FeedFilter.UNREAD, FeedFilterKindV2.Unread.toDomainFeedFilter())
    }
}
