package ai.saniou.thread.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ai.saniou.thread.network.SaniouResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionRepositoryImplTest {

    private fun feed(id: Long, fid: Long) = ai.saniou.thread.data.source.nmb.remote.dto.Feed(
        id = id,
        fid = fid,
        img = "",
        ext = "",
        now = "2026-01-01(四)00:00:00",
        userHash = "hash",
        name = "无名氏",
        email = "",
        title = "串 $id",
        content = "内容",
    )
    @Test
    fun subscriptionKeysArePersistedAndActiveKeyIsObservable() = runBlocking {
        TestDb().use { db ->
            val repository = SubscriptionRepositoryImpl(FakeNmbXdApi(), db.database)
            assertNull(repository.getActiveSubscriptionKey())

            repository.addSubscriptionKey("key-a")
            repository.addSubscriptionKey("key-b")

            assertEquals(listOf("key-b", "key-a"), repository.getSubscriptionKeys().first())
            assertEquals("key-b", repository.getActiveSubscriptionKey())
            assertEquals("key-b", repository.observeActiveSubscriptionKey().first())

            repository.setActiveSubscriptionKey("key-a")
            assertEquals("key-a", repository.getActiveSubscriptionKey())
        }
    }

    @Test
    fun toggleSubscriptionUpdatesRemoteAndLocalStateForBothDirections() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi()
            val repository = SubscriptionRepositoryImpl(api, db.database)

            val subscribed = repository.toggleSubscription("key", "2001", isSubscribed = false)
            assertEquals("订阅大成功→_→", subscribed.getOrThrow())
            assertEquals(listOf("key" to 2001L), api.addFeedCalls)
            assertTrue(repository.isSubscribed("key", "2001").first())
            assertEquals(1L, db.database.subscriptionQueries.countLocalSubscriptions("key").executeAsOne())
            assertTrue(repository.hasLocalSubscriptions("key"))

            val unsubscribed = repository.toggleSubscription("key", "2001", isSubscribed = true)
            assertEquals("取消订阅成功!", unsubscribed.getOrThrow())
            assertEquals(listOf("key" to 2001L), api.delFeedCalls)
            assertFalse(repository.isSubscribed("key", "2001").first())
            assertFalse(repository.hasLocalSubscriptions("key"))
        }
    }

    @Test
    fun remoteFailureLeavesLocalSubscriptionUntouched() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onAddFeed = { _, _ -> error("network down") })
            val repository = SubscriptionRepositoryImpl(api, db.database)

            val result = repository.toggleSubscription("key", "2001", isSubscribed = false)

            assertEquals("network down", result.exceptionOrNull()?.message)
            assertFalse(repository.isSubscribed("key", "2001").first())
            assertFalse(repository.hasLocalSubscriptions("key"))
        }
    }

    @Test
    fun addFeedWrongBodyIsRejectedAndWritesNothing() = runBlocking {
        TestDb().use { db ->
            // 实测：服务端对不存在的串返回 200 + JSON 字符串 "该串不存在"。
            val api = FakeNmbXdApi(onAddFeed = { _, _ -> "\"该串不存在\"" })
            val repository = SubscriptionRepositoryImpl(api, db.database)

            val result = repository.toggleSubscription("key", "2001", isSubscribed = false)

            assertTrue(result.isFailure, "a 200 with a rejection body must not be a success")
            assertEquals("\"该串不存在\"", result.exceptionOrNull()?.message)
            assertFalse(repository.isSubscribed("key", "2001").first())
            assertEquals(0L, db.database.subscriptionQueries.countLocalSubscriptions("key").executeAsOne())
        }
    }

    @Test
    fun delFeedWrongBodyIsRejectedAndKeepsLocalRow() = runBlocking {
        TestDb().use { db ->
            db.database.subscriptionQueries.insertSubscription("key", "nmb", "2001", 1, 10, 0)
            val api = FakeNmbXdApi(onDelFeed = { _, _ -> "请先登入" })
            val repository = SubscriptionRepositoryImpl(api, db.database)

            val result = repository.toggleSubscription("key", "2001", isSubscribed = true)

            assertTrue(result.isFailure, "a 200 with a rejection body must not be a success")
            assertEquals("请先登入", result.exceptionOrNull()?.message)
            assertTrue(repository.isSubscribed("key", "2001").first())
        }
    }

    @Test
    fun successMarkerIsAcceptedWithAndWithoutJsonQuotes() = runBlocking {
        TestDb().use { db ->
            val bare = SubscriptionRepositoryImpl(
                FakeNmbXdApi(onAddFeed = { _, _ -> "订阅大成功→_→" }),
                db.database,
            )
            assertTrue(bare.toggleSubscription("bare", "1", isSubscribed = false).isSuccess)

            val quoted = SubscriptionRepositoryImpl(
                FakeNmbXdApi(onAddFeed = { _, _ -> "\"订阅大成功→_→\"" }),
                db.database,
            )
            assertTrue(quoted.toggleSubscription("quoted", "2", isSubscribed = false).isSuccess)
        }
    }

    @Test
    fun syncLocalSubscriptionsUploadsOnlyLocalRowsAndClearsTheirFlag() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi()
            val repository = SubscriptionRepositoryImpl(api, db.database)
            db.database.subscriptionQueries.insertSubscription("key", "nmb", "3001", 1, 10, 1)
            db.database.subscriptionQueries.insertSubscription("key", "nmb", "3002", 1, 20, 1)
            db.database.subscriptionQueries.insertSubscription("key", "nmb", "3003", 1, 30, 0)

            assertTrue(repository.hasLocalSubscriptions("key"))
            repository.syncLocalSubscriptions("key")

            assertEquals(listOf("key" to 3001L, "key" to 3002L), api.addFeedCalls.sortedBy { it.second })
            assertFalse(repository.hasLocalSubscriptions("key"))
            assertTrue(repository.isSubscribed("key", "3003").first())
        }
    }

    @Test
    fun syncLocalSubscriptionsKeepsTheFlagWhenTheServerRejectsTheRow() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onAddFeed = { _, tid ->
                if (tid == 3002L) "\"该串不存在\"" else "订阅大成功→_→"
            })
            val repository = SubscriptionRepositoryImpl(api, db.database)
            db.database.subscriptionQueries.insertSubscription("key", "nmb", "3001", 1, 10, 1)
            db.database.subscriptionQueries.insertSubscription("key", "nmb", "3002", 1, 20, 1)

            repository.syncLocalSubscriptions("key")

            assertEquals(listOf("key" to 3001L, "key" to 3002L), api.addFeedCalls.sortedBy { it.second })
            // 被拒绝的行必须保留 isLocal，否则下一次同步会跳过它，订阅永远传不上去。
            assertTrue(repository.hasLocalSubscriptions("key"))
            assertTrue(repository.isSubscribed("key", "3002").first())
        }
    }

    @Test
    fun generatedSubscriptionIdsAreRandomAndNonBlank() = runBlocking {
        TestDb().use { db ->
            val repository = SubscriptionRepositoryImpl(FakeNmbXdApi(), db.database)
            val first = repository.generateRandomSubscriptionId()
            val second = repository.generateRandomSubscriptionId()

            assertTrue(first.isNotBlank())
            assertTrue(second.isNotBlank())
            assertTrue(first != second)
        }
    }

    @Test
    fun pullAddsOnlyMissingRowsAndStopsOnAnEmptyPage() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(
                onFeed = { _, page ->
                    if (page == 1L) {
                        SaniouResult.Success(
                            listOf(feed(id = 3001L, fid = 1L), feed(id = 3002L, fid = 1L)),
                        )
                    } else {
                        SaniouResult.Success(emptyList())
                    }
                },
            )
            val repository = SubscriptionRepositoryImpl(api, db.database)

            val added = repository.pullRemoteSubscriptions("key").getOrThrow()

            assertEquals(2, added)
            assertEquals(2L, db.database.subscriptionQueries.countAllSubscriptions("key").executeAsOne())
            // Pulled rows are the server's, not local-only ones to push back.
            assertEquals(0, repository.localSubscriptionCount("key"))
            // A second pull finds nothing new and must not duplicate rows.
            assertEquals(0, repository.pullRemoteSubscriptions("key").getOrThrow())
            assertEquals(2L, db.database.subscriptionQueries.countAllSubscriptions("key").executeAsOne())
        }
    }

    @Test
    fun pullNeverDeletesALocalOnlySubscription() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onFeed = { _, _ -> SaniouResult.Success(emptyList()) })
            val repository = SubscriptionRepositoryImpl(api, db.database)
            repository.toggleSubscription("key", "4001", isSubscribed = false).getOrThrow()
            assertEquals(1, repository.localSubscriptionCount("key"))

            val added = repository.pullRemoteSubscriptions("key").getOrThrow()

            assertEquals(0, added)
            assertEquals(1, repository.localSubscriptionCount("key"))
            assertTrue(repository.isSubscribed("key", "4001").first())
        }
    }

    @Test
    fun aFailingPullIsReportedAndWritesNothing() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(
                onFeed = { _, _ -> throw IllegalStateException("network down") },
            )
            val repository = SubscriptionRepositoryImpl(api, db.database)

            val result = repository.pullRemoteSubscriptions("key")

            assertEquals("network down", result.exceptionOrNull()?.message)
            assertEquals(0L, db.database.subscriptionQueries.countAllSubscriptions("key").executeAsOne())
        }
    }

    @Test
    fun pullRequiresASubscriptionKey() = runBlocking {
        TestDb().use { db ->
            val repository = SubscriptionRepositoryImpl(FakeNmbXdApi(), db.database)

            val result = repository.pullRemoteSubscriptions(" ")

            assertTrue(result.isFailure)
        }
    }
}
