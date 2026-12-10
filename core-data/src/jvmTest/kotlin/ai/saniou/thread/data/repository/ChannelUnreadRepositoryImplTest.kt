package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.forum.Topic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The rail's 版块 badge is only honest if it counts the topics the reader actually has not
 * opened. These cases pin the aggregate to the two local read markers, so a zero, an absent
 * channel and a real sum stay three different answers.
 */
class ChannelUnreadRepositoryImplTest {

    @Test
    fun countsTopicsWithoutAnyReadMarker() = runBlocking {
        TestDb().use { db ->
            val queries = db.database.topicQueries
            queries.upsertTopic(topic(id = "a", channelId = "10"))
            queries.upsertTopic(topic(id = "b", channelId = "10"))
            // Opened in the reader: lastViewedCommentId set, visit time untouched.
            queries.upsertTopic(topic(id = "read-in-reader", channelId = "10"))
            queries.updateTopicLastReadCommentId("311", "nmb", "read-in-reader")
            // Marked read from the feed: lastVisitedAt set, no floor marker.
            queries.upsertTopic(topic(id = "read-in-feed", channelId = "10"))
            queries.updateTopicLastAccessTime(1_000, "nmb", "read-in-feed")

            val counts = ChannelUnreadRepositoryImpl(db.database).observeUnreadCounts().first()

            assertEquals(1, counts.size)
            assertEquals("10", counts.single().channelId)
            assertEquals("nmb", counts.single().sourceId)
            assertEquals(2, counts.single().unread)
        }
    }

    @Test
    fun reportsNothingWhenEveryTopicIsRead() = runBlocking {
        TestDb().use { db ->
            val queries = db.database.topicQueries
            queries.upsertTopic(topic(id = "read", channelId = "10"))
            queries.updateTopicLastReadCommentId("7", "nmb", "read")

            val counts = ChannelUnreadRepositoryImpl(db.database).observeUnreadCounts().first()

            // Empty — not `[ChannelUnreadCount(10, 0)]`; a zero count would paint a badge.
            assertTrue(counts.isEmpty(), "a fully read channel must not report a count: $counts")
        }
    }

    @Test
    fun reportsNothingWhenTheCacheIsEmpty() = runBlocking {
        TestDb().use { db ->
            val counts = ChannelUnreadRepositoryImpl(db.database).observeUnreadCounts().first()

            assertTrue(counts.isEmpty(), "no cached topics must mean no data: $counts")
        }
    }

    @Test
    fun separatesChannelsAndSkipsTopicsWithoutAChannel() = runBlocking {
        TestDb().use { db ->
            val queries = db.database.topicQueries
            queries.upsertTopic(topic(id = "1", channelId = "10"))
            queries.upsertTopic(topic(id = "2", channelId = "11"))
            queries.upsertTopic(topic(id = "3", channelId = "11"))
            queries.upsertTopic(topic(id = "4", channelId = ""))
            queries.upsertTopic(topic(id = "5", channelId = "10", sourceId = "tieba"))

            val counts = ChannelUnreadRepositoryImpl(db.database).observeUnreadCounts().first()
                .associateBy { it.sourceId to it.channelId }

            assertEquals(setOf("nmb" to "10", "nmb" to "11", "tieba" to "10"), counts.keys)
            assertEquals(1, counts["nmb" to "10"]?.unread)
            assertEquals(2, counts["nmb" to "11"]?.unread)
            assertEquals(1, counts["tieba" to "10"]?.unread)
        }
    }

    private fun topic(id: String, channelId: String, sourceId: String = "nmb") = Topic(
        id = id,
        sourceId = sourceId,
        channelId = channelId,
        commentCount = 4,
        authorId = "u",
        authorName = "作者",
        title = id,
        content = id,
        summary = id,
        agreeCount = 0,
        disagreeCount = 0,
        isCollected = false,
        createdAt = 1_000,
        lastReplyAt = 1_000,
        lastVisitedAt = null,
        lastViewedCommentId = null,
    )
}
