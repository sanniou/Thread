package ai.saniou.thread.data.repository

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class TopicOrderingFallbackTest {

    @Test
    fun aRowWithNoActivityTimeSortsByItsCreationTimeNotAsTheEpoch() = runBlocking {
        // Existing rows still hold `lastReplyAt = 0`; every ORDER BY used to read that as 1970
        // and sink them below the whole table. `MAX(lastReplyAt, createdAt)` keeps them in a
        // believable position without a backfill migration.
        TestDb().use { db ->
            val queries = db.database.topicQueries
            queries.upsertTopic(topic(db, id = "unknown-activity", createdAt = 2_000, lastReplyAt = 0))
            queries.upsertTopic(topic(db, id = "old-reply", createdAt = 1_000, lastReplyAt = 1_500))

            val recent = queries.getRecentTopicsForCollection(limit = 10, offset = 0).executeAsList()

            assertEquals(listOf("unknown-activity", "old-reply"), recent.map { it.id })
        }
    }

    private fun topic(
        db: TestDb,
        id: String,
        createdAt: Long,
        lastReplyAt: Long,
    ) = ai.saniou.thread.db.table.forum.Topic(
        id = id,
        sourceId = "nmb",
        channelId = "4",
        commentCount = 0,
        authorId = "u",
        authorName = "作者",
        title = id,
        content = id,
        summary = id,
        agreeCount = 0,
        disagreeCount = 0,
        isCollected = false,
        createdAt = createdAt,
        lastReplyAt = lastReplyAt,
        lastVisitedAt = null,
        lastViewedCommentId = null,
    )
}
