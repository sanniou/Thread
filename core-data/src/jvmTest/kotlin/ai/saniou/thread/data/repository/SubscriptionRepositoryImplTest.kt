package ai.saniou.thread.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionRepositoryImplTest {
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
            assertEquals("订阅大成功 key/2001", subscribed.getOrThrow())
            assertEquals(listOf("key" to 2001L), api.addFeedCalls)
            assertTrue(repository.isSubscribed("key", "2001").first())
            assertEquals(1L, db.database.subscriptionQueries.countLocalSubscriptions("key").executeAsOne())
            assertTrue(repository.hasLocalSubscriptions("key"))

            val unsubscribed = repository.toggleSubscription("key", "2001", isSubscribed = true)
            assertEquals("取消订阅成功 key/2001", unsubscribed.getOrThrow())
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
}
