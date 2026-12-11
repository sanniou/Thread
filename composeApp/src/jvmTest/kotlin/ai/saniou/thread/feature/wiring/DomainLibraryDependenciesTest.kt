package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkCommentTarget
import ai.saniou.thread.domain.repository.BookmarkPage
import ai.saniou.thread.domain.repository.BookmarkQueryRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.format.absoluteDateTimeLabel
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.feature.library.LibraryQuery
import ai.saniou.thread.feature.library.LibraryType
import ai.saniou.thread.feature.library.floorBadgeLabel
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Library adapter: repository page mapping, DB-side type filter, the Reader
 * article read join and the two-surface article bookmark sync.
 */
class DomainLibraryDependenciesTest {

    private val now = 1_700_100_000_000L

    @Test
    fun pagedReadPassesTheDatabaseFiltersAndReturnsRealTotals() = runTest {
        val token = PageToken("keyset-token")
        val query = LibraryQuery(
            keyword = " kotlin ",
            tags = listOf("技术"),
            type = LibraryType.Text,
            anchor = PageAnchor.After(token),
        )
        val bookmarks = FakeBookmarkRepository(
            page = BookmarkPage(items = listOf(text("t1", "Kotlin 笔记")), total = 61),
            nextToken = token,
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            nowMs = { now },
        )

        val page = dependencies.load(query).getOrThrow()

        val call = bookmarks.pageCalls.single()
        assertEquals("kotlin", call.query)
        assertEquals(listOf("技术"), call.tags)
        assertEquals("TEXT", call.type)
        assertEquals(PageAnchor.After(token), call.request.anchor)
        assertEquals(30, call.request.limit)
        // The adapter and the repository must agree on the fingerprint, otherwise
        // every append would be rejected as stale.
        assertEquals(
            LocalPagingQueries.library("kotlin", listOf("技术"), "TEXT"),
            call.request.queryFingerprint,
        )
        assertEquals(61, page.totalCount)
        assertEquals(token, page.nextToken)
        assertTrue(page.hasMore)
        assertEquals(listOf("t1"), page.items.map { it.id })
        assertEquals(LibraryType.Text, page.items.single().type)
    }

    @Test
    fun typeCountsAreMappedBackToChips() = runTest {
        val bookmarks = FakeBookmarkRepository(
            page = BookmarkPage(emptyList(), total = 0),
            typeCounts = mapOf("QUOTE" to 4, "LINK" to 2, "UNKNOWN" to 1),
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            nowMs = { now },
        )

        val page = dependencies.load(LibraryQuery()).getOrThrow()

        assertEquals(mapOf(LibraryType.Quote to 4, LibraryType.Link to 2), page.typeCounts)
        assertNull(page.nextToken)
        assertTrue(!page.hasMore)
    }

    @Test
    fun articleRowsJoinTheReaderReadFlag() = runTest {
        val bookmarks = FakeBookmarkRepository(
            page = BookmarkPage(
                items = listOf(articleBookmark("a1", "已读文章"), articleBookmark("a2", "未读文章")),
                total = 2,
            ),
        )
        val articleState = FakeArticleState(readArticleIds = setOf("a1"))
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            articleState = articleState,
            nowMs = { now },
        )

        val items = dependencies.load(LibraryQuery()).getOrThrow().items

        assertTrue(items.first { it.id == "article_a1" }.read)
        assertTrue(!items.first { it.id == "article_a2" }.read)
        assertEquals(setOf("a1", "a2"), articleState.readCalls.toSet())
    }

    @Test
    fun removingAnArticleBookmarkClearsTheReaderFlagToo() = runTest {
        val bookmarks = FakeBookmarkRepository(page = BookmarkPage(emptyList()))
        val articleState = FakeArticleState()
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            articleState = articleState,
            nowMs = { now },
        )

        dependencies.remove(articleItem("a9")).getOrThrow()

        assertEquals(listOf("article_a9"), bookmarks.removedIds)
        assertEquals(listOf("a9" to false), articleState.bookmarkCalls)
    }

    @Test
    fun removingANoteDoesNotTouchTheReader() = runTest {
        val bookmarks = FakeBookmarkRepository(page = BookmarkPage(emptyList()))
        val articleState = FakeArticleState()
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            articleState = articleState,
            nowMs = { now },
        )

        dependencies.remove(text("t1", "笔记").toLibraryItem(now)).getOrThrow()

        assertEquals(listOf("t1"), bookmarks.removedIds)
        assertTrue(articleState.bookmarkCalls.isEmpty())
    }

    @Test
    fun undoRestoresTheStoredRowAndTheReaderFlag() = runTest {
        val bookmarks = FakeBookmarkRepository(page = BookmarkPage(emptyList()))
        val articleState = FakeArticleState()
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            articleState = articleState,
            nowMs = { now },
        )
        val stored = articleBookmark("a7", "恢复的文章")

        dependencies.restore(stored).getOrThrow()

        // The original row (id, timestamp, tags) is written, then the flag.
        assertEquals(listOf<Bookmark>(stored), bookmarks.added)
        assertEquals(listOf("a7" to true), articleState.bookmarkCalls)
    }

    @Test
    fun articleBookmarkKeepsTheConventionalIdAndAnAbsoluteLabel() = runTest {
        val bookmarks = FakeBookmarkRepository(
            page = BookmarkPage(items = listOf(articleBookmark("a1", "文章")), total = 1),
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            nowMs = { now },
        )

        val item = dependencies.load(LibraryQuery()).getOrThrow().items.single()

        assertEquals("article_a1", item.id)
        assertEquals("a1", item.articleId)
        assertTrue(item.opensArticle)
        assertEquals(
            absoluteDateTimeLabel(
                item.bookmark.createdAt.toEpochMilliseconds(),
                TimeZone.currentSystemDefault(),
            ),
            item.absoluteTimeLabel,
        )
    }

    @Test
    fun failingArticleStateReadDegradesToUnreadInsteadOfFailingThePage() = runTest {
        val bookmarks = FakeBookmarkRepository(
            page = BookmarkPage(items = listOf(articleBookmark("a1", "文章")), total = 1),
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = bookmarks,
            bookmarkQuery = bookmarks,
            articleState = object : LibraryArticleState {
                override suspend fun isRead(articleId: String): Boolean = error("db down")
                override suspend fun setBookmarked(articleId: String, bookmarked: Boolean) = Unit
            },
            nowMs = { now },
        )

        val item = dependencies.load(LibraryQuery()).getOrThrow().items.single()

        assertTrue(!item.read)
    }

    private fun text(id: String, content: String) = Bookmark.Text(
        id = id,
        createdAt = Instant.fromEpochMilliseconds(now - 1_000),
        tags = listOf(Tag(id = "tag-1", name = "技术", type = TagType.USER)),
        content = content,
    )

    private fun articleBookmark(articleId: String, title: String) = Bookmark.Quote(
        id = "article_$articleId",
        createdAt = Instant.fromEpochMilliseconds(now - 60_000),
        tags = emptyList(),
        content = title,
        sourceId = articleId,
        sourceType = "article",
    )

    private fun articleItem(articleId: String, title: String = "文章收藏"): LibraryItem =
        articleBookmark(articleId, title).toLibraryItem(now)

    // ---- Floor bookmarks: a Comment row must be openable ----

    @Test
    fun aCommentBookmarkWithAStoredTopicOpensTheThreadAtItsFloor() {
        val bookmark = Bookmark.Quote(
            id = "tieba.Comment.9001",
            createdAt = Instant.fromEpochMilliseconds(now - 60_000),
            tags = emptyList(),
            content = "回复摘录",
            sourceId = "9001",
            sourceType = "tieba.Comment",
            topicId = "42",
            postId = "9001",
            floor = 7,
        )

        val item = bookmark.toLibraryItem(now)

        // Regression: the row used to carry topicId = null and had no open action.
        assertEquals("42", item.topicId)
        assertEquals("tieba", item.topicSourceId)
        assertEquals("9001", item.postId)
        assertEquals(7L, item.floor)
        assertTrue(item.opensThread)
    }

    @Test
    fun anNmbFloorBookmarkPrintsItsPostReferenceInsteadOfFloorZero() {
        val bookmark = Bookmark.Quote(
            id = "nmb.Comment.69920996",
            createdAt = Instant.fromEpochMilliseconds(now - 60_000),
            tags = emptyList(),
            content = "匿名回复",
            sourceId = "69920996",
            sourceType = "nmb.Comment",
            topicId = "1001",
            postId = "69920996",
            floor = 0,
        )

        val item = bookmark.toLibraryItem(now)

        assertEquals("No.69920996", item.postLabel)
        assertEquals("No.69920996", floorBadgeLabel(item.postLabel, item.floor))
        assertNull(floorBadgeLabel(null, 0L), "a 0 floor prints no floor phrase")
        assertEquals("#7 楼", floorBadgeLabel(null, 7L))
    }

    @Test
    fun aLegacyCommentBookmarkResolvesItsParentTopicFromTheCommentCache() = runTest {
        val bookmark = Bookmark.Quote(
            id = "tieba.Comment.9001",
            createdAt = Instant.fromEpochMilliseconds(now - 60_000),
            tags = emptyList(),
            content = "旧收藏",
            sourceId = "9001",
            sourceType = "tieba.Comment",
        )
        val repository = FakeBookmarkRepository(
            page = BookmarkPage(items = listOf(bookmark), total = 1),
            commentTargets = mapOf("tieba" to "42"),
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = repository,
            bookmarkQuery = repository,
            nowMs = { now },
        )

        val item = dependencies.load(LibraryQuery()).getOrThrow().items.single()

        assertEquals("42", item.topicId)
        assertEquals("9001", item.postId)
        assertTrue(item.opensThread)
        assertEquals(listOf("tieba" to "9001"), repository.commentTargetCalls)
    }

    @Test
    fun anUnresolvableCommentBookmarkStaysUnopenableInsteadOfGuessing() = runTest {
        val bookmark = Bookmark.Quote(
            id = "tieba.Comment.9001",
            createdAt = Instant.fromEpochMilliseconds(now - 60_000),
            tags = emptyList(),
            content = "旧收藏",
            sourceId = "9001",
            sourceType = "tieba.Comment",
        )
        val repository = FakeBookmarkRepository(
            page = BookmarkPage(items = listOf(bookmark), total = 1),
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = repository,
            bookmarkQuery = repository,
            nowMs = { now },
        )

        val item = dependencies.load(LibraryQuery()).getOrThrow().items.single()

        assertNull(item.topicId)
        assertTrue(!item.opensThread)
    }

    // ---- Name / reminder writes ----

    @Test
    fun savingMetaWritesTheRowAndCountsDueReminders() = runTest {
        val repository = FakeBookmarkRepository(
            page = BookmarkPage(items = listOf(text("t1", "笔记")), total = 1),
            dueReminders = 2,
        )
        val dependencies = DomainLibraryDependencies(
            bookmarkRepository = repository,
            bookmarkQuery = repository,
            nowMs = { now },
        )

        val item = dependencies.load(LibraryQuery()).getOrThrow().items.single()
        assertTrue(dependencies.saveMeta(item, "名字", 5_000L).isSuccess)
        assertEquals(Triple("t1", "名字", 5_000L), repository.metaWrites.single())
        assertEquals(2, dependencies.dueReminderCount())
        assertTrue(dependencies.clearDueReminders().isSuccess)
        assertEquals(now, repository.clearedDueAt)
    }

    @Test
    fun aReminderInThePastIsReportedAsDue() {
        val bookmark = Bookmark.Quote(
            id = "tieba.Topic.42",
            createdAt = Instant.fromEpochMilliseconds(now - 60_000),
            tags = emptyList(),
            content = "帖子",
            sourceId = "42",
            sourceType = "tieba.Topic",
            reminderAt = Instant.fromEpochMilliseconds(now - 1_000),
        )

        assertTrue(bookmark.toLibraryItem(now).reminderDue)
        assertTrue(!bookmark.toLibraryItem(now - 5_000).reminderDue)
    }

}

private class FakeArticleState(
    private val readArticleIds: Set<String> = emptySet(),
) : LibraryArticleState {
    val readCalls = mutableListOf<String>()
    val bookmarkCalls = mutableListOf<Pair<String, Boolean>>()

    override suspend fun isRead(articleId: String): Boolean {
        readCalls += articleId
        return articleId in readArticleIds
    }

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean) {
        bookmarkCalls += articleId to bookmarked
    }
}

private data class PageCall(
    val query: String?,
    val tags: List<String>?,
    val type: String?,
    val request: PageRequest,
)

private class FakeBookmarkRepository(
    private val page: BookmarkPage,
    private val typeCounts: Map<String, Int> = emptyMap(),
    private val nextToken: PageToken? = null,
    private val commentTargets: Map<String, String> = emptyMap(),
    private val dueReminders: Int = 0,
) : BookmarkRepository, BookmarkQueryRepository {
    val pageCalls = mutableListOf<PageCall>()
    val added = mutableListOf<Bookmark>()
    val removedIds = mutableListOf<String>()
    val commentTargetCalls = mutableListOf<Pair<String, String>>()
    val metaWrites = mutableListOf<Triple<String, String?, Long?>>()
    var clearedDueAt: Long? = null

    override suspend fun resolveCommentTarget(sourceId: String, postId: String): BookmarkCommentTarget? {
        commentTargetCalls += sourceId to postId
        val topicId = commentTargets[sourceId] ?: return null
        return BookmarkCommentTarget(topicId = topicId, floor = 3)
    }

    override suspend fun countDueReminders(nowMs: Long): Int = dueReminders

    override suspend fun updateBookmarkMeta(
        id: String,
        name: String?,
        reminderAtMs: Long?,
    ): Result<Unit> {
        metaWrites += Triple(id, name, reminderAtMs)
        return Result.success(Unit)
    }

    override suspend fun clearDueReminders(nowMs: Long): Result<Unit> {
        clearedDueAt = nowMs
        return Result.success(Unit)
    }

    override suspend fun getBookmarksPage(
        query: String?,
        tags: List<String>?,
        type: String?,
        request: PageRequest,
    ): Result<Page<Bookmark>> {
        pageCalls += PageCall(query, tags, type, request)
        return Result.success(
            Page(items = page.items, next = nextToken, totalItems = page.total.toLong()),
        )
    }

    override suspend fun getBookmarksPage(
        query: String?,
        tags: List<String>?,
        type: String?,
        limit: Int,
        offset: Int,
    ): BookmarkPage = error("the Library must not read offset pages")

    override suspend fun getBookmarkTypeCounts(query: String?, tags: List<String>?): Map<String, Int> =
        typeCounts

    override suspend fun getKnownTags(): List<String> = emptyList()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        error("the Library must not use the Paging 3 surface")

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) {
        removedIds += id
    }

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}
