package ai.saniou.thread.data.repository

import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.db.table.forum.Comment
import ai.saniou.thread.domain.cache.CacheResource
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ReactionConnector
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReactionRepositoryImplTest {
    @Test
    fun unsupportedSourceReturnsFailuresForEveryReaction() = runBlocking {
        TestDb().use { db ->
            val repository = ReactionRepositoryImpl(
                registry = DefaultConnectorRegistry(sources = emptySet()),
                database = db.database,
                freshnessStore = CacheFreshnessStore(db.database),
            )

            assertTrue(repository.upvoteTopic("ghost", "t1").isFailure)
            assertTrue(repository.downvoteTopic("ghost", "t1").isFailure)
            assertTrue(repository.submitNotInterested("ghost", "t1").isFailure)
        }
    }

    @Test
    fun reactionsRequireCachedRepliesAndTargetTheRootPost() = runBlocking {
        TestDb().use { db ->
            val connector = RecordingReactionConnector()
            val freshness = CacheFreshnessStore(db.database)
            val repository = ReactionRepositoryImpl(
                registry = DefaultConnectorRegistry(
                    sources = emptySet(),
                    reactionConnectors = setOf(connector),
                ),
                database = db.database,
                freshnessStore = freshness,
            )

            val missing = repository.upvoteTopic("nmb", "t1")
            assertEquals(
                "请先加载主题回复，以确定主贴 ID",
                missing.exceptionOrNull()?.message,
            )
            assertTrue(connector.calls.isEmpty())

            insertComment(db, "c2", floor = 2)
            insertComment(db, "c1", floor = 1)
            freshness.markFresh(CacheFreshnessStore.topic("nmb", "t1"))

            assertTrue(repository.upvoteTopic("nmb", "t1").isSuccess)
            assertEquals(listOf("upvote:t1:c1"), connector.calls)
            assertFalse(
                freshness.isFresh(
                    CacheFreshnessStore.topic("nmb", "t1"),
                    DefaultCachePolicyProvider().policy("nmb", CacheResource.TOPIC_DETAIL),
                )
            )

            assertTrue(repository.downvoteTopic("nmb", "t1").isSuccess)
            assertEquals(listOf("upvote:t1:c1", "downvote:t1:c1"), connector.calls)
        }
    }

    @Test
    fun notInterestedForwardsAllOpaqueParameters() = runBlocking {
        TestDb().use { db ->
            val connector = RecordingReactionConnector()
            val repository = ReactionRepositoryImpl(
                registry = DefaultConnectorRegistry(
                    sources = emptySet(),
                    reactionConnectors = setOf(connector),
                ),
                database = db.database,
                freshnessStore = CacheFreshnessStore(db.database),
            )

            val result = repository.submitNotInterested(
                sourceId = "nmb",
                topicId = "t1",
                channelId = "4",
                reasonIds = "1,2",
                extra = "why",
                clickTimeMs = 99,
            )

            assertEquals("submitted", result.getOrThrow())
            assertEquals(listOf("dislike:t1:4:1,2:why:99"), connector.calls)
        }
    }

    private suspend fun insertComment(db: TestDb, id: String, floor: Long) {
        db.database.commentQueries.upsertComment(
            Comment(
                id = id, sourceId = "nmb", topicId = "t1", page = 1, userHash = "h",
                admin = 0, title = null, createdAt = 1, content = "reply", authorName = "A",
                floor = floor, replyToId = null, agreeCount = null, disagreeCount = null,
                subCommentCount = 0, authorLevel = null, isPo = false,
            )
        )
    }
}

private class RecordingReactionConnector : ReactionConnector {
    override val sourceId: String = "nmb"
    val calls = mutableListOf<String>()

    override suspend fun upvote(topicId: String, targetPostId: String): Result<Unit> {
        calls += "upvote:$topicId:$targetPostId"
        return Result.success(Unit)
    }

    override suspend fun downvote(topicId: String, targetPostId: String): Result<Unit> {
        calls += "downvote:$topicId:$targetPostId"
        return Result.success(Unit)
    }

    override suspend fun submitNotInterested(
        topicId: String,
        channelId: String?,
        reasonIds: String,
        extra: String,
        clickTimeMs: Long,
    ): Result<String> {
        calls += "dislike:$topicId:$channelId:$reasonIds:$extra:$clickTimeMs"
        return Result.success("submitted")
    }
}
