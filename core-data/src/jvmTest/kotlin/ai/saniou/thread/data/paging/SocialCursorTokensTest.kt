package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Focused checks for the social cursor envelope. The repository tests cover the
 * SQL walk; these pin the helper's own validation: source/surface/query/kind and
 * the forward-only anchor rules.
 */
class SocialCursorTokensTest {

    private val position = SocialCursorPosition(
        createdAt = 1_700_000_000_000L,
        sourceId = "mastodon",
        id = "1138",
    )

    @Test
    fun aRoundTripKeepsAllThreePositionColumns() {
        val tokens = SocialCursorTokens(query = "all")

        val decoded = tokens.decode(tokens.encode(position))

        assertEquals(position, decoded)
        assertNull(tokens.cursorOf(request(PageAnchor.Start)))
    }

    @Test
    fun aTokenForAnotherSurfaceOrKindIsInvalid() {
        val tokens = SocialCursorTokens(query = "all")
        val otherSurface = PageToken(
            PageTokenCodec.encode(
                source = SOCIAL_PAGING_SOURCE,
                surface = "other-timeline",
                query = "all",
                kind = PagingKind.CURSOR,
                payload = null,
            )
        )
        val otherKind = PageToken(
            PageTokenCodec.encode(
                source = SOCIAL_PAGING_SOURCE,
                surface = PagingSurfaces.SOCIAL,
                query = "all",
                kind = PagingKind.NUMBERED,
                payload = null,
            )
        )

        assertFailsWith<InvalidPageToken> { tokens.decode(otherSurface) }
        assertFailsWith<InvalidPageToken> { tokens.decode(otherKind) }
    }

    @Test
    fun aTokenForAnotherQueryIsStale() {
        val token = SocialCursorTokens(query = "all").encode(position)

        assertFailsWith<StalePageToken> {
            SocialCursorTokens(query = "source=mastodon").decode(token)
        }
        assertFailsWith<StalePageToken> {
            SocialCursorTokens(query = "all").cursorOf(
                request(PageAnchor.After(token), fingerprint = "source=mastodon"),
            )
        }
    }

    @Test
    fun beforeAndIndexAnchorsAreRejectedInsteadOfFaked() {
        val tokens = SocialCursorTokens(query = "all")
        val token = tokens.encode(position)

        val before = assertFailsWith<IllegalArgumentException> {
            tokens.cursorOf(request(PageAnchor.Before(token)))
        }
        val index = assertFailsWith<IllegalArgumentException> {
            tokens.cursorOf(request(PageAnchor.Index(page = 2)))
        }
        assertTrue(before.message.orEmpty().contains("forward-only"))
        assertTrue(index.message.orEmpty().contains("no jump"))
    }

    private fun request(
        anchor: PageAnchor,
        fingerprint: String = "all",
    ): PageRequest = PageRequest(
        anchor = anchor,
        limit = 2,
        queryFingerprint = fingerprint,
    )
}
