package ai.saniou.thread.data.repository

import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.db.table.forum.Comment
import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.db.table.forum.TopicListing
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.domain.cache.CacheResource
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.PostingConnector
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostRepositoryImplTest {
    @Test
    fun createThreadClearsChannelListingAndCatalogFreshness() = runBlocking {
        TestDb().use { db ->
            val cache = SqlDelightSourceCache(db.database)
            val freshness = CacheFreshnessStore(db.database)
            seedTopicListing(db)
            freshness.markFresh(CacheFreshnessStore.channelCatalog("nmb"))
            val connector = RecordingPostingConnector()
            val repository = PostRepositoryImpl(
                registry = DefaultConnectorRegistry(
                    sources = emptySet(),
                    postingConnectors = setOf(connector),
                ),
                cache = cache,
                freshnessStore = freshness,
            )

            val result = repository.createThread("nmb", "4", PostDraft(content = "hello"))

            assertEquals(PostResult("nmb", postId = "p1", topicId = "t1", message = "ok"), result)
            assertEquals(listOf("thread:4:hello"), connector.calls)
            assertEquals(0L, db.database.topicQueries.countTopicsByChannel("nmb", "4", 0L).executeAsOne())
            assertFalse(
                freshness.isFresh(
                    CacheFreshnessStore.channelCatalog("nmb"),
                    DefaultCachePolicyProvider().policy("nmb", CacheResource.CHANNEL_CATALOG),
                )
            )
        }
    }

    @Test
    fun createReplyClearsCommentsAndBothTopicFreshnessKeys() = runBlocking {
        TestDb().use { db ->
            val cache = SqlDelightSourceCache(db.database)
            val freshness = CacheFreshnessStore(db.database)
            seedTopicListing(db)
            db.database.commentQueries.upsertComment(
                Comment(
                    id = "c1", sourceId = "nmb", topicId = "t1", page = 1, userHash = "h",
                    admin = 0, title = null, createdAt = 1, content = "reply", authorName = "A",
                    floor = 1, replyToId = null, agreeCount = null, disagreeCount = null,
                    subCommentCount = 0, authorLevel = null, isPo = false,
                )
            )
            listOf(
                CacheFreshnessStore.comments("nmb", "t1"),
                CacheFreshnessStore.topic("nmb", "t1"),
            ).forEach { freshness.markFresh(it) }
            val connector = RecordingPostingConnector()
            val repository = PostRepositoryImpl(
                registry = DefaultConnectorRegistry(
                    sources = emptySet(),
                    postingConnectors = setOf(connector),
                ),
                cache = cache,
                freshnessStore = freshness,
            )

            repository.createReply("nmb", "t1", PostDraft(content = "reply"))

            assertEquals(listOf("reply:t1:reply"), connector.calls)
            assertEquals(0L, db.database.commentQueries.countCommentsByTopicId("nmb", "t1").executeAsOne())
            assertFalse(
                freshness.isFresh(
                    CacheFreshnessStore.comments("nmb", "t1"),
                    DefaultCachePolicyProvider().policy("nmb", CacheResource.TOPIC_COMMENTS),
                )
            )
            assertFalse(
                freshness.isFresh(
                    CacheFreshnessStore.topic("nmb", "t1"),
                    DefaultCachePolicyProvider().policy("nmb", CacheResource.TOPIC_DETAIL),
                )
            )
        }
    }

    @Test
    fun unsupportedSourceIsRejectedBeforeTouchingCache() = runBlocking {
        TestDb().use { db ->
            val repository = PostRepositoryImpl(
                registry = DefaultConnectorRegistry(sources = emptySet()),
                cache = SqlDelightSourceCache(db.database),
                freshnessStore = CacheFreshnessStore(db.database),
            )

            val thread = assertFailsWith<UnsupportedOperationException> {
                repository.createThread("ghost", "4", PostDraft())
            }
            assertTrue(thread.message.orEmpty().contains("does not support posting"))
            val reply = assertFailsWith<UnsupportedOperationException> {
                repository.createReply("ghost", "t1", PostDraft())
            }
            assertTrue(reply.message.orEmpty().contains("does not support posting"))
        }
    }

    private suspend fun seedTopicListing(db: TestDb) {
        db.database.topicQueries.upsertTopic(
            Topic(
                id = "t1", sourceId = "nmb", channelId = "4", commentCount = 1,
                authorId = "a", authorName = "A", title = "One", content = null, summary = null,
                agreeCount = null, disagreeCount = null, isCollected = null,
                createdAt = 1, lastReplyAt = 1, lastVisitedAt = null, lastViewedCommentId = null,
            )
        )
        db.database.topicQueries.upsertTopicListing(
            TopicListing("nmb", "t1", "channel", "4", 0, 1, 1),
        )
    }
}

private class RecordingPostingConnector : PostingConnector {
    override val sourceId: String = "nmb"
    val calls = mutableListOf<String>()

    override suspend fun createThread(channelId: String, draft: PostDraft): PostResult {
        calls += "thread:$channelId:${draft.content}"
        return PostResult(sourceId, postId = "p1", topicId = "t1", message = "ok")
    }

    override suspend fun createReply(topicId: String, draft: PostDraft): PostResult {
        calls += "reply:$topicId:${draft.content}"
        return PostResult(sourceId, postId = "p2", topicId = topicId, message = "ok")
    }
}
