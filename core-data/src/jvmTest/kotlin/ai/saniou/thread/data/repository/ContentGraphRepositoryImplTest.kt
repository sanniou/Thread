package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.Tag
import ai.saniou.thread.db.table.TopicTag
import ai.saniou.thread.db.table.forum.Comment
import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.content.ContentEdge
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.ContentRelationKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class ContentGraphRepositoryImplTest {
    @Test
    fun topicRebuildDerivesSameAuthorSameTagAndReferenceEdgesWithoutSelfEdges() = runBlocking {
        TestDb().use { db ->
            insertTag(db)
            insertTopic(db, id = "t1", author = "alice", content = "see /t/999 and /p/1000")
            insertTopic(db, id = "t2", author = "alice")
            insertTopic(db, id = "t3", author = "bob")
            insertTopic(db, id = "t4", author = "carol")
            tagTopic(db, "t1", "kotlin")
            tagTopic(db, "t3", "kotlin")

            val repository = ContentGraphRepositoryImpl(db.database)
            val count = repository.rebuild(topicRef("nmb", "t1"))

            assertEquals(4, count)
            val edges = relatedEdges(db, "nmb", "t1")
            assertEquals(
                setOf(
                    "TOPIC:t2:SAME_AUTHOR",
                    "TOPIC:t3:SAME_TAG",
                    "TOPIC:999:REFERENCES",
                    "TOPIC:1000:REFERENCES",
                ),
                edges.map { "${it.toKind}:${it.toId}:${it.relation}" }.toSet(),
            )

            val second = repository.rebuild(topicRef("nmb", "t1"))
            assertEquals(4, second, "rebuild must replace instead of duplicating")
            assertEquals(4, relatedEdges(db, "nmb", "t1").size)
        }
    }

    @Test
    fun commentRebuildAddsTopicParentReplyAndReferencedTopics() = runBlocking {
        TestDb().use { db ->
            insertTopic(db, id = "t1")
            insertComment(db, id = "c2", topicId = "t1", replyTo = "c1", content = "ref /t/777")
            insertComment(db, id = "c3", topicId = "t1", replyTo = "c3", content = "self reply")

            val repository = ContentGraphRepositoryImpl(db.database)
            val count = repository.rebuild(commentRef("nmb", "c2", "t1"))
            assertEquals(3, count)
            assertEquals(
                setOf(
                    "TOPIC:t1:REPLY_TO",
                    "COMMENT:c1:REPLY_TO",
                    "TOPIC:777:REFERENCES",
                ),
                relatedEdges(db, "nmb", "c2").map { "${it.toKind}:${it.toId}:${it.relation}" }.toSet(),
            )

            val selfOnly = repository.rebuild(commentRef("nmb", "c3", "t1"))
            assertEquals(1, selfOnly)
            assertEquals(
                listOf("TOPIC:t1:REPLY_TO"),
                relatedEdges(db, "nmb", "c3").map { "${it.toKind}:${it.toId}:${it.relation}" },
            )
        }
    }

    @Test
    fun articleRebuildUsesAuthorAndSkipsUnknownOrAnonymousArticles() = runBlocking {
        TestDb().use { db ->
            insertArticle(db, id = "a1", author = "alice", publishDate = 20)
            insertArticle(db, id = "a2", author = "alice", publishDate = 30)
            insertArticle(db, id = "a3", author = "bob", publishDate = 40)
            insertArticle(db, id = "a4", author = null, publishDate = 50)

            val repository = ContentGraphRepositoryImpl(db.database)

            assertEquals(1, repository.rebuild(articleRef("a1")))
            assertEquals(0, repository.rebuild(articleRef("a4")))
            assertEquals(0, repository.rebuild(articleRef("missing")))
            assertEquals(
                listOf("ARTICLE:a2:SAME_AUTHOR"),
                relatedEdges(db, "", "a1").map { "${it.toKind}:${it.toId}:${it.relation}" },
            )
        }
    }

    @Test
    fun socialRebuildLinksReplyRepostAndSameAuthorAndDeduplicates() = runBlocking {
        TestDb().use { db ->
            insertSocialPost(db, id = "p1", author = "alice", replyTo = "p0", repostOf = "p9")
            insertSocialPost(db, id = "p2", author = "alice")
            insertSocialPost(db, id = "p3", author = "bob")

            val repository = ContentGraphRepositoryImpl(db.database)
            val count = repository.rebuild(socialRef("mastodon", "p1"))

            assertEquals(3, count)
            assertEquals(
                setOf(
                    "SOCIAL_POST:p0:REPLY_TO",
                    "SOCIAL_POST:p9:REPOST_OF",
                    "SOCIAL_POST:p2:SAME_AUTHOR",
                ),
                relatedEdges(db, "mastodon", "p1")
                    .map { "${it.toKind}:${it.toId}:${it.relation}" }.toSet(),
            )
        }
    }

    @Test
    fun upsertAndRemoveForDeleteIncomingAndOutgoingEdges() = runBlocking {
        TestDb().use { db ->
            val repository = ContentGraphRepositoryImpl(db.database)
            val a = topicRef("nmb", "a")
            val b = topicRef("nmb", "b")
            val c = topicRef("nmb", "c")
            repository.upsert(ContentEdge(a, b, ContentRelationKind.REFERENCES, 0.9f, Instant.fromEpochMilliseconds(1)))
            repository.upsert(ContentEdge(c, a, ContentRelationKind.REFERENCES, 0.9f, Instant.fromEpochMilliseconds(2)))
            assertEquals(2, db.database.contentGraphQueries.countAllContentEdges().executeAsOne())

            repository.removeFor(a)

            assertEquals(0, db.database.contentGraphQueries.countAllContentEdges().executeAsOne())
        }
    }

    private fun relatedEdges(db: TestDb, sourceId: String, id: String) =
        db.database.contentGraphQueries.getRelatedEdges(
            fromKind = ContentReferenceKind.TOPIC.name,
            fromId = id,
            fromSourceId = sourceId,
            limit = 100,
            offset = 0,
        ).executeAsList().ifEmpty {
            db.database.contentGraphQueries.getRelatedEdges(
                fromKind = ContentReferenceKind.COMMENT.name,
                fromId = id,
                fromSourceId = sourceId,
                limit = 100,
                offset = 0,
            ).executeAsList()
        }.ifEmpty {
            db.database.contentGraphQueries.getRelatedEdges(
                fromKind = ContentReferenceKind.ARTICLE.name,
                fromId = id,
                fromSourceId = sourceId,
                limit = 100,
                offset = 0,
            ).executeAsList()
        }.ifEmpty {
            db.database.contentGraphQueries.getRelatedEdges(
                fromKind = ContentReferenceKind.SOCIAL_POST.name,
                fromId = id,
                fromSourceId = sourceId,
                limit = 100,
                offset = 0,
            ).executeAsList()
        }

    private fun topicRef(sourceId: String, id: String) =
        ContentReference(ContentReferenceKind.TOPIC, id, sourceId)

    private fun commentRef(sourceId: String, id: String, topicId: String) =
        ContentReference(ContentReferenceKind.COMMENT, id, sourceId, parentId = topicId)

    private fun articleRef(id: String) = ContentReference(ContentReferenceKind.ARTICLE, id)

    private fun socialRef(sourceId: String, id: String) =
        ContentReference(ContentReferenceKind.SOCIAL_POST, id, sourceId)

    private suspend fun insertTag(db: TestDb) {
        db.database.tagQueries.insert(Tag("kotlin", "Kotlin", null, null, null, TagType.SYSTEM))
    }

    private suspend fun tagTopic(db: TestDb, topicId: String, tagId: String) {
        db.database.topicTagQueries.insert(TopicTag("nmb", topicId, tagId))
    }

    private suspend fun insertTopic(
        db: TestDb,
        id: String,
        author: String = "author",
        content: String? = null,
    ) {
        db.database.topicQueries.upsertTopic(
            Topic(
                id = id,
                sourceId = "nmb",
                channelId = "4",
                commentCount = 0,
                authorId = author,
                authorName = author,
                title = "Topic $id",
                content = content,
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

    private suspend fun insertComment(
        db: TestDb,
        id: String,
        topicId: String,
        replyTo: String?,
        content: String,
    ) {
        db.database.commentQueries.upsertComment(
            Comment(
                id = id,
                sourceId = "nmb",
                topicId = topicId,
                page = 1,
                userHash = "hash",
                admin = 0,
                title = null,
                createdAt = 1,
                content = content,
                authorName = "Author",
                floor = id.last().digitToIntOrNull()?.toLong() ?: 1,
                replyToId = replyTo,
                agreeCount = null,
                disagreeCount = null,
                subCommentCount = 0,
                authorLevel = null,
                isPo = false,
            )
        )
    }

    private suspend fun insertArticle(
        db: TestDb,
        id: String,
        author: String?,
        publishDate: Long,
    ) {
        db.database.feedSourceQueries.insertFeedSource(
            id = "feed", name = "Feed", url = "https://reader.test/rss", type = "RSS",
            description = null, iconUrl = null, lastUpdate = 0, selectorConfig = null,
            autoRefresh = 0, refreshInterval = 60_000,
        )
        db.database.articleQueries.insertArticle(
            id = id, feedSourceId = "feed", title = "Article $id", description = "",
            content = "", link = "https://reader.test/$id", author = author,
            publishDate = publishDate, isRead = 0, isBookmarked = 0,
            imageUrl = null, rawContent = null,
        )
    }

    private suspend fun insertSocialPost(
        db: TestDb,
        id: String,
        author: String,
        replyTo: String? = null,
        repostOf: String? = null,
    ) {
        db.database.socialQueries.upsertSocialSource(
            id = "mastodon", displayName = "Mastodon", baseUrl = "https://social.test",
            enabled = 1, lastSyncAt = null,
        )
        db.database.socialQueries.upsertSocialPost(
            id = id,
            sourceId = "mastodon",
            authorId = author,
            authorName = author,
            authorHandle = null,
            authorAvatarUrl = null,
            authorVerified = 0,
            body = "post $id",
            createdAt = 1,
            contentWarning = null,
            mediaJson = "[]",
            interactionCountsJson = "{}",
            permittedInteractionsJson = "[]",
            activeInteractionsJson = "[]",
            canonicalUrl = null,
            replyToId = replyTo,
            repostOfId = repostOf,
        )
    }
}
