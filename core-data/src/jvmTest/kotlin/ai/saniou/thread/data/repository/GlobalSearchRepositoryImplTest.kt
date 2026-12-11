package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GlobalSearchRepositoryImplTest {
    @Test
    fun searchReadsAllOfflineCachesAndReportsPerTypeCounts() = runBlocking {
        TestDb().use { db ->
            insertSearchFixture(db)
            val repository = GlobalSearchRepositoryImpl(
                db.database,
                TestSourceCatalog(
                    descriptors = listOf(
                        SourceDescriptor("nmb", SourceType.NMB, "NMB 匿名版"),
                        SourceDescriptor("feed", SourceType.NMB, "Reader Feed"),
                        SourceDescriptor("mastodon", SourceType.NMB, "Mastodon"),
                    )
                ),
            )

            val response = repository.search("kotlin")

            assertEquals("kotlin", response.query)
            assertEquals(1, response.topicCount)
            assertEquals(1, response.commentCount)
            assertEquals(1, response.articleCount)
            assertEquals(1, response.socialCount)
            assertEquals(4, response.totalCount)
            assertEquals(
                listOf("social-kotlin", "article-kotlin", "comment-kotlin", "topic-kotlin"),
                response.results.map { it.id },
                "results are ordered by published time descending across types",
            )

            val topic = response.results.single { it.type == GlobalSearchType.TOPIC }
            assertEquals("NMB 匿名版", topic.sourceName)
            assertEquals("Topic title", topic.title)
            assertEquals("summary with markup", topic.snippet)
            assertEquals("author", topic.author)

            val comment = response.results.single { it.type == GlobalSearchType.COMMENT }
            assertEquals("topic-kotlin", comment.contextId)
            // NMB floor 1 in the cache is a page row, not the OP: index/search copy uses
            // the post reference instead of a fabricated floor.
            assertEquals("No.comment-kotlin", comment.title)

            val article = response.results.single { it.type == GlobalSearchType.ARTICLE }
            assertEquals("Reader Feed", article.sourceName)
            assertEquals("description text", article.snippet)

            val social = response.results.single { it.type == GlobalSearchType.SOCIAL }
            assertEquals("Mastodon", social.sourceName)
            assertEquals("@handle", social.author)
        }
    }

    @Test
    fun typeSubsetOnlySearchesAndCountsRequestedCaches() = runBlocking {
        TestDb().use { db ->
            insertSearchFixture(db)
            val repository = GlobalSearchRepositoryImpl(db.database, TestSourceCatalog())

            val response = repository.search(
                query = "kotlin",
                types = setOf(GlobalSearchType.TOPIC),
                limitPerType = 1,
            )

            assertEquals(1, response.topicCount)
            assertEquals(0, response.commentCount)
            assertEquals(0, response.articleCount)
            assertEquals(0, response.socialCount)
            assertEquals(listOf(GlobalSearchType.TOPIC), response.results.map { it.type })
        }
    }

    @Test
    fun limitIsAppliedPerTypeAndUnknownSourceFallsBackToSourceId() = runBlocking {
        TestDb().use { db ->
            insertSearchFixture(db)
            val repository = GlobalSearchRepositoryImpl(db.database, TestSourceCatalog())

            val response = repository.search("kotlin", limitPerType = 1)

            assertEquals(4, response.results.size)
            assertEquals("nmb", response.results.single { it.type == GlobalSearchType.TOPIC }.sourceName)
            assertTrue(response.results.all { it.snippet.length <= 220 })
        }
    }

    @Test
    fun shortOrBlankQueriesAndEmptyTypesReturnEmptyWithoutTouchingCaches() = runBlocking {
        TestDb().use { db ->
            insertSearchFixture(db)
            val repository = GlobalSearchRepositoryImpl(db.database, TestSourceCatalog())

            val short = repository.search(" k ")
            assertEquals("k", short.query)
            assertTrue(short.results.isEmpty())
            assertEquals(0L, short.totalCount)

            val blank = repository.search("   ")
            assertEquals("", blank.query)
            assertTrue(blank.results.isEmpty())

            val noTypes = repository.search("kotlin", types = emptySet())
            assertTrue(noTypes.results.isEmpty())
            assertTrue(noTypes.totalCount == 0L)
        }
    }

    @Test
    fun invalidLimitFailsFast() = runBlocking {
        TestDb().use { db ->
            insertSearchFixture(db)
            val repository = GlobalSearchRepositoryImpl(db.database, TestSourceCatalog())

            assertFailsWith<IllegalArgumentException> { repository.search("kotlin", limitPerType = 0) }
            assertFailsWith<IllegalArgumentException> { repository.search("kotlin", limitPerType = 51) }
            Unit
        }
    }

    @Test
    fun longHtmlSnippetIsStrippedAndTruncated() = runBlocking {
        TestDb().use { db ->
            val repository = GlobalSearchRepositoryImpl(db.database, TestSourceCatalog())
            db.database.topicQueries.upsertTopic(
                topic(
                    id = "long",
                    title = "kotlin long",
                    summary = "<b>" + "ha ".repeat(150) + "</b>",
                    createdAt = 1,
                )
            )

            val result = repository.search("kotlin").results.single()

            assertTrue("<b>" !in result.snippet)
            assertEquals(220, result.snippet.length)
        }
    }

    private suspend fun insertSearchFixture(db: TestDb) {
        db.database.topicQueries.upsertTopic(
            topic(
                id = "topic-kotlin",
                title = "Topic title",
                summary = "<p>summary with <b>markup</b></p>",
                createdAt = 10,
            )
        )
        db.database.commentQueries.upsertComment(
            ai.saniou.thread.db.table.forum.Comment(
                id = "comment-kotlin",
                sourceId = "nmb",
                topicId = "topic-kotlin",
                page = 1,
                userHash = "hash",
                admin = 0,
                title = null,
                createdAt = 20,
                content = "kotlin reply",
                authorName = "author",
                floor = 1,
                replyToId = null,
                agreeCount = null,
                disagreeCount = null,
                subCommentCount = 0,
                authorLevel = null,
                isPo = false,
            )
        )
        db.database.feedSourceQueries.insertFeedSource(
            id = "feed", name = "Reader Feed", url = "https://reader.test/rss", type = "RSS",
            description = null, iconUrl = null, lastUpdate = 0, selectorConfig = null,
            autoRefresh = 0, refreshInterval = 60_000,
        )
        db.database.articleQueries.insertArticle(
            id = "article-kotlin",
            feedSourceId = "feed",
            title = "Article kotlin",
            description = "<i>description text</i>",
            content = "body",
            link = "https://reader.test/article-kotlin",
            author = "article-author",
            publishDate = 30,
            isRead = 0,
            isBookmarked = 0,
            imageUrl = null,
            rawContent = null,
        )
        db.database.socialQueries.upsertSocialSource(
            id = "mastodon", displayName = "Mastodon", baseUrl = "https://social.test",
            enabled = 1, lastSyncAt = null,
        )
        db.database.socialQueries.upsertSocialPost(
            id = "social-kotlin",
            sourceId = "mastodon",
            authorId = "author",
            authorName = "Social Author",
            authorHandle = "@handle",
            authorAvatarUrl = null,
            authorVerified = 0,
            body = "kotlin social body",
            createdAt = 40,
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

    private fun topic(
        id: String,
        title: String,
        summary: String,
        createdAt: Long,
        content: String? = "kotlin body",
    ) = Topic(
        id = id,
        sourceId = "nmb",
        channelId = "4",
        commentCount = 0,
        authorId = "author",
        authorName = "author",
        title = title,
        content = content,
        summary = summary,
        agreeCount = null,
        disagreeCount = null,
        isCollected = null,
        createdAt = createdAt,
        lastReplyAt = createdAt,
        lastVisitedAt = null,
        lastViewedCommentId = null,
    )
}
