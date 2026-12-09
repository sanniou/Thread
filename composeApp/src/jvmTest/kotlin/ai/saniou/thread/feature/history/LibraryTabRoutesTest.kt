package ai.saniou.thread.feature.history

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.feature.readlater.ReadLaterRow
import ai.saniou.thread.feature.readlater.readLaterRoute
import ai.saniou.thread.feature.shell.WorkbenchRoutes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant

/**
 * Route grammar for the two Library tabs.
 *
 * A row stores an identity, never a route, so this is the one place that decides
 * where a row opens. An identity the shell cannot address must map to null: the
 * row still renders, but no control promises a destination that does not exist.
 */
class LibraryTabRoutesTest {

    @Test
    fun historyPostOpensItsOwnThreadWithTheStoredSource() {
        val route = historyRoute(postRow(sourceId = "nmb", topicId = "42"))

        assertEquals(WorkbenchRoutes.Thread, route?.name)
        assertEquals("nmb", route?.arguments?.get("source"))
        assertEquals("42", route?.arguments?.get("thread"))
    }

    @Test
    fun historyArticleOpensTheReaderUnderTheFeedSourceId() {
        val route = historyRoute(articleRow(articleId = "a1"))

        assertEquals(WorkbenchRoutes.Article, route?.name)
        assertEquals("feed", route?.arguments?.get("source"))
        assertEquals("a1", route?.arguments?.get("article"))
    }

    @Test
    fun readLaterTopicOpensItsThreadAndArticleOpensTheReader() {
        val topic = readLaterRoute(readLaterRow("nmb", "Topic", "7"))
        assertEquals(WorkbenchRoutes.Thread, topic?.name)
        assertEquals("7", topic?.arguments?.get("thread"))

        val article = readLaterRoute(readLaterRow("feed", "Article", "a9"))
        assertEquals(WorkbenchRoutes.Article, article?.name)
        assertEquals("a9", article?.arguments?.get("article"))
    }

    @Test
    fun anUnknownStoredSourceTypeMapsToNoRouteInsteadOfAGuess() {
        assertNull(readLaterRoute(readLaterRow("nmb", "Video", "9")))
    }

    @Test
    fun aRowWithoutAnIdentityCannotEvenBeBuilt() {
        // The route helper's blank-identity branch is unreachable by construction:
        // the domain model refuses a row without a source and a target, so the list
        // can never render an unopenable pointer.
        assertFailsWith<IllegalArgumentException> { readLaterRow("", "Topic", "9") }
        assertFailsWith<IllegalArgumentException> { readLaterRow("nmb", "Topic", "") }
    }

    private fun postRow(sourceId: String, topicId: String) = HistoryRow(
        item = HistoryPost(
            post = Topic(
                id = topicId,
                channelId = "4",
                channelName = "Channel",
                title = "Title",
                content = "content",
                summary = null,
                author = Author(id = "a", name = "Author"),
                createdAt = Instant.fromEpochMilliseconds(1),
                commentCount = 0,
                sourceId = sourceId,
                sourceName = sourceId,
                sourceUrl = "https://forum.test/t/$topicId",
            ),
            accessTime = Instant.fromEpochMilliseconds(2),
            historyId = 1,
        ),
        title = "Title",
        sourceName = sourceId,
        relativeLabel = "1 小时前",
        absoluteLabel = "2026-12-05 10:00",
    )

    private fun articleRow(articleId: String) = HistoryRow(
        item = HistoryArticle(
            article = Article(
                id = articleId,
                feedSourceId = "feed",
                title = "Article",
                description = "",
                content = "",
                link = "https://feed.test/a1",
                publishDate = Instant.fromEpochMilliseconds(1),
            ),
            sourceName = "feed",
            accessTime = Instant.fromEpochMilliseconds(2),
            historyId = 2,
        ),
        title = "Article",
        sourceName = "feed",
        relativeLabel = "1 小时前",
        absoluteLabel = "2026-12-05 10:00",
    )

    private fun readLaterRow(sourceId: String, sourceType: String, targetId: String) = ReadLaterRow(
        item = ReadLaterItem(
            id = ReadLaterItem.idOf(sourceId, sourceType, targetId),
            sourceId = sourceId,
            sourceType = sourceType,
            targetId = targetId,
            title = "Title",
            excerpt = null,
            url = null,
            createdAt = Instant.fromEpochMilliseconds(3),
        ),
        sourceName = sourceId,
        relativeLabel = "1 小时前",
        absoluteLabel = "2026-12-05 10:00",
    )
}
