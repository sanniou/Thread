package ai.saniou.thread.domain.model

import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceCapabilitiesTest {
    @Test
    fun defaultSourceSupportsOnlyBasicPagination() {
        val capabilities = SourceCapabilities.Default

        assertTrue(capabilities.supportsPagination)
        assertTrue(capabilities.supportsChannelCatalog)
        assertTrue(capabilities.supportsFeedAggregation)
        assertFalse(capabilities.hasSubComments)
        assertFalse(capabilities.hasUpvote)
        assertFalse(capabilities.hasPoll)
        assertFalse(capabilities.supportsPollCreation)
        assertFalse(capabilities.supportsFeedFilters)
        assertFalse(capabilities.supportsTopicWindow)
        assertFalse(capabilities.supportsNotifications)
        assertFalse(capabilities.supportsServerBookmarks)
        assertFalse(capabilities.supportsServerDrafts)
        assertFalse(capabilities.supportsPostActions)
        assertFalse(capabilities.supportsUploadLookup)
        assertFalse(capabilities.supportsUserProfile)
        assertFalse(capabilities.supportsUserBadges)
        assertFalse(capabilities.supportsFollowLists)
        assertFalse(capabilities.supportsInvites)
        assertFalse(capabilities.supportsChat)
        assertFalse(capabilities.supportsPrivateMessages)
    }

    @Test
    fun connectorCanDeclareOptionalFeaturesWithoutSourceSpecificDomainTypes() {
        val capabilities = SourceCapabilities(
            supportsTopicCreation = false,
            supportsReplies = true,
            supportsUserContent = true,
            supportsLogin = true,
            commentPageSize = 30,
            hasSubComments = true,
            hasUpvote = true,
            hasJumpPage = true,
        )

        assertTrue(capabilities.supportsPagination)
        assertFalse(capabilities.supportsTopicCreation)
        assertTrue(capabilities.supportsReplies)
        assertTrue(capabilities.supportsUserContent)
        assertTrue(capabilities.supportsLogin)
        assertTrue(capabilities.commentPageSize == 30)
        assertTrue(capabilities.hasSubComments)
        assertTrue(capabilities.hasUpvote)
        assertTrue(capabilities.hasJumpPage)
    }

    @Test
    fun theAttachmentLimitFollowsTheDeclaredCapability() {
        assertEquals(0, SourceCapabilities.Default.attachmentLimit)

        val single = SourceCapabilities(supportsAttachments = true, hasSubComments = false)
        assertEquals(1, single.attachmentLimit)

        val multi = SourceCapabilities(
            supportsAttachments = true,
            supportsMultipleAttachments = true,
            maxAttachmentsPerPost = 10,
        )
        assertEquals(10, multi.attachmentLimit)

        // A single-file source ignores a larger declared number: one file is the promise.
        val singleWithNumber = SourceCapabilities(
            supportsAttachments = true,
            maxAttachmentsPerPost = 4,
        )
        assertEquals(1, singleWithNumber.attachmentLimit)
    }

    @Test
    fun feedFilterPromiseIsDerivedFromTheDeclaredFeedSet() {
        assertFalse(SourceCapabilities.Default.supportsFeedFilters)

        val latestWithSort = SourceCapabilities(
            feed = FeedCapabilities.LatestOnly.copy(supportsSort = true),
        )
        assertTrue(latestWithSort.supportsFeedFilters)

        val moreFilters = SourceCapabilities(
            feed = FeedCapabilities(filters = setOf(FeedFilter.LATEST, FeedFilter.HOT)),
        )
        assertTrue(moreFilters.supportsFeedFilters)
    }
}
