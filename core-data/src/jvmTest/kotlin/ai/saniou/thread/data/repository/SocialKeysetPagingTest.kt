package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.SocialCursorTokens
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Cursor (keyset) paging of the social cache over a real in-memory SQLite
 * database.
 *
 * The token is the `(createdAt, sourceId, id)` position of the previous page's
 * last row in the `createdAt DESC, sourceId ASC, id DESC` order. A page walk
 * must never repeat or skip a surviving row when a newer post is inserted or an
 * already-read row is deleted between reads, and a token is only handed out when
 * the `limit + 1` probe proved another row exists.
 */
class SocialKeysetPagingTest {

    @Test
    fun threePageWalkHasNoDuplicateOrSkippedId() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            // t=50 is shared by two sources: sourceId ASC decides before id.
            listOf(
                Triple("mastodon", "a1", 60L),
                Triple("bsky", "b1", 50L),
                Triple("mastodon", "a2", 50L),
                Triple("bsky", "b2", 40L),
                Triple("mastodon", "a3", 30L),
                Triple("bsky", "b3", 20L),
            ).forEach { (sourceId, id, at) -> seedPost(db, sourceId, id, at) }
            val repository = repository(db)

            val first = repository.socialPage(PageAnchor.Start, limit = 2)
            val second = repository.socialPage(after(first), limit = 2)
            val third = repository.socialPage(after(second), limit = 2)

            assertEquals(listOf("a1", "b1"), first.items.ids())
            assertEquals(listOf("a2", "b2"), second.items.ids())
            assertEquals(listOf("a3", "b3"), third.items.ids())
            val walked = (first.items + second.items + third.items).ids()
            assertEquals(
                listOf("a1", "b1", "a2", "b2", "a3", "b3"),
                walked,
            )
            assertNull(third.next, "the walk ended, so the last page has no token")
            assertFalse(third.hasMore)
            assertEquals(6L, third.totalItems)
        }
    }

    @Test
    fun equalTimestampsUseSourceAndIdTieBreaksAcrossPages() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            // Same timestamp: sourceId ASC, then id DESC within one source.
            seedPost(db, "mastodon", "a1", 50)
            seedPost(db, "mastodon", "a3", 50)
            seedPost(db, "mastodon", "a2", 50)
            seedPost(db, "bsky", "b9", 50)
            val repository = repository(db)

            val first = repository.socialPage(PageAnchor.Start, limit = 2)
            val second = repository.socialPage(after(first), limit = 2)

            assertEquals(listOf("b9", "a3"), first.items.ids())
            assertEquals(listOf("a2", "a1"), second.items.ids())
            assertEquals(4, (first.items + second.items).ids().distinct().size)
            assertNull(second.next)
        }
    }

    @Test
    fun insertingANewerPostBetweenPagesDoesNotShiftTheNextPage() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            (1..6).forEach { index ->
                seedPost(db, "mastodon", "p$index", index * 10L)
            }
            val repository = repository(db)

            val first = repository.socialPage(PageAnchor.Start, limit = 2)
            assertEquals(listOf("p6", "p5"), first.items.ids())

            // A newer post sorts before every loaded row: an offset page would now
            // re-read p5. The keyset continues strictly after p5's position.
            seedPost(db, "mastodon", "new", 100)

            val second = repository.socialPage(after(first), limit = 2)

            assertEquals(listOf("p4", "p3"), second.items.ids())
            assertEquals(7L, second.totalItems)
        }
    }

    @Test
    fun deletingAnAlreadyReadRowDoesNotSkipASurvivingRow() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            (1..6).forEach { index ->
                seedPost(db, "mastodon", "p$index", index * 10L)
            }
            val repository = repository(db)

            val first = repository.socialPage(PageAnchor.Start, limit = 2)
            assertEquals(listOf("p6", "p5"), first.items.ids())
            db.execute("DELETE FROM SocialPostEntity WHERE id = 'p6'")

            // With offsets this read would start after p5 and skip p4.
            val second = repository.socialPage(after(first), limit = 2)

            assertEquals(listOf("p4", "p3"), second.items.ids())
            assertTrue(second.items.none { it.id == "p6" }, "the deleted row must not reappear")
            assertEquals(5L, second.totalItems)
        }
    }

    @Test
    fun exactlyFullLastPageHasNoNextToken() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            (1..4).forEach { index ->
                seedPost(db, "mastodon", "p$index", index * 10L)
            }
            val repository = repository(db)

            val first = repository.socialPage(PageAnchor.Start, limit = 2)
            val last = repository.socialPage(after(first), limit = 2)

            assertEquals(listOf("p2", "p1"), last.items.ids())
            assertNull(last.next, "two rows for a limit of two proves nothing about a third")
            assertFalse(last.hasMore)
            assertEquals(4L, last.totalItems)
        }
    }

    @Test
    fun aTokenForAnotherSourceOrQueryIsStaleAndNotReused() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            seedPost(db, "mastodon", "a1", 30)
            seedPost(db, "mastodon", "a2", 20)
            seedPost(db, "mastodon", "a3", 10)
            seedPost(db, "bsky", "b1", 25)
            val repository = repository(db)

            val first = repository.getCachedPostsPage(
                sourceIds = setOf("mastodon"),
                query = "",
                request = PageRequest(
                    anchor = PageAnchor.Start,
                    limit = 1,
                    queryFingerprint = LocalPagingQueries.social("mastodon", ""),
                ),
            ).getOrThrow()
            val token = assertNotNull(first.next)

            val otherSource = repository.getCachedPostsPage(
                sourceIds = setOf("bsky"),
                query = "",
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    queryFingerprint = LocalPagingQueries.social("bsky", ""),
                ),
            )
            assertIs<StalePageToken>(otherSource.exceptionOrNull())

            val otherQuery = repository.getCachedPostsPage(
                sourceIds = setOf("mastodon"),
                query = "different search",
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = 1,
                    queryFingerprint = LocalPagingQueries.social("mastodon", "different search"),
                ),
            )
            assertIs<StalePageToken>(otherQuery.exceptionOrNull())
            Unit
        }
    }

    @Test
    fun theAdapterFingerprintIsTheRepositoryFingerprint() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            (1..4).forEach { index ->
                seedPost(db, "mastodon", "p$index", index * 10L)
            }
            val repository = repository(db)

            // This is exactly what DomainSocialDependencies computes for the
            // selected source and the (currently empty) search text.
            val adapterFingerprint = LocalPagingQueries.social("mastodon", "")

            val first = repository.getCachedPostsPage(
                sourceIds = setOf("mastodon"),
                query = "",
                request = PageRequest(PageAnchor.Start, limit = 2, queryFingerprint = adapterFingerprint),
            ).getOrThrow()
            val token = assertNotNull(first.next)

            // The repository's own fingerprint accepted the request above; decoding
            // the token with the adapter fingerprint proves both are byte-identical.
            val decoded = SocialCursorTokens(adapterFingerprint).decode(token)
            assertEquals("mastodon", decoded.sourceId)

            val second = repository.getCachedPostsPage(
                sourceIds = setOf("mastodon"),
                query = "",
                request = PageRequest(PageAnchor.After(token), limit = 2, queryFingerprint = adapterFingerprint),
            ).getOrThrow()
            assertEquals(listOf("p2", "p1"), second.items.ids())
            assertNull(second.next)
        }
    }

    @Test
    fun totalItemsIsTheScopedCountOnEveryPage() = runBlocking {
        TestDb().use { db ->
            seedSources(db)
            (1..5).forEach { index -> seedPost(db, "mastodon", "a$index", index * 10L) }
            (1..2).forEach { index -> seedPost(db, "bsky", "b$index", index * 10L) }
            val repository = repository(db)

            val first = repository.socialPage(PageAnchor.Start, limit = 3)
            val second = repository.socialPage(after(first), limit = 3)

            assertEquals(7L, first.totalItems)
            assertEquals(7L, second.totalItems)
            assertEquals(3, first.items.size)
            assertEquals(3, second.items.size)

            val scoped = repository.getCachedPostsPage(
                sourceIds = setOf("bsky"),
                query = "",
                request = PageRequest(
                    PageAnchor.Start,
                    limit = 1,
                    queryFingerprint = LocalPagingQueries.social("bsky", ""),
                ),
            ).getOrThrow()
            assertEquals(2L, scoped.totalItems)
        }
    }

    @Test
    fun emptyScopeIsAnEmptyPageWithoutAToken() = runBlocking {
        TestDb().use { db ->
            seedSources(db, bskyEnabled = false)
            val repository = repository(db)

            val page = repository.socialPage(PageAnchor.Start, limit = 2)

            assertTrue(page.items.isEmpty())
            assertNull(page.next)
            assertFalse(page.hasMore)
            assertEquals(0L, page.totalItems)
        }
    }

    private fun after(page: Page<SocialPost>): PageAnchor =
        PageAnchor.After(assertNotNull(page.next, "expected another page"))

    private suspend fun SocialRepositoryImpl.socialPage(
        anchor: PageAnchor,
        limit: Int,
    ): Page<SocialPost> = getCachedPostsPage(
        sourceIds = null,
        query = "",
        request = PageRequest(
            anchor = anchor,
            limit = limit,
            queryFingerprint = LocalPagingQueries.social(null, ""),
        ),
    ).getOrThrow()

    private fun List<SocialPost>.ids(): List<String> = map(SocialPost::id)

    private fun repository(db: TestDb) = SocialRepositoryImpl(
        db = db.database,
        client = HttpClient(MockEngine { error("network must not be used by a cache read") }),
    )

    private suspend fun seedSources(db: TestDb, bskyEnabled: Boolean = true) {
        db.database.socialQueries.upsertSocialSource(
            id = "mastodon",
            displayName = "Mastodon",
            baseUrl = "https://mastodon.test",
            enabled = 1,
            lastSyncAt = null,
        )
        db.database.socialQueries.upsertSocialSource(
            id = "bsky",
            displayName = "Bluesky",
            baseUrl = "https://bsky.test",
            enabled = if (bskyEnabled) 1 else 0,
            lastSyncAt = null,
        )
    }

    private suspend fun seedPost(db: TestDb, sourceId: String, id: String, createdAt: Long) {
        db.database.socialQueries.upsertSocialPost(
            id = id,
            sourceId = sourceId,
            authorId = "author-$sourceId",
            authorName = "Author",
            authorHandle = null,
            authorAvatarUrl = null,
            authorVerified = 0,
            body = "body $id",
            createdAt = createdAt,
            contentWarning = null,
            mediaJson = "[]",
            interactionCountsJson = "{}",
            permittedInteractionsJson = "[]",
            activeInteractionsJson = "[]",
            canonicalUrl = null,
            replyToId = null,
            repostOfId = null,
        )
    }
}
