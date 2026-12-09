package ai.saniou.thread.feature.feed

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedMergeCoordinatorTest {

    private fun item(sourceId: String, id: String) = FeedItem(
        id = "$sourceId:$id",
        sourceId = sourceId,
        sourceName = sourceId,
        channelName = "c",
        title = id,
    )

    private val byId = compareBy<FeedItem> { it.id }

    @Test
    fun unequalSourcePagesKeepLeftoversInPerSourceBuffers() {
        val coordinator = FeedMergeCoordinator(pageSize = 3)
        coordinator.begin("q", listOf("a", "b"), emptyMap())

        coordinator.accept(
            "a",
            Page(
                items = listOf(item("a", "1"), item("a", "2"), item("a", "3")),
                next = PageToken("a2"),
                hasMore = true,
            ),
        )
        coordinator.accept(
            "b",
            Page(items = listOf(item("b", "1"), item("b", "2")), hasMore = false),
        )

        val first = coordinator.drain(byId)
        assertEquals(listOf("a:1", "a:2", "a:3"), first.items.map { it.id })
        assertTrue(first.hasMore, "b still has buffered rows")
        assertEquals(mapOf("a" to PageToken("a2")), first.tokens)

        // b's buffer is not empty, so only a needs another pull.
        assertEquals(listOf("a"), coordinator.targets().map { it.sourceId })
        coordinator.accept(
            "a",
            Page(items = listOf(item("a", "2"), item("a", "4")), hasMore = false),
        )

        val second = coordinator.drain(byId)
        assertEquals(listOf("a:4", "b:1", "b:2"), second.items.map { it.id })
        assertFalse(second.hasMore)
        assertTrue(second.tokens.isEmpty())
    }

    @Test
    fun aFailedSourceKeepsItsTokenForRetry() {
        val coordinator = FeedMergeCoordinator(pageSize = 10)
        coordinator.begin("q", listOf("a"), mapOf("a" to PageToken("a2")))

        coordinator.fail("a")
        assertTrue(coordinator.targets().isEmpty(), "a failure is retried on the next load, not this one")

        coordinator.begin("q", listOf("a"), mapOf("a" to PageToken("a2")))
        assertEquals(PageToken("a2"), coordinator.targets().single().next)
        assertTrue(coordinator.canAdvance())
    }

    @Test
    fun anExplicitRestartDropsOldBuffers() {
        val coordinator = FeedMergeCoordinator(pageSize = 3)
        coordinator.begin("q", listOf("a"), emptyMap())
        coordinator.accept(
            "a",
            Page(items = listOf(item("a", "1"), item("a", "2")), next = PageToken("a2"), hasMore = true),
        )
        assertEquals(2, coordinator.bufferedCount())

        coordinator.begin("q", listOf("a"), emptyMap(), restart = true)

        assertEquals(0, coordinator.bufferedCount())
        assertEquals(null, coordinator.targets().single().next)
        assertFalse(coordinator.targets().single().started)
    }

    @Test
    fun anAppendWithNoTokensStillDrainsRowsBufferedFromAnExhaustedSource() {
        // source 的最后一页比 UI 页大：next == null 但 buffer 里还有行。
        // 这种状态不是“重新开始”，否则下一次 append 会重新拉第一页而丢掉缓冲行。
        val coordinator = FeedMergeCoordinator(pageSize = 2)
        coordinator.begin("q", listOf("a"), emptyMap(), restart = true)
        coordinator.accept(
            "a",
            Page(
                items = listOf(item("a", "1"), item("a", "2"), item("a", "3")),
                next = null,
                hasMore = false,
            ),
        )

        val first = coordinator.drain(byId)
        assertEquals(listOf("a:1", "a:2"), first.items.map { it.id })
        assertTrue(first.hasMore)
        assertTrue(first.tokens.isEmpty(), "an exhausted source has no next token")

        coordinator.begin("q", listOf("a"), first.tokens)

        assertEquals(0, coordinator.targets().size, "the buffered row must be drained, not refetched")
        val second = coordinator.drain(byId)
        assertEquals(listOf("a:3"), second.items.map { it.id })
        assertFalse(second.hasMore)
    }
}
