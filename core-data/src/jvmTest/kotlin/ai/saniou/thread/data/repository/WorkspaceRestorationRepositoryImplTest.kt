package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkspaceRestorationRepositoryImplTest {
    @Test
    fun topicAndArticleAvailabilityIsResolvedOnlyFromLocalCache() = runBlocking {
        TestDb().use { db ->
            val repository = WorkspaceRestorationRepositoryImpl(db.database)
            db.database.topicQueries.upsertTopic(
                Topic(
                    id = "t1",
                    sourceId = "nmb",
                    channelId = "4",
                    commentCount = 0,
                    authorId = "a",
                    authorName = "A",
                    title = "Cached topic",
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
            db.database.feedSourceQueries.insertFeedSource(
                id = "feed", name = "Feed", url = "https://example.test/rss", type = "RSS",
                description = null, iconUrl = null, lastUpdate = 0, selectorConfig = null,
                autoRefresh = 0, refreshInterval = 60_000,
            )
            db.database.articleQueries.insertArticle(
                id = "a1", feedSourceId = "feed", title = "Cached article", description = "",
                content = "", link = "https://example.test/a1", author = null, publishDate = 1,
                isRead = 0, isBookmarked = 0, imageUrl = null, rawContent = null,
            )

            assertTrue(repository.isAvailable(topic("nmb", "t1")))
            assertFalse(repository.isAvailable(topic("nmb", "missing")))
            assertFalse(repository.isAvailable(topic("tieba", "t1")))
            assertTrue(repository.isAvailable(article("a1")))
            assertFalse(repository.isAvailable(article("missing")))
        }
    }

    private fun topic(sourceId: String, id: String) = RestorableContentReference(
        kind = RestorableContentKind.TOPIC,
        id = id,
        sourceId = sourceId,
        workspace = WorkspaceDestination.FORUM,
    )

    private fun article(id: String) = RestorableContentReference(
        kind = RestorableContentKind.ARTICLE,
        id = id,
        workspace = WorkspaceDestination.READER,
    )
}
