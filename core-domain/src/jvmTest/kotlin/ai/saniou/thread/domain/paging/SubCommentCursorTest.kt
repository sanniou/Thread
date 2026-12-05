package ai.saniou.thread.domain.paging

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.SubCommentPage
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The 楼中楼 cursor is the only place a native page number exists on the presentation side.
 *
 * The rules under test are the ones the reference client relies on:
 * - the first page is the connector's own base (Tieba `pbFloor` starts at 1),
 * - the next page comes from the server's `current_page` when it reported one,
 * - `hasMore == false` produces no cursor, so a full last page never invents a page 2,
 * - an unreadable cursor restarts at the first page instead of failing the whole 楼中楼.
 */
class SubCommentCursorTest {

    private fun page(
        hasMore: Boolean,
        currentPage: Int? = null,
        size: Int = 10,
    ): SubCommentPage = SubCommentPage(
        comments = List(size) { comment("c$it") },
        hasMore = hasMore,
        currentPage = currentPage,
    )

    private fun comment(id: String) = Comment(
        id = id,
        topicId = "t1",
        author = Author("author", "Author"),
        createdAt = Instant.fromEpochMilliseconds(1),
        title = null,
        content = "reply $id",
        isAdmin = false,
        floor = 2,
    )

    @Test
    fun aBlankCursorStartsAtTheConnectorsFirstPage() {
        assertEquals(1, SubCommentCursor.FIRST_PAGE)
        assertEquals(1, SubCommentCursor.decode(null))
        assertEquals(1, SubCommentCursor.decode(""))
        assertEquals(1, SubCommentCursor.decode("   "))
    }

    @Test
    fun anUnreadableCursorRestartsInsteadOfFailing() {
        assertEquals(1, SubCommentCursor.decode("garbage"))
        assertEquals(1, SubCommentCursor.decode("subcomment:page:0"))
        assertEquals(1, SubCommentCursor.decode("subcomment:page:-3"))
        assertEquals(1, SubCommentCursor.decode("subcomment:page:abc"))
    }

    @Test
    fun aCursorRoundTripsItsPage() {
        assertEquals(4, SubCommentCursor.decode(SubCommentCursor.encode(4)))
    }

    @Test
    fun noMoreMeansNoCursorEvenOnAFullPage() {
        assertNull(SubCommentCursor.next(1, page(hasMore = false, currentPage = 3, size = 10)))
    }

    @Test
    fun theServerReportedPageWinsOverTheRequestedPage() {
        // The server says this page is 3 even though page 2 was requested: it skipped an empty
        // page, and continuing from 2 would re-read it forever.
        assertEquals("subcomment:page:4", SubCommentCursor.next(2, page(hasMore = true, currentPage = 3)))
    }

    @Test
    fun withoutAServerPageTheRequestedPageAdvancesByOne() {
        assertEquals("subcomment:page:2", SubCommentCursor.next(1, page(hasMore = true)))
    }

    @Test
    fun aServerPageBelowTheBaseIsIgnored() {
        // `current_page = 0` is not a page this connector can continue from.
        assertEquals("subcomment:page:3", SubCommentCursor.next(2, page(hasMore = true, currentPage = 0)))
    }
}
