package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.reader.Article
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class HistoryRepositoryImplTest {
    @Test
    fun addToHistoryPersistsPostAndArticleRowsWithDeduplicatingKeys() = runBlocking {
        TestDb().use { db ->
            val repository = HistoryRepositoryImpl(db.database, TestSourceCatalog())
            val topic = topic("t1", "nmb")
            val article = article("a1", "feed")

            repository.addToHistory(HistoryPost(topic, Instant.fromEpochMilliseconds(1)))
            repository.addToHistory(HistoryArticle(article, "Feed", Instant.fromEpochMilliseconds(2)))
            repository.addToHistory(HistoryPost(topic, Instant.fromEpochMilliseconds(3)))

            assertEquals(2, db.database.historyQueries.countAllHistory().executeAsOne())
            assertEquals(1, db.database.historyQueries.countPostHistory().executeAsOne())
            assertEquals(1, db.database.historyQueries.countArticleHistory().executeAsOne())
            val rows = db.database.historyQueries.getAllHistoryIds(10, 0).executeAsList()
            val postRow = rows.single { it.type == "post" }
            assertEquals("t1", postRow.itemId)
            assertEquals("nmb", postRow.sourceId)
            val articleRow = rows.single { it.type == "article" }
            assertEquals("a1", articleRow.itemId)
            assertEquals("feed", articleRow.sourceId)
        }
    }

    @Test
    fun clearHistoryRemovesEveryRow() = runBlocking {
        TestDb().use { db ->
            val repository = HistoryRepositoryImpl(db.database, TestSourceCatalog())
            repository.addToHistory(HistoryPost(topic("t1", "nmb"), Instant.fromEpochMilliseconds(1)))
            repository.addToHistory(
                HistoryArticle(article("a1", "feed"), "Feed", Instant.fromEpochMilliseconds(2)),
            )
            assertEquals(2, db.database.historyQueries.countAllHistory().executeAsOne())

            repository.clearHistory()

            assertEquals(0, db.database.historyQueries.countAllHistory().executeAsOne())
            assertEquals(0, db.database.historyQueries.countPostHistory().executeAsOne())
        }
    }

    @Test
    fun observeRecentHonorsLimitAndReturnsNewestFirstWithoutSchemaChange() = runBlocking {
        TestDb().use { db ->
            db.database.topicQueries.upsertTopic(
                ai.saniou.thread.db.table.forum.Topic(
                    id = "t1",
                    sourceId = "nmb",
                    channelId = "4",
                    commentCount = 0,
                    authorId = "author",
                    authorName = "Author",
                    title = "Older topic",
                    content = "content",
                    summary = "summary",
                    agreeCount = 0,
                    disagreeCount = 0,
                    isCollected = false,
                    createdAt = 1,
                    lastReplyAt = 0,
                    lastVisitedAt = null,
                    lastViewedCommentId = null,
                ),
            )
            db.database.topicQueries.upsertTopic(
                ai.saniou.thread.db.table.forum.Topic(
                    id = "t2",
                    sourceId = "nmb",
                    channelId = "4",
                    commentCount = 0,
                    authorId = "author",
                    authorName = "Author",
                    title = "Newest topic",
                    content = "content",
                    summary = "summary",
                    agreeCount = 0,
                    disagreeCount = 0,
                    isCollected = false,
                    createdAt = 1,
                    lastReplyAt = 0,
                    lastVisitedAt = null,
                    lastViewedCommentId = null,
                ),
            )
            db.database.articleQueries.insertArticle(
                id = "a1",
                feedSourceId = "feed",
                title = "Middle article",
                description = "description",
                content = "content",
                link = "https://reader.test/a1",
                author = null,
                publishDate = 1,
                isRead = 0,
                isBookmarked = 0,
                imageUrl = null,
                rawContent = null,
            )
            db.database.historyQueries.insertHistory("post", "t1", "nmb", 100)
            db.database.historyQueries.insertHistory("article", "a1", "feed", 200)
            db.database.historyQueries.insertHistory("post", "t2", "nmb", 300)

            val repository = HistoryRepositoryImpl(db.database, TestSourceCatalog())

            val recent = repository.observeRecent(limit = 2).first()
            assertEquals(listOf("t2", "a1"), recent.map { history ->
                when (history) {
                    is HistoryPost -> history.post.id
                    is HistoryArticle -> history.article.id
                    is ai.saniou.thread.domain.model.history.HistoryReply -> history.replyId
                }
            })
            assertEquals("Newest topic", (recent.first() as HistoryPost).post.title)

            val limited = repository.observeRecent(limit = 1).first()
            assertEquals(1, limited.size)
            assertEquals("t2", (limited.single() as HistoryPost).post.id)
            assertEquals(3, db.database.historyQueries.countAllHistory().executeAsOne())

            // Queries were added, schema was not: the version stayed at 8 (the
            // inbox actor column is the only v8 change).
            assertEquals(11L, Database.Schema.version)
        }
    }

    private fun topic(id: String, sourceId: String) = Topic(
        id = id,
        channelId = "4",
        channelName = "Channel",
        title = "Topic $id",
        content = "content",
        summary = "summary",
        author = Author(id = "author", name = "Author"),
        createdAt = Instant.fromEpochMilliseconds(1),
        commentCount = 0,
        sourceId = sourceId,
        sourceName = sourceId,
        sourceUrl = "https://forum.test/t/$id",
    )

    private fun article(id: String, feedSourceId: String) = Article(
        id = id,
        feedSourceId = feedSourceId,
        title = "Article $id",
        description = "description",
        content = "content",
        link = "https://reader.test/$id",
        publishDate = Instant.fromEpochMilliseconds(1),
    )
}
