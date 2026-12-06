package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.repository.ContentBlockRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The v2 block filter: one cache, one matcher, a loud-but-safe failure mode.
 *
 * The rows here are the shapes the other surfaces pass in: a thread floor (source + channel +
 * topic), a feed row (source only), a search hit (source + body) and an inbox row (author only).
 * A rule that fires for one surface must fire for all of them, which is exactly what the old
 * top-level-only filtering did not do.
 */
class DomainContentBlockFilterV2Test {

    private class FakeRules(var stored: List<ContentBlock> = emptyList()) : ContentBlockRepository {
        var failReads = false
        var failWrites = false

        override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(stored)

        override suspend fun getBlocks(): List<ContentBlock> {
            if (failReads) error("database unavailable")
            return stored
        }

        override suspend fun addKeywordRule(
            keywords: List<String>,
            scope: ContentBlockScope,
        ): ContentBlock {
            if (failWrites) error("database unavailable")
            val rule = ContentBlock(
                id = (stored.size + 1).toLong(),
                type = ContentBlockType.KEYWORD,
                keywords = keywords,
                scope = scope,
            )
            stored = stored + rule
            return rule
        }

        override suspend fun addUserRule(
            userId: String?,
            userName: String?,
            scope: ContentBlockScope,
        ): ContentBlock {
            if (failWrites) error("database unavailable")
            val rule = ContentBlock(
                id = (stored.size + 1).toLong(),
                type = ContentBlockType.USER,
                userId = userId,
                userName = userName,
                scope = scope,
            )
            stored = stored + rule
            return rule
        }

        override suspend fun removeBlock(id: Long) {
            stored = stored.filterNot { it.id == id }
        }

        override suspend fun clearBlocks() {
            stored = emptyList()
        }
    }

    @Test
    fun aUserRuleHidesTheSameAuthorOnEverySurface() = runTest {
        val filter = DomainContentBlockFilterV2(
            FakeRules(listOf(ContentBlock(id = 1, type = ContentBlockType.USER, userId = "a1"))),
        )
        assertTrue(filter.refresh())

        assertNotNull(filter.hiddenReason(text = "正文", userId = "a1", sourceId = "discourse"))
        // Feed row: the author is known but no topic/channel is.
        assertNotNull(filter.hiddenReason(text = null, userId = "a1", sourceId = "discourse"))
        // Inbox row: only the actor name survives the mapping.
        assertNull(filter.hiddenReason(text = null, userId = null, userName = "a1"))
        assertNull(filter.hiddenReason(text = "正文", userId = "a2", sourceId = "discourse"))
    }

    @Test
    fun aKeywordRuleNeedsTheWholeBody() = runTest {
        val filter = DomainContentBlockFilterV2(
            FakeRules(
                listOf(
                    ContentBlock(
                        id = 1,
                        type = ContentBlockType.KEYWORD,
                        keywords = listOf("剧透", "结局"),
                    ),
                ),
            ),
        )
        filter.refresh()

        assertNotNull(filter.hiddenReason(text = "剧透 结局", sourceId = "discourse"))
        assertNull(filter.hiddenReason(text = "剧透", sourceId = "discourse"))
    }

    @Test
    fun aScopedRuleOnlyFiresInsideItsScope() = runTest {
        val filter = DomainContentBlockFilterV2(
            FakeRules(
                listOf(
                    ContentBlock(
                        id = 1,
                        type = ContentBlockType.USER,
                        userId = "a1",
                        scope = ContentBlockScope.channel("discourse", "12"),
                    ),
                ),
            ),
        )
        filter.refresh()

        assertNotNull(
            filter.hiddenReason(text = null, userId = "a1", sourceId = "discourse", channelId = "12"),
        )
        assertNull(
            filter.hiddenReason(text = null, userId = "a1", sourceId = "discourse", channelId = "13"),
        )
    }

    @Test
    fun anUnreadableRuleTableHidesNothing() = runTest {
        val rules = FakeRules(listOf(ContentBlock(id = 1, type = ContentBlockType.USER, userId = "a1")))
            .apply { failReads = true }
        val filter = DomainContentBlockFilterV2(rules)

        assertFalse(filter.refresh(), "the first read failed")
        assertNull(filter.hiddenReason(text = null, userId = "a1"), "unknown rules must not hide")

        rules.failReads = false
        assertTrue(filter.refresh())
        assertNotNull(filter.hiddenReason(text = null, userId = "a1"))
    }

    @Test
    fun aFailedReReadKeepsThePreviousRules() = runTest {
        val rules = FakeRules(listOf(ContentBlock(id = 1, type = ContentBlockType.USER, userId = "a1")))
        val filter = DomainContentBlockFilterV2(rules)
        filter.refresh()

        rules.failReads = true
        assertFalse(filter.refresh(), "the re-read failed")
        assertNotNull(
            filter.hiddenReason(text = null, userId = "a1"),
            "a transient read error must not un-hide rows mid-session",
        )
    }

    @Test
    fun addingARuleGoesThroughTheOneRepositoryAndUpdatesTheCache() = runTest {
        val rules = FakeRules()
        val filter = DomainContentBlockFilterV2(rules)

        assertTrue(filter.addUserRule(userId = "a1", userName = null))
        assertEquals(1, filter.rules?.size)
        assertNotNull(filter.hiddenReason(text = null, userId = "a1"))

        assertTrue(filter.addKeywordRule(listOf("剧透")))
        assertNotNull(filter.hiddenReason(text = "剧透", sourceId = "discourse"))
    }

    @Test
    fun aFailedWriteLeavesTheCacheAlone() = runTest {
        val rules = FakeRules().apply { failWrites = true }
        val filter = DomainContentBlockFilterV2(rules)
        filter.refresh()

        assertFalse(filter.addUserRule(userId = "a1", userName = null))
        assertNull(filter.hiddenReason(text = null, userId = "a1"))
    }

    @Test
    fun anUnsupportedFilterIsTheNoOpOne() = runTest {
        assertFalse(DomainContentBlockFilterV2.Unsupported.refresh())
        assertNull(DomainContentBlockFilterV2.Unsupported.hiddenReason(text = "x", userId = "a1"))
    }
}
