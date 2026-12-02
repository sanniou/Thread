package ai.saniou.thread.domain.usecase.subscription

import ai.saniou.thread.domain.usecase.support.FakeSubscriptionRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SubscriptionUseCasesTest {
    @Test
    fun activeKeyReturnsRepositoryValue() = runTest {
        val repository = FakeSubscriptionRepository().apply { activeKey = "abc" }

        assertEquals("abc", GetActiveSubscriptionKeyUseCase(repository)())
    }

    @Test
    fun activeKeyCanBeNull() = runTest {
        val repository = FakeSubscriptionRepository().apply { activeKey = null }

        assertNull(GetActiveSubscriptionKeyUseCase(repository)())
    }

    @Test
    fun observeActiveKeyReturnsRepositoryFlow() = runTest {
        val repository = FakeSubscriptionRepository().apply { activeKeyFlow = flowOf("live-key") }

        val result = ObserveActiveSubscriptionKeyUseCase(repository)().toList()

        assertEquals(listOf("live-key"), result)
    }

    @Test
    fun subscriptionFeedReturnsRepositoryFlowInstance() = runTest {
        val repository = FakeSubscriptionRepository()

        val flow = GetSubscriptionFeedUseCase(repository)("key-1")

        assertSame(repository.feedFlow, flow)
    }

    @Test
    fun isSubscribedDelegatesKeys() = runTest {
        val repository = FakeSubscriptionRepository().apply { subscribedFlow = flowOf(true) }

        val result = IsSubscribedUseCase(repository)("key-1", "t9").toList()

        assertEquals(listOf(true), result)
    }

    @Test
    fun toggleForwardsArgsAndReturnsResult() = runTest {
        val repository = FakeSubscriptionRepository().apply { toggleResult = Result.success("subscribed") }

        val result = ToggleSubscriptionUseCase(repository)("key-1", "t9", isSubscribed = false)

        assertEquals("subscribed", result.getOrThrow())
        assertEquals(listOf(Triple("key-1", "t9", false)), repository.toggleCalls)
    }

    @Test
    fun togglePropagatesFailure() = runTest {
        val repository = FakeSubscriptionRepository().apply {
            toggleResult = Result.failure(IllegalStateException("quota exceeded"))
        }

        val result = ToggleSubscriptionUseCase(repository)("key-1", "t9", isSubscribed = true)

        assertEquals("quota exceeded", result.exceptionOrNull()?.message)
    }

    @Test
    fun syncSkipsWhenNoLocalSubscriptions() = runTest {
        val repository = FakeSubscriptionRepository().apply { hasLocal = false }

        SyncLocalSubscriptionsUseCase(repository)("key-1")

        assertTrue(repository.syncCalls.isEmpty())
    }

    @Test
    fun syncRunsWhenLocalSubscriptionsExist() = runTest {
        val repository = FakeSubscriptionRepository().apply { hasLocal = true }

        SyncLocalSubscriptionsUseCase(repository)("key-1")

        assertEquals(listOf("key-1"), repository.syncCalls)
    }

    @Test
    fun saveKeyAddsSubscription() = runTest {
        val repository = FakeSubscriptionRepository()

        SaveSubscriptionKeyUseCase(repository)("new-key")

        assertEquals(listOf("new-key"), repository.addedKeys)
    }

    @Test
    fun randomSubscriptionIdComesFromRepository() = runTest {
        val repository = FakeSubscriptionRepository().apply { randomId = "uuid-42" }

        assertEquals("uuid-42", GenerateRandomSubscriptionIdUseCase(repository)())
    }
}
