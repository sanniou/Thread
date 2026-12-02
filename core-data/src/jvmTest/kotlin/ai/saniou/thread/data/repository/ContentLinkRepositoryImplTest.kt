package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.forum.Comment
import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ContentLinkRepositoryImplTest {
    @Test
    fun threadSchemeResolvesToInternalReferencesWithoutNetwork() = runBlocking {
        TestDb().use { db ->
            val repository = ContentLinkRepositoryImpl(db.database, catalog())
            insertTopic(db, "nmb", "100")
            insertTopic(db, "nmb", "200")
            insertComment(db, sourceId = "nmb", topicId = "100", commentId = "500")

            val topic = assertIs<LinkResolution.Internal>(repository.resolveUrl("thread://forum/nmb/100"))
            assertEquals(ContentReferenceKind.TOPIC, topic.reference.kind)
            assertEquals("100", topic.reference.id)
            assertEquals("nmb", topic.reference.sourceId)
            assertEquals(true, topic.availableOffline)

            val missingTopic = assertIs<LinkResolution.Internal>(repository.resolveUrl("thread://forum/nmb/999"))
            assertEquals(false, missingTopic.availableOffline)

            val article = assertIs<LinkResolution.Internal>(repository.resolveUrl("thread://reader/article-1"))
            assertEquals(ContentReferenceKind.ARTICLE, article.reference.kind)
            assertEquals(false, article.availableOffline)

            val social = assertIs<LinkResolution.Internal>(repository.resolveUrl("thread://social/mastodon/post-1"))
            assertEquals(ContentReferenceKind.SOCIAL_POST, social.reference.kind)
            assertEquals("mastodon", social.reference.sourceId)
            assertEquals(false, social.availableOffline)

            val unsupported = assertIs<LinkResolution.Unsupported>(repository.resolveUrl("thread://unknown/1"))
            assertEquals("仅支持 Thread、HTTP 和 HTTPS 链接", unsupported.reason)
        }
    }

    @Test
    fun localArticleAndSocialLinksAreAvailableOffline() = runBlocking {
        TestDb().use { db ->
            insertArticle(db, id = "article-1", link = "https://reader.test/article-1")
            insertSocialPost(db, sourceId = "mastodon", id = "post-1", url = "https://social.test/p/1")
            val repository = ContentLinkRepositoryImpl(db.database, catalog())

            val article = assertIs<LinkResolution.Internal>(
                repository.resolveUrl("https://reader.test/article-1"),
            )
            assertEquals("article-1", article.reference.id)
            assertEquals("feed", article.reference.sourceId)
            assertEquals(true, article.availableOffline)

            val social = assertIs<LinkResolution.Internal>(
                repository.resolveUrl("https://social.test/p/1"),
            )
            assertEquals("post-1", social.reference.id)
            assertEquals("mastodon", social.reference.sourceId)
            assertEquals(true, social.availableOffline)
        }
    }

    @Test
    fun forumUrlsMapToKnownSourceIdsAndOnlyReportCachedTopics() = runBlocking {
        TestDb().use { db ->
            val repository = ContentLinkRepositoryImpl(db.database, catalog())
            insertTopic(db, "tieba", "300")
            insertTopic(db, "custom", "301")

            val tieba = assertIs<LinkResolution.Internal>(
                repository.resolveUrl("https://tieba.baidu.com/p/300?pn=1"),
            )
            assertEquals("tieba", tieba.reference.sourceId)
            assertEquals("300", tieba.reference.id)
            assertEquals(true, tieba.availableOffline)

            val custom = assertIs<LinkResolution.Internal>(
                repository.resolveUrl("https://forum.example.test/t/301"),
            )
            assertEquals("custom", custom.reference.sourceId)
            assertEquals(true, custom.availableOffline)

            val unknownForum = assertIs<LinkResolution.External>(
                repository.resolveUrl("https://other.example.test/p/1"),
            )
            assertEquals("https://other.example.test/p/1", unknownForum.url)
        }
    }

    @Test
    fun blankAndNonHttpInputsAreUnsupported() = runBlocking {
        TestDb().use { db ->
            val repository = ContentLinkRepositoryImpl(db.database, catalog())

            assertEquals("链接为空", assertIs<LinkResolution.Unsupported>(repository.resolveUrl("   ")).reason)
            assertEquals(
                "仅支持 Thread、HTTP 和 HTTPS 链接",
                assertIs<LinkResolution.Unsupported>(repository.resolveUrl("ftp://example.test/file")).reason,
            )
        }
    }

    @Test
    fun resolveReferenceHandlesEveryKindAndFillsSocialCanonicalUrl() = runBlocking {
        TestDb().use { db ->
            insertTopic(db, "nmb", "100")
            insertComment(db, sourceId = "nmb", topicId = "100", commentId = "500")
            insertArticle(db, id = "article-1", link = "https://reader.test/article-1")
            insertSocialPost(db, sourceId = "mastodon", id = "post-1", url = "https://social.test/p/1")
            val repository = ContentLinkRepositoryImpl(db.database, catalog())

            val topic = assertIs<LinkResolution.Internal>(
                repository.resolveReference(topicRef("nmb", "100")),
            )
            assertEquals(true, topic.availableOffline)

            val comment = assertIs<LinkResolution.Internal>(
                repository.resolveReference(
                    ContentReference(ContentReferenceKind.COMMENT, "500", "nmb", parentId = "100"),
                )
            )
            assertEquals(true, comment.availableOffline)

            val article = assertIs<LinkResolution.Internal>(
                repository.resolveReference(ContentReference(ContentReferenceKind.ARTICLE, "article-1")),
            )
            assertEquals(true, article.availableOffline)

            val socialAvailable = assertIs<LinkResolution.Internal>(
                repository.resolveReference(
                    ContentReference(ContentReferenceKind.SOCIAL_POST, "post-1", "mastodon"),
                )
            )
            assertEquals(true, socialAvailable.availableOffline)
            assertEquals("https://social.test/p/1", socialAvailable.reference.canonicalUrl)

            val socialMissing = assertIs<LinkResolution.Internal>(
                repository.resolveReference(
                    ContentReference(ContentReferenceKind.SOCIAL_POST, "missing", "mastodon"),
                )
            )
            assertEquals(false, socialMissing.availableOffline)

            val externalHttp = assertIs<LinkResolution.External>(
                repository.resolveReference(
                    ContentReference(
                        ContentReferenceKind.EXTERNAL_URL,
                        "https://outside.test/x",
                        canonicalUrl = "https://outside.test/x",
                    ),
                )
            )
            assertEquals("https://outside.test/x", externalHttp.url)

            val externalBad = assertIs<LinkResolution.Unsupported>(
                repository.resolveReference(
                    ContentReference(ContentReferenceKind.EXTERNAL_URL, "javascript:alert(1)"),
                )
            )
            assertEquals("外部链接协议不受支持", externalBad.reason)
        }
    }

    private fun catalog() = TestSourceCatalog(
        descriptors = listOf(
            SourceDescriptor("nmb", SourceType.NMB, "NMB"),
            SourceDescriptor("tieba", SourceType.TIEBA, "Tieba"),
            SourceDescriptor(
                id = "custom",
                type = SourceType.DISCOURSE,
                displayName = "Custom",
                baseUrl = "https://forum.example.test",
            ),
        )
    )

    private fun topicRef(sourceId: String, id: String) =
        ContentReference(ContentReferenceKind.TOPIC, id, sourceId)

    private suspend fun insertTopic(db: TestDb, sourceId: String, id: String) {
        db.database.topicQueries.upsertTopic(
            Topic(
                id = id,
                sourceId = sourceId,
                channelId = "4",
                commentCount = 0,
                authorId = "author",
                authorName = "Author",
                title = "Topic $id",
                content = null,
                summary = null,
                agreeCount = null,
                disagreeCount = null,
                isCollected = null,
                createdAt = 1,
                lastReplyAt = 1,
                lastVisitedAt = null,
                lastViewedCommentId = null,
            )
        )
    }

    private suspend fun insertComment(db: TestDb, sourceId: String, topicId: String, commentId: String) {
        db.database.commentQueries.upsertComment(
            Comment(
                id = commentId,
                sourceId = sourceId,
                topicId = topicId,
                page = 1,
                userHash = "hash",
                admin = 0,
                title = null,
                createdAt = 1,
                content = "reply",
                authorName = "Author",
                floor = 1,
                replyToId = null,
                agreeCount = null,
                disagreeCount = null,
                subCommentCount = 0,
                authorLevel = null,
                isPo = false,
            )
        )
    }

    private suspend fun insertArticle(db: TestDb, id: String, link: String) {
        db.database.feedSourceQueries.insertFeedSource(
            id = "feed", name = "Feed", url = "https://reader.test/rss", type = "RSS",
            description = null, iconUrl = null, lastUpdate = 0, selectorConfig = null,
            autoRefresh = 0, refreshInterval = 60_000,
        )
        db.database.articleQueries.insertArticle(
            id = id, feedSourceId = "feed", title = "Article", description = "",
            content = "", link = link, author = null, publishDate = 1,
            isRead = 0, isBookmarked = 0, imageUrl = null, rawContent = null,
        )
    }

    private suspend fun insertSocialPost(db: TestDb, sourceId: String, id: String, url: String) {
        db.database.socialQueries.upsertSocialSource(
            id = sourceId, displayName = "Social", baseUrl = "https://social.test",
            enabled = 1, lastSyncAt = null,
        )
        db.database.socialQueries.upsertSocialPost(
            id = id,
            sourceId = sourceId,
            authorId = "author",
            authorName = "Author",
            authorHandle = "@author",
            authorAvatarUrl = null,
            authorVerified = 0,
            body = "post body",
            createdAt = 1,
            contentWarning = null,
            mediaJson = "[]",
            interactionCountsJson = "{}",
            permittedInteractionsJson = "[]",
            activeInteractionsJson = "[]",
            canonicalUrl = url,
            replyToId = null,
            repostOfId = null,
        )
    }
}
