package ai.saniou.forum.workflow.subscription

import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.usecase.subscription.GenerateRandomSubscriptionIdUseCase
import ai.saniou.thread.domain.usecase.subscription.GetSubscriptionFeedUseCase
import ai.saniou.thread.domain.usecase.subscription.ObserveActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.SaveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.SyncLocalSubscriptionsUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [SubscriptionViewModel]: the active id is observed on startup, the dialog
 * event is forwarded, and id changes go through the injected save/feed use cases.
 */
class SubscriptionViewModelTest {

    @Test
    fun activeSubscriptionKeyIsObservedOnStartup() = runForumViewModelTest {
        val harness = SubscriptionViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals("subscription-key", viewModel.state.value.subscriptionId)
        assertFalse(viewModel.state.value.isLoading)
        assertEquals(listOf("subscription-key"), harness.repository.feedCalls)
    }

    @Test
    fun dialogEventsAreForwardedToTheHolder() = runForumViewModelTest {
        val viewModel = SubscriptionViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(SubscriptionContract.Event.OnShowSubscriptionIdDialog)
        assertTrue(viewModel.state.value.isShowSubscriptionIdDialog)

        viewModel.onEvent(SubscriptionContract.Event.OnHideSubscriptionIdDialog)
        assertFalse(viewModel.state.value.isShowSubscriptionIdDialog)
    }

    @Test
    fun generatedIdGoesThroughTheSaveAndFeedUseCases() = runForumViewModelTest {
        val harness = SubscriptionViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(SubscriptionContract.Event.OnGenerateRandomSubscriptionId)
        runCurrent()

        assertEquals(listOf("random-id"), harness.repository.addedKeys.toList())
        assertEquals("random-id", viewModel.state.value.subscriptionId)
        assertTrue(harness.repository.feedCalls.contains("random-id"))
    }
}

private class SubscriptionViewModelHarness(
    val repository: RecordingSubscriptionRepository = RecordingSubscriptionRepository(),
) {
    fun createViewModel(): SubscriptionViewModel = SubscriptionViewModel(
        getSubscriptionFeedUseCase = GetSubscriptionFeedUseCase(repository),
        toggleSubscriptionUseCase = ToggleSubscriptionUseCase(repository),
        syncLocalSubscriptionsUseCase = SyncLocalSubscriptionsUseCase(repository),
        observeActiveSubscriptionKeyUseCase = ObserveActiveSubscriptionKeyUseCase(repository),
        saveSubscriptionKeyUseCase = SaveSubscriptionKeyUseCase(repository),
        generateRandomSubscriptionIdUseCase = GenerateRandomSubscriptionIdUseCase(repository),
    )
}

private class RecordingSubscriptionRepository : SubscriptionRepository {
    var activeKey: String? = "subscription-key"
    val addedKeys = mutableListOf<String>()
    val feedCalls = mutableListOf<String>()

    override suspend fun getActiveSubscriptionKey(): String? = activeKey

    override fun observeActiveSubscriptionKey(): Flow<String?> = flowOf(activeKey)

    override fun getSubscriptionFeed(subscriptionKey: String): Flow<PagingData<Topic>> {
        feedCalls += subscriptionKey
        return flowOf(PagingData.empty())
    }

    override suspend fun toggleSubscription(
        subscriptionKey: String,
        subscriptionId: String,
        isSubscribed: Boolean,
    ): Result<String> = Result.failure(UnsupportedOperationException("not used"))

    override fun isSubscribed(subscriptionKey: String, postId: String): Flow<Boolean> =
        flowOf(false)

    override suspend fun syncLocalSubscriptions(subscriptionKey: String) = Unit

    override suspend fun hasLocalSubscriptions(subscriptionKey: String): Boolean = false

    override fun getSubscriptionKeys(): Flow<List<String>> = flowOf(emptyList())

    override suspend fun addSubscriptionKey(key: String) {
        addedKeys += key
    }

    override suspend fun setActiveSubscriptionKey(key: String) = Unit

    override fun generateRandomSubscriptionId(): String = "random-id"
}
