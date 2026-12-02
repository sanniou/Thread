package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.reader.Article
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
