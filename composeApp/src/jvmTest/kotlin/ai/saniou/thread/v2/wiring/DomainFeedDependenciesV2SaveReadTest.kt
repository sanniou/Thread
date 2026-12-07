package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.BookmarkConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.TopicTrackingConnector
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.feature.PageTestTopicRepository
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import androidx.paging.PagingData
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The feed's save and read toggles used to be no-ops that reported success
 * (`setSaved`/`setRead` defaulted to `Result.success(Unit)`), so `M`/`S` on a
 * selected row changed the row locally and then silently lost the write.
 *
 * These tests pin the real stores behind both toggles:
 * - save goes through the same [PostBookmarkWriterV2] the reader uses, with the
 *   legacy id shape, so a feed save shows up in the Library;
 * - read writes `Topic.lastVisitedAt` (the column smart collections count) and
 *   clears it for "标记为未读";
 * - a graph without a store fails instead of pretending.
 */
class DomainFeedDependenciesV2SaveReadTest {

    @Test
    fun savingARowWritesTheLocalTopicBookmarkTheReaderAlsoUses() = runTest {
        val bookmarks = SaveReadBookmarkRepository()
        val dependencies = dependencies(bookmarks = bookmarks)

        dependencies.setSaved(item(id = "tieba:12345"), saved = true).getOrThrow()

        val written = bookmarks.added.single()
        assertEquals("tieba.Topic.12345", written.id)
        assertEquals("12345", (written as Bookmark.Quote).sourceId)
        assertEquals("tieba.Topic", written.sourceType)
        assertEquals("主题 12345", written.content)
    }

    @Test
    fun unsavingARowDeletesTheSameIdItCreated() = runTest {
        val bookmarks = SaveReadBookmarkRepository()
        val dependencies = dependencies(bookmarks = bookmarks)

        dependencies.setSaved(item(id = "tieba:12345"), saved = true).getOrThrow()
        dependencies.setSaved(item(id = "tieba:12345"), saved = false).getOrThrow()

        assertEquals(listOf("tieba.Topic.12345"), bookmarks.removed)
    }

    @Test
    fun savingUsesTheServerBookmarkConnectorWhenTheSourceHasOne() = runTest {
        val server = RecordingBookmarkConnector("discourse")
        val bookmarks = SaveReadBookmarkRepository()
        val dependencies = dependencies(
            bookmarks = bookmarks,
            registry = registry(bookmarkConnector = server),
        )

        dependencies.setSaved(item(id = "discourse:42"), saved = true).getOrThrow()
        dependencies.setSaved(item(id = "discourse:42"), saved = false).getOrThrow()

        assertEquals(listOf(BookmarkTarget(BookmarkableType.TOPIC, "42")), server.created)
        assertEquals(listOf("server-1"), server.deleted)
        assertTrue(bookmarks.added.isEmpty(), "a server bookmark must not also write locally")
    }

    @Test
    fun savingWithoutAnyStoreFailsInsteadOfReportingSuccess() = runTest {
        val dependencies = dependencies(bookmarks = null)

        val result = dependencies.setSaved(item(id = "tieba:12345"), saved = true)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun markingReadWritesTheVisitMarkerAndTracking() = runTest {
        val topics = SaveReadTopicRepository()
        val tracking = RecordingTracking("tieba")
        val dependencies = dependencies(topics = topics, registry = registry(tracking = tracking))

        dependencies.setRead(item(id = "tieba:12345"), read = true).getOrThrow()

        assertEquals(
            listOf<Triple<String, String, Long?>>(Triple("tieba", "12345", 1_000L)),
            topics.visits,
        )
        assertEquals(listOf("12345"), tracking.visited)
    }

    @Test
    fun markingUnreadClearsTheMarkerAndResetsTheServerVisit() = runTest {
        val topics = SaveReadTopicRepository()
        val tracking = RecordingTracking("tieba")
        val dependencies = dependencies(topics = topics, registry = registry(tracking = tracking))

        dependencies.setRead(item(id = "tieba:12345"), read = false).getOrThrow()

        assertEquals(
            listOf<Triple<String, String, Long?>>(Triple("tieba", "12345", null)),
            topics.visits,
        )
        assertEquals(listOf("12345"), tracking.markedUnread)
    }

    @Test
    fun markingReadWithoutAStoreFails() = runTest {
        val dependencies = dependencies(topics = null)

        val result = dependencies.setRead(item(id = "tieba:12345"), read = true)

        assertTrue(result.isFailure)
    }

    @Test
    fun anUnparseableRowIdFailsInsteadOfGuessingATopic() = runTest {
        val dependencies = dependencies(bookmarks = SaveReadBookmarkRepository())

        val result = dependencies.setSaved(item(id = "no-separator"), saved = true)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    // ---- D2: 全部标为已读 ------------------------------------------------------------

    @Test
    fun markAllReadWritesEveryRowThroughTheRealReadPath() = runTest {
        val topics = SaveReadTopicRepository()
        val tracking = RecordingTracking("tieba")
        val dependencies = dependencies(topics = topics, registry = registry(tracking = tracking))

        val outcome = dependencies.markAllRead(
            listOf(item("tieba:1"), item("tieba:2"), item("tieba:3")),
        ).getOrThrow()

        assertEquals(listOf("tieba:1", "tieba:2", "tieba:3"), outcome.saved)
        assertTrue(outcome.isComplete)
        // The bulk write is the per-row write, not a shortcut: the same visit marker lands.
        assertEquals(
            listOf("1", "2", "3"),
            topics.visits.map { it.second },
        )
        assertEquals(listOf("1", "2", "3"), tracking.visited)
    }

    @Test
    fun markAllReadReportsTheRowsItCouldNotWriteAndKeepsTheRest() = runTest {
        val topics = PartialFailureTopicRepository(failTopicIds = setOf("2"))
        val dependencies = dependencies(topics = topics, registry = null)

        val outcome = dependencies.markAllRead(
            listOf(item("tieba:1"), item("tieba:2"), item("tieba:3")),
        ).getOrThrow()

        assertEquals(listOf("tieba:1", "tieba:3"), outcome.saved)
        assertEquals(listOf("tieba:2"), outcome.failed)
        assertFalse(outcome.isComplete)
        assertEquals("主题 2 不可写", outcome.firstError)
    }

    @Test
    fun markAllReadWithoutAStoreFailsInsteadOfReportingSuccess() = runTest {
        val dependencies = dependencies(topics = null)

        val result = dependencies.markAllRead(listOf(item("tieba:1")))

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun markAllReadOfNothingSucceedsWithoutTouchingTheStore() = runTest {
        val topics = SaveReadTopicRepository()
        val dependencies = dependencies(topics = topics)

        val outcome = dependencies.markAllRead(emptyList()).getOrThrow()

        assertTrue(outcome.isComplete)
        assertTrue(topics.visits.isEmpty())
    }

    private fun dependencies(
        bookmarks: BookmarkRepository? = SaveReadBookmarkRepository(),
        topics: TopicRepository? = SaveReadTopicRepository(),
        registry: ConnectorRegistry? = null,
    ): DomainFeedDependenciesV2 = DomainFeedDependenciesV2(
        sourceRepository = SaveReadSources(listOf(SaveReadSource("tieba"))),
        bookmarkWriter = PostBookmarkWriterV2(bookmarks, registry, nowMs = { 1_000L }),
        topicRepository = topics,
        registry = registry,
        nowMs = { 1_000L },
    )

    private fun registry(
        bookmarkConnector: BookmarkConnector? = null,
        tracking: TopicTrackingConnector? = null,
    ): ConnectorRegistry = DefaultConnectorRegistry(
        sources = emptySet(),
        bookmarkConnectors = setOfNotNull(bookmarkConnector),
        topicTrackingConnectors = setOfNotNull(tracking),
    )

    private fun item(id: String): FeedItemV2 = FeedItemV2(
        id = id,
        sourceId = id.substringBefore(':'),
        sourceName = "来源",
        channelName = "频道",
        title = "主题 ${id.substringAfter(':')}",
        excerpt = "摘要",
    )
}

private class SaveReadBookmarkRepository : BookmarkRepository {
    val added = mutableListOf<Bookmark>()
    val removed = mutableListOf<String>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        error("the feed only writes bookmarks")

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) {
        removed += id
    }

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(id in removed)
}

private class RecordingBookmarkConnector(
    override val sourceId: String,
) : BookmarkConnector {
    val created = mutableListOf<BookmarkTarget>()
    val updated = mutableListOf<String>()
    val deleted = mutableListOf<String>()

    override suspend fun getUserBookmarks(
        username: String,
        page: Int,
        limit: Int,
    ): Result<PagedResult<BookmarkEntry>> = Result.success(PagedResult(emptyList()))

    override suspend fun createBookmark(
        target: BookmarkTarget,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> {
        created += target
        return Result.success(
            BookmarkEntry(
                id = "server-${created.size}",
                type = target.type,
                bookmarkableId = target.id,
            ),
        )
    }

    override suspend fun updateBookmark(
        id: String,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> {
        updated += id
        return Result.success(
            BookmarkEntry(id = id, type = BookmarkableType.TOPIC, bookmarkableId = "42"),
        )
    }

    override suspend fun deleteBookmark(id: String): Result<Unit> {
        deleted += id
        return Result.success(Unit)
    }

    override suspend fun clearReminders(ids: List<String>): Result<Unit> = Result.success(Unit)
}

private class RecordingTracking(
    override val sourceId: String,
) : TopicTrackingConnector {
    val visited = mutableListOf<String>()
    val markedUnread = mutableListOf<String>()

    override suspend fun trackVisit(topicId: String): Result<Unit> {
        visited += topicId
        return Result.success(Unit)
    }

    override suspend fun markUnread(topicId: String, all: Boolean): Result<Unit> {
        markedUnread += topicId
        return Result.success(Unit)
    }

    override suspend fun setNotificationLevel(
        topicId: String,
        level: ai.saniou.thread.domain.model.forum.TopicNotificationLevel,
    ): Result<Unit> = Result.success(Unit)
}

/**
 * Only the visit marker matters here, so every other member delegates to the shared
 * page fake instead of re-stating the whole repository contract.
 */
private class SaveReadTopicRepository : TopicRepository by PageTestTopicRepository() {
    val visits = mutableListOf<Triple<String, String, Long?>>()

    override suspend fun updateTopicLastAccessTime(
        sourceId: String,
        topicId: String,
        visitedAt: Long?,
    ): Result<Unit> {
        visits += Triple(sourceId, topicId, visitedAt)
        return Result.success(Unit)
    }
}

/** One topic id refuses the write, so the fan-out has a real partial result to report. */
private class PartialFailureTopicRepository(
    private val failTopicIds: Set<String>,
) : TopicRepository by PageTestTopicRepository() {
    override suspend fun updateTopicLastAccessTime(
        sourceId: String,
        topicId: String,
        visitedAt: Long?,
    ): Result<Unit> = if (topicId in failTopicIds) {
        Result.failure(IllegalStateException("主题 $topicId 不可写"))
    } else {
        Result.success(Unit)
    }
}

private class SaveReadSource(
    override val id: String,
) : Source {
    override val name: String = "来源 $id"
    override val capabilities: SourceCapabilities = SourceCapabilities()
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api("登录")

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile(id, surface)

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException())

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)

    override suspend fun getFeedPageV2(
        request: PageRequest,
        feedRequest: FeedRequest,
    ): Result<Page<Topic>> = Result.success(Page(emptyList(), hasMore = false))
}

private class SaveReadSources(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
