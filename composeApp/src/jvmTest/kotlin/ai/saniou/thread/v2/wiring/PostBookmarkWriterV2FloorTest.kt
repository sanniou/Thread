package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkRepository
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A floor bookmark must stay openable from the Library.
 *
 * The stored row keeps the parent topic (and the floor) even though the legacy id
 * shape still uses the post id as `sourceId` — Tieba's `addstore` reads that id to
 * mirror the collection. Without the topic column the Library row would have no
 * open action, which is the defect this fix exists for.
 */
class PostBookmarkWriterV2FloorTest {

    @Test
    fun aFloorBookmarkKeepsItsParentTopicAndFloor() = runTest {
        val repository = CapturingBookmarkRepository()
        val writer = PostBookmarkWriterV2(repository, registry = null, nowMs = { 1_000L })

        writer.setSaved(
            sourceId = "tieba",
            topicId = "42",
            postId = "9001",
            saved = true,
            title = null,
            content = "回复摘录",
            floor = 7,
        ).getOrThrow()

        val written = repository.added.single() as Bookmark.Quote
        // The id shape is unchanged: Tieba's store mirror still needs sourceId = post id.
        assertEquals("tieba.Comment.9001", written.id)
        assertEquals("9001", written.sourceId)
        assertEquals("tieba.Comment", written.sourceType)
        // The Library needs these three to open the thread at the floor.
        assertEquals("42", written.topicId)
        assertEquals("9001", written.postId)
        assertEquals(7L, written.floor)
    }

    @Test
    fun aTopicBookmarkKeepsTheThreadOnlyIdentity() = runTest {
        val repository = CapturingBookmarkRepository()
        val writer = PostBookmarkWriterV2(repository, registry = null, nowMs = { 1_000L })

        writer.setSaved(
            sourceId = "tieba",
            topicId = "42",
            postId = "42",
            saved = true,
            content = "主题",
            floor = 1,
        ).getOrThrow()

        val written = repository.added.single() as Bookmark.Quote
        assertEquals("tieba.Topic.42", written.id)
        assertEquals("42", written.sourceId)
        // A topic bookmark has no separate floor target.
        assertNull(written.topicId)
        assertNull(written.postId)
        assertNull(written.floor)
    }
}

private class CapturingBookmarkRepository : BookmarkRepository {
    val added = mutableListOf<Bookmark>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        error("the writer never pages")

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) = Unit

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}
