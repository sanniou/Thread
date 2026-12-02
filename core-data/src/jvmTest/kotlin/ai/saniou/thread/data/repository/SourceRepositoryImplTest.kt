package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class SourceRepositoryImplTest {
    @Test
    fun aggregatedFeedFiltersCapabilitiesAndRequestedSourceIds() = runBlocking {
        val alpha = source("alpha", topic("alpha", "1", createdAt = 10))
        val beta = source("beta", topic("beta", "2", createdAt = 20))
        val disabledAggregation = source(
            "gamma",
            topic("gamma", "3", createdAt = 30),
            capabilities = SourceCapabilities(supportsFeedAggregation = false),
        )
        val catalog = TestSourceCatalog(
            descriptors = listOf(descriptor("alpha"), descriptor("beta"), descriptor("gamma")),
            sources = listOf(alpha, beta, disabledAggregation),
        )
        val repository = SourceRepositoryImpl(catalog)

        val all = repository.getAggregatedFeed(page = 1).getOrThrow()
        assertEquals(listOf("2", "1"), all.topics.map(Topic::id))
        assertEquals(emptyList(), all.failures)
        assertEquals(false, all.hasMore)

        val onlyAlpha = repository.getAggregatedFeed(page = 2, sourceIds = setOf("alpha")).getOrThrow()
        assertEquals(listOf("1"), onlyAlpha.topics.map(Topic::id))
        assertEquals(false, onlyAlpha.hasMore)

        val none = repository.getAggregatedFeed(page = 1, sourceIds = setOf("gamma")).getOrThrow()
        assertTrue(none.topics.isEmpty())
        assertEquals(false, none.hasMore)
    }

    @Test
    fun duplicateTopicsAreCollapsedAndAnyNextCursorMarksMore() = runBlocking {
        val duplicate = topic("alpha", "1", createdAt = 10)
        val alpha = TestSource(
            id = "alpha",
            feedPage = {
                Result.success(PagedResult(listOf(duplicate, topic("alpha", "2", createdAt = 20)), nextCursor = "2"))
            },
        )
        val beta = TestSource(
            id = "beta",
            feedPage = { Result.success(PagedResult(listOf(duplicate))) },
        )
        val repository = SourceRepositoryImpl(
            TestSourceCatalog(
                descriptors = listOf(descriptor("alpha"), descriptor("beta")),
                sources = listOf(alpha, beta),
            )
        )

        val page = repository.getAggregatedFeed(page = 1).getOrThrow()

        assertEquals(listOf("2", "1"), page.topics.map(Topic::id))
        assertEquals(true, page.hasMore)
    }

    @Test
    fun partialFailureReturnsSuccessfulTopicsPlusTypedFailures() = runBlocking {
        val ok = TestSource(
            id = "ok",
            feedPage = { Result.success(PagedResult(listOf(topic("ok", "1", createdAt = 1)))) },
        )
        val broken = TestSource(
            id = "broken",
            name = "Broken Source",
            feedPage = { Result.failure(IllegalStateException("HTTP 503")) },
        )
        val repository = SourceRepositoryImpl(
            TestSourceCatalog(
                descriptors = listOf(descriptor("ok"), descriptor("broken")),
                sources = listOf(ok, broken),
            )
        )

        val page = repository.getAggregatedFeed(page = 1).getOrThrow()

        assertEquals(listOf("1"), page.topics.map(Topic::id))
        val failure = page.failures.single()
        assertEquals("broken", failure.sourceId)
        assertEquals("Broken Source", failure.sourceName)
        assertEquals("HTTP 503", failure.message)
    }

    @Test
    fun allSourcesFailingProducesFailureWithCombinedMessage() = runBlocking {
        val first = TestSource(
            id = "first",
            name = "First",
            feedPage = { Result.failure(IllegalStateException("offline")) },
        )
        val second = TestSource(
            id = "second",
            name = "Second",
            feedPage = { Result.failure(IllegalStateException("timeout")) },
        )
        val repository = SourceRepositoryImpl(
            TestSourceCatalog(
                descriptors = listOf(descriptor("first"), descriptor("second")),
                sources = listOf(first, second),
            )
        )

        val error = assertFailsWith<IllegalStateException> {
            repository.getAggregatedFeed(page = 1).getOrThrow()
        }
        assertTrue(error.message.orEmpty().contains("First: offline"))
        assertTrue(error.message.orEmpty().contains("Second: timeout"))
    }

    @Test
    fun nonPositivePageIsRejectedBeforeCallingAnySource() = runBlocking {
        val source = source("alpha", topic("alpha", "1", createdAt = 1))
        val repository = SourceRepositoryImpl(
            TestSourceCatalog(descriptors = listOf(descriptor("alpha")), sources = listOf(source)),
        )

        assertFailsWith<IllegalArgumentException> { repository.getAggregatedFeed(page = 0) }
        assertFailsWith<IllegalArgumentException> { repository.getAggregatedFeed(page = -1) }
        Unit
    }

    @Test
    fun availableSourcesAndLookupReflectTheLiveCatalog() = runBlocking {
        val alpha = source("alpha", topic("alpha", "1", createdAt = 1))
        val catalog = TestSourceCatalog(
            descriptors = listOf(descriptor("alpha")),
            sources = listOf(alpha),
        )
        val repository = SourceRepositoryImpl(catalog)

        assertEquals(listOf("alpha"), repository.getAvailableSources().map { it.id })
        assertEquals(listOf("alpha"), repository.observeAvailableSources().first().map { it.id })
        assertSame(alpha, repository.getSource("alpha"))
        assertEquals(null, repository.getSource("missing"))
    }

    private fun source(id: String, topic: Topic, capabilities: SourceCapabilities = SourceCapabilities()) =
        TestSource(
            id = id,
            name = id,
            capabilitiesValue = capabilities,
            feedPage = { Result.success(PagedResult(listOf(topic))) },
        )

    private fun descriptor(id: String) = SourceDescriptor(id, SourceType.NMB, id)

    private fun topic(sourceId: String, id: String, createdAt: Long) = Topic(
        id = id,
        channelId = "4",
        channelName = "Channel",
        title = "Topic $id",
        content = "content",
        summary = "summary",
        author = Author("author", "Author"),
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        commentCount = 0,
        sourceId = sourceId,
        sourceName = sourceId,
        sourceUrl = "https://forum.test/t/$id",
    )
}
