package ai.saniou.thread.v2.social

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.SocialRepositoryImpl
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.v2.SocialScreenV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.wiring.DomainSocialDependenciesV2
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The real vertical slice: in-memory SQLite + the real `SocialRepositoryImpl` +
 * the real ActivityPub adapter answering a Ktor MockEngine + the production v2
 * adapter. A refresh really parses a Mastodon home timeline, persists it, and the
 * page reads it back; interactions really POST and return the server's counts.
 */
@OptIn(ExperimentalTestApi::class)
class SocialTimelineWiringIntegrationTest {

    private val now = 1_700_100_000_000L
    private val body = "这是一条真实动态"

    private val timelineJson = """
        [
          {
            "id": "a",
            "created_at": "2023-11-14T22:13:20Z",
            "in_reply_to_id": "parent",
            "url": "https://social.example/@jia/a",
            "content": "<p>$body</p>",
            "account": {
              "id": "author-1",
              "username": "jia",
              "acct": "jia@social.example",
              "display_name": "岛民甲"
            },
            "replies_count": 1,
            "reblogs_count": 2,
            "favourites_count": 3,
            "favourited": false,
            "reblogged": false,
            "bookmarked": false
          },
          {
            "id": "parent",
            "created_at": "2023-11-14T21:13:20Z",
            "url": "https://social.example/@jia/parent",
            "content": "<p>父帖正文</p>",
            "account": {
              "id": "author-2",
              "username": "yi",
              "acct": "yi@social.example",
              "display_name": "岛民乙"
            },
            "replies_count": 0,
            "reblogs_count": 0,
            "favourites_count": 1
          }
        ]
    """.trimIndent()

    private val favouriteJson = """
        {
          "id": "a",
          "created_at": "2023-11-14T22:13:20Z",
          "in_reply_to_id": "parent",
          "url": "https://social.example/@jia/a",
          "content": "<p>$body</p>",
          "account": {
            "id": "author-1",
            "username": "jia",
            "acct": "jia@social.example",
            "display_name": "岛民甲"
          },
          "replies_count": 1,
          "reblogs_count": 2,
          "favourites_count": 4,
          "favourited": true
        }
    """.trimIndent()

    private val contextJson = """
        {
          "ancestors": [
            {
              "id": "parent",
              "created_at": "2023-11-14T21:13:20Z",
              "url": "https://social.example/@jia/parent",
              "content": "<p>父帖正文</p>",
              "account": {
                "id": "author-2",
                "username": "yi",
                "acct": "yi@social.example",
                "display_name": "岛民乙"
              }
            }
          ],
          "descendants": [
            {
              "id": "reply-2",
              "created_at": "2023-11-14T22:20:00Z",
              "in_reply_to_id": "reply-1",
              "url": "https://social.example/@bing/reply-2",
              "content": "<p>回复二</p>",
              "account": {
                "id": "author-3",
                "username": "bing",
                "acct": "bing@social.example",
                "display_name": "岛民丙"
              }
            },
            {
              "id": "reply-1",
              "created_at": "2023-11-14T22:15:00Z",
              "in_reply_to_id": "a",
              "url": "https://social.example/@bing/reply-1",
              "content": "<p>回复一</p>",
              "account": {
                "id": "author-3",
                "username": "bing",
                "acct": "bing@social.example",
                "display_name": "岛民丙"
              },
              "media_attachments": [
                {
                  "id": "r1",
                  "type": "image",
                  "url": "https://social.example/media/r1.png",
                  "preview_url": "https://social.example/media/r1-preview.png"
                }
              ]
            }
          ]
        }
    """.trimIndent()

    private class Harness(
        val database: Database,
        val repository: SocialRepositoryImpl,
        val requests: MutableList<String>,
        val driver: JdbcSqliteDriver,
    ) {
        fun close() {
            driver.close()
        }
    }

    private fun harness(): Harness {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val requests = mutableListOf<String>()
        val engine = MockEngine { request ->
            requests += request.url.toString()
            when (request.url.encodedPath) {
                "/api/v1/timelines/home" -> respond(
                    content = this@SocialTimelineWiringIntegrationTest.timelineJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/statuses/a/favourite" -> respond(
                    content = this@SocialTimelineWiringIntegrationTest.favouriteJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/statuses/a/context" -> respond(
                    content = this@SocialTimelineWiringIntegrationTest.contextJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
        val repository = SocialRepositoryImpl(database, HttpClient(engine))
        runBlocking {
            repository.upsertSource(
                SocialSourceDescriptor("mastodon", "Mastodon 实例", "https://social.example"),
                accessToken = "token-1",
            )
        }
        return Harness(database, repository, requests, driver)
    }

    @Test
    fun aRefreshParsesPersistsAndPagesTheRealMastodonTimeline() = runBlocking {
        val harness = harness()
        try {
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })

            val synced = dependencies.sync(SocialQueryV2()).getOrThrow()

            assertEquals(1, harness.requests.size)
            assertTrue(harness.requests.single().contains("/api/v1/timelines/home"))
            assertTrue(harness.requests.single().contains("limit=40"))
            assertEquals(setOf("mastodon"), synced.refreshedSourceIds)
            assertEquals(
                listOf("a", "parent"),
                synced.page.items.map { it.id },
            )
            val item = synced.page.items.first()
            assertEquals("岛民甲", item.authorName)
            assertEquals("jia@social.example", item.authorHandle)
            assertEquals("Mastodon 实例", item.sourceName)
            assertEquals(body, item.bodyText)
            assertEquals(3, item.count(SocialInteraction.LIKE))
            assertEquals(1, item.replyCount)
            assertEquals(
                listOf(
                    SocialInteraction.LIKE,
                    SocialInteraction.REPOST,
                    SocialInteraction.BOOKMARK,
                ),
                item.actions,
            )

            // The second read is cache-only: same rows, no second network call.
            val cached = dependencies.load(SocialQueryV2()).getOrThrow()
            assertEquals(listOf("a", "parent"), cached.items.map { it.id })
            assertEquals(1, harness.requests.size)
        } finally {
            harness.close()
        }
    }

    @Test
    fun loadingOlderAsksTheConnectorForTheOlderCursorPage() = runBlocking {
        val harness = harness()
        try {
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })
            val first = dependencies.sync(SocialQueryV2(limit = 1)).getOrThrow()
            assertEquals(listOf("a"), first.page.items.map { it.id })
            val token = assertNotNull(first.page.nextToken)

            val older = dependencies.sync(
                SocialQueryV2(anchor = PageAnchor.After(token), limit = 1),
                older = true,
            ).getOrThrow()

            assertTrue(older.refreshedSourceIds.contains("mastodon"))
            assertTrue(
                harness.requests.last().contains("max_id=parent"),
                "older sync must carry the stored older cursor: ${harness.requests.last()}",
            )
            // The refreshed cache page continues after the loaded row instead of
            // re-reading page one, so the already emitted post is not repeated.
            assertEquals(listOf("parent"), older.page.items.map { it.id })
            assertNull(older.page.nextToken)
        } finally {
            harness.close()
        }
    }

    @Test
    fun theAdapterTokenContinuesTheRealCacheWalkWithoutReEmittingRows() = runBlocking {
        val harness = harness()
        try {
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })
            dependencies.sync(SocialQueryV2()).getOrThrow()

            val first = dependencies.load(SocialQueryV2(limit = 1)).getOrThrow()
            assertEquals(listOf("a"), first.items.map { it.id })
            val token = assertNotNull(first.nextToken)
            assertTrue(first.hasMore)

            // The same opaque token is accepted by the real repository keyset page:
            // adapter and repository produce the same fingerprint for this scope.
            val second = dependencies.load(
                SocialQueryV2(anchor = PageAnchor.After(token), limit = 1),
            ).getOrThrow()

            assertEquals(listOf("parent"), second.items.map { it.id })
            assertFalse(second.hasMore)
            assertNull(second.nextToken)
        } finally {
            harness.close()
        }
    }

    @Test
    fun anInteractionPostsAndReturnsTheServerCounts() = runBlocking {
        val harness = harness()
        try {
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })
            val item = dependencies.sync(SocialQueryV2()).getOrThrow().page.items.first()

            val updated = dependencies.interact(item, SocialInteraction.LIKE, true).getOrThrow()

            assertTrue(harness.requests.last().contains("/api/v1/statuses/a/favourite"))
            assertEquals(4, updated.count(SocialInteraction.LIKE))
            assertTrue(updated.active(SocialInteraction.LIKE))
        } finally {
            harness.close()
        }
    }

    @Test
    fun detailReadsThePersistedPostAndItsParentChain() = runBlocking {
        val harness = harness()
        try {
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })
            dependencies.sync(SocialQueryV2()).getOrThrow()

            val detail = dependencies.detail("mastodon", "a").getOrThrow()

            assertNotNull(detail)
            assertEquals("a", detail.post.id)
            assertEquals(listOf("parent"), detail.parents.map { it.id })
            assertEquals("父帖正文", detail.parents.single().bodyText)
        } finally {
            harness.close()
        }
    }

    @Test
    fun theContextReadPersistsRepliesThatTheNextDetailAlsoShows() = runBlocking {
        val harness = harness()
        try {
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })
            dependencies.sync(SocialQueryV2()).getOrThrow()

            val replies = dependencies.loadConversation("mastodon", "a").getOrThrow()

            assertTrue(
                harness.requests.last().contains("/api/v1/statuses/a/context"),
                "the conversation read must hit the context endpoint: ${harness.requests.last()}",
            )
            // The post and the ancestor are filtered; only real descendants remain.
            assertEquals(listOf("reply-1", "reply-2"), replies.map { it.id })
            assertEquals("回复一", replies.first().bodyText)
            assertEquals(
                listOf("https://social.example/media/r1-preview.png"),
                replies.first().media.map { it.previewUrl },
            )

            // The reply rows were written into the social cache under that source.
            val cachedReply2 = assertNotNull(harness.repository.getPost("mastodon", "reply-2"))
            assertEquals("<p>回复二</p>", cachedReply2.body)
            // reply-2 is a nested reply, so only reply-1 is a direct child of the post.
            assertEquals("reply-1", cachedReply2.replyToId)
            assertEquals(
                listOf("reply-1"),
                harness.repository.getReplies("mastodon", "a").map { it.id },
            )
            assertEquals(
                listOf("reply-2"),
                harness.repository.getReplies("mastodon", "reply-1").map { it.id },
            )

            // A later detail read shows those cached replies without another network read.
            val requestsBeforeDetail = harness.requests.size
            val detail = dependencies.detail("mastodon", "a").getOrThrow()!!
            assertEquals(requestsBeforeDetail, harness.requests.size)
            assertEquals(listOf("reply-1", "reply-2"), detail.replies.map { it.id })
            assertEquals(listOf("parent"), detail.parents.map { it.id })
        } finally {
            harness.close()
        }
    }

    @Test
    fun aSourceWithoutTokenIsReportedByItsNameAndDoesNotHideTheRows() = runBlocking {
        val harness = harness()
        try {
            harness.repository.upsertSource(
                SocialSourceDescriptor("another", "没有令牌的实例", "https://another.example"),
            )
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })

            val synced = dependencies.sync(SocialQueryV2()).getOrThrow()

            assertTrue(synced.refreshedSourceIds.contains("mastodon"))
            val failure = synced.failures.single()
            assertEquals("another", failure.sourceId)
            assertEquals("没有令牌的实例", failure.sourceName)
            assertTrue(failure.message.isNotBlank())
            assertTrue(synced.page.items.isNotEmpty())
        } finally {
            harness.close()
        }
    }

    @Test
    fun theRealRepositoryDataRendersInTheSocialSurface() = runComposeUiTest {
        val harness = harness()
        try {
            runBlocking {
                DomainSocialDependenciesV2(harness.repository, nowMs = { now })
                    .sync(SocialQueryV2())
                    .getOrThrow()
            }
            val dependencies = DomainSocialDependenciesV2(harness.repository, nowMs = { now })
            setContent {
                V2TestTheme {
                    SocialScreenV2(dependencies = dependencies)
                }
            }
            waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithText(body).fetchSemanticsNodes().isNotEmpty()
            }
            onAllNodesWithText("岛民甲")[0].assertExists()
        } finally {
            harness.close()
        }
    }
}
