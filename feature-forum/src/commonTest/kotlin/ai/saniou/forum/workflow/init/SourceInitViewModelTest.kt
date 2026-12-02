package ai.saniou.forum.workflow.init

import ai.saniou.forum.workflow.FakeSettingsRepository
import ai.saniou.forum.workflow.FakeViewModelSourceRepository
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.viewModelSource
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SubscriptionRepository
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Adapter tests for [SourceInitViewModel]: the display name is resolved from the source
 * repository and the one-shot initialization event is forwarded to the holder.
 */
class SourceInitViewModelTest {

    @Test
    fun exposesTheSourceNameResolvedByTheAdapter() = runForumViewModelTest {
        val harness = SourceInitHarness()

        val viewModel = harness.createViewModel()

        assertEquals("Tieba", viewModel.state.value.sourceName)
        assertFalse(viewModel.state.value.isInitialized)
    }

    @Test
    fun unknownSourceFallsBackToItsId() = runForumViewModelTest {
        val viewModel = SourceInitHarness(sourceRepositories = emptyList()).createViewModel()

        assertEquals("tieba", viewModel.state.value.sourceName)
    }

    @Test
    fun completeInitializationIsForwardedAndPersistsTheFlag() = runForumViewModelTest {
        val harness = SourceInitHarness()
        val viewModel = harness.createViewModel()

        viewModel.onEvent(SourceInitContract.Event.CompleteInitialization)
        advanceUntilIdle()

        assertTrue(viewModel.state.value.isInitialized)
        assertEquals(true, harness.settings.values["tieba_initialized"])
        assertEquals(listOf("generated-key"), harness.subscriptions.addedKeys)
    }

    @Test
    fun anExistingSubscriptionKeyIsNotRegenerated() = runForumViewModelTest {
        val harness = SourceInitHarness()
        harness.subscriptions.activeKey = "existing"
        val viewModel = harness.createViewModel()

        viewModel.onEvent(SourceInitContract.Event.CompleteInitialization)
        runCurrent()

        assertTrue(harness.subscriptions.addedKeys.isEmpty())
        assertTrue(harness.subscriptions.generatedKeys.isEmpty())
        assertEquals(true, harness.settings.values["tieba_initialized"])
    }
}

private class SourceInitHarness(
    sourceRepositories: List<Source> = listOf(viewModelSource()),
) {
    val settings = FakeSettingsRepository()
    val subscriptions = RecordingSubscriptionRepository()
    private val sources = FakeViewModelSourceRepository(sourceRepositories)

    fun createViewModel(): SourceInitViewModel = SourceInitViewModel(
        sourceId = "tieba",
        sourceRepository = sources,
        settingsRepository = settings,
        subscriptionRepository = subscriptions,
    )
}

private class RecordingSubscriptionRepository(
    var activeKey: String? = null,
) : SubscriptionRepository {
    val addedKeys = mutableListOf<String>()
    val generatedKeys = mutableListOf<String>()

    override suspend fun getActiveSubscriptionKey(): String? = activeKey

    override fun observeActiveSubscriptionKey(): Flow<String?> = flowOf(activeKey)

    override fun getSubscriptionFeed(subscriptionKey: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())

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

    override fun generateRandomSubscriptionId(): String = "generated-key".also {
        generatedKeys += it
    }
}
