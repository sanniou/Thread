package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ai.saniou.thread.domain.paging.LocalPagingQueries

/**
 * The local keyset token is the `(sortKeys, id)` position of the last row,
 * wrapped in the shared [PageTokenCodec] envelope. These tests pin the parts the
 * SQL predicate relies on: the payload round-trips, a token belongs to exactly
 * one surface + query, and the page only hands out a next token when the caller
 * proved another row exists.
 */
class LocalKeysetTokensTest {

    private val libraryQuery: String =
        LocalPagingQueries.library(keyword = null, tags = null, type = null)
    private val library = LocalKeysetTokens(
        surface = PagingSurfaces.LIBRARY,
        query = libraryQuery,
    )

    @Test
    fun roundTripsASortKeyAndId() {
        val cursor = LocalKeysetCursor(sortKey = 1_700_000_000_000, id = "bookmark-7")

        assertEquals(cursor, library.decode(library.encode(cursor)))
    }

    @Test
    fun roundTripsTwoSortKeysForTheInboxOrder() {
        val inbox = LocalKeysetTokens(
            surface = PagingSurfaces.INBOX,
            query = LocalPagingQueries.inbox(ai.saniou.thread.domain.model.inbox.InboxFilter()),
        )
        val cursor = LocalKeysetCursor(sortKeys = listOf(2, 1_700_000_000_000), id = "event-9")

        assertEquals(cursor, inbox.decode(inbox.encode(cursor)))
    }

    @Test
    fun payloadCarriesNoOffsetOrPageNumber() {
        val raw = library.encode(LocalKeysetCursor(42, "b1")).value

        assertTrue(raw.contains("\"kind\":\"LOCAL_KEYSET\""), raw)
        assertFalse(raw.contains("offset"), raw)
        assertFalse(raw.contains("\"page\""), raw)
    }

    @Test
    fun tokenFromAnotherSurfaceIsInvalid() {
        val inbox = LocalKeysetTokens(
            surface = PagingSurfaces.INBOX,
            query = LocalPagingQueries.inbox(ai.saniou.thread.domain.model.inbox.InboxFilter()),
        )
        val token = inbox.encode(LocalKeysetCursor(listOf(0, 10), "e1"))

        assertFailsWith<InvalidPageToken> { library.decode(token) }
    }

    @Test
    fun tokenFromAnotherQueryIsStale() {
        val other = LocalKeysetTokens(
            surface = PagingSurfaces.LIBRARY,
            query = LocalPagingQueries.library(keyword = "kotlin", tags = null, type = null),
        )
        val token = other.encode(LocalKeysetCursor(10, "b1"))

        assertFailsWith<StalePageToken> { library.decode(token) }
    }

    @Test
    fun aKindThatIsNotLocalKeysetIsInvalid() {
        val token = PageToken(
            PageTokenCodec.encode(
                source = LOCAL_PAGING_SOURCE,
                surface = PagingSurfaces.LIBRARY,
                query = libraryQuery,
                kind = PagingKind.NUMBERED,
                payload = buildJsonObject { put("page", 2) },
            )
        )

        assertFailsWith<InvalidPageToken> { library.decode(token) }
    }

    @Test
    fun tamperedPayloadIsInvalid() {
        val noKeys = PageToken(
            PageTokenCodec.encode(
                source = LOCAL_PAGING_SOURCE,
                surface = PagingSurfaces.LIBRARY,
                query = libraryQuery,
                kind = PagingKind.LOCAL_KEYSET,
                payload = buildJsonObject { put("id", "b1") },
            )
        )
        val noId = PageToken(
            PageTokenCodec.encode(
                source = LOCAL_PAGING_SOURCE,
                surface = PagingSurfaces.LIBRARY,
                query = libraryQuery,
                kind = PagingKind.LOCAL_KEYSET,
                payload = buildJsonObject { putJsonArray("keys") { add(1) } },
            )
        )
        val stringKeys = PageToken(
            PageTokenCodec.encode(
                source = LOCAL_PAGING_SOURCE,
                surface = PagingSurfaces.LIBRARY,
                query = libraryQuery,
                kind = PagingKind.LOCAL_KEYSET,
                payload = buildJsonObject {
                    putJsonArray("keys") { add("first") }
                    put("id", "b1")
                },
            )
        )

        assertFailsWith<InvalidPageToken> { library.decode(noKeys) }
        assertFailsWith<InvalidPageToken> { library.decode(noId) }
        assertFailsWith<InvalidPageToken> { library.decode(stringKeys) }
    }

    @Test
    fun pageIsForwardOnlyAndOnlyEmitsNextWhenProven() {
        val cursor = LocalKeysetCursor(10, "b1")

        val ended = library.page(items = listOf("row"), nextToken = null, totalItems = 1)
        assertNull(ended.next)
        assertNull(ended.previous)
        assertFalse(ended.hasMore)
        assertEquals(1L, ended.totalItems)

        val more = library.page(items = listOf("row"), nextToken = library.encode(cursor), totalItems = 2)
        assertEquals(library.encode(cursor), more.next)
        assertNull(more.previous)
        assertTrue(more.hasMore)
    }

    @Test
    fun cursorOfStartsAtNullAndDecodesAfter() {
        assertNull(library.cursorOf(request(PageAnchor.Start)))
        assertEquals(
            LocalKeysetCursor(10, "b1"),
            library.cursorOf(request(PageAnchor.After(library.encode(LocalKeysetCursor(10, "b1"))))),
        )
    }

    @Test
    fun cursorOfRejectsBackwardAndJumpAnchors() {
        val before = PageAnchor.Before(library.encode(LocalKeysetCursor(10, "b1")))

        assertFailsWith<IllegalArgumentException> { library.cursorOf(request(before)) }
        assertFailsWith<IllegalArgumentException> {
            library.cursorOf(request(PageAnchor.Index(2)))
        }
    }

    @Test
    fun cursorOfRejectsARequestFingerprintForAnotherQuery() {
        val request = PageRequest(
            anchor = PageAnchor.Start,
            limit = 30,
            queryFingerprint = LocalPagingQueries.library("kotlin", null, null),
        )

        assertFailsWith<StalePageToken> { library.cursorOf(request) }
    }

    private fun request(anchor: PageAnchor): PageRequest = PageRequest(
        anchor = anchor,
        limit = 30,
        queryFingerprint = libraryQuery,
    )
}
