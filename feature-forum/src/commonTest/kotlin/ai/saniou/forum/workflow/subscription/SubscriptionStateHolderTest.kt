package ai.saniou.forum.workflow.subscription

import ai.saniou.forum.workflow.subscription.SubscriptionContract.Event
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionStateHolderTest {

    private class Fakes {
        val feedCalls = mutableListOf<String>()
        val toggleCalls = mutableListOf<Triple<String, String, Boolean>>()
        val syncCalls = mutableListOf<String>()
        val savedKeys = mutableListOf<String>()
        val keyFlow = MutableStateFlow<String?>(null)
        var generatedId = "generated-id"
        var feed: Flow<PagingData<Topic>> = flowOf(PagingData.empty())
        var feedHandler: (String) -> Flow<PagingData<Topic>> = { feed }
        var toggleHandler: suspend (String, String, Boolean) -> Result<String> =
            { _, _, _ -> Result.success("ok") }
        var syncHandler: suspend (String) -> Unit = {}

        fun dependencies(missingMessage: String = "请先设置订阅ID") = SubscriptionDependencies(
            getSubscriptionFeed = { key ->
                feedCalls += key
                feedHandler(key)
            },
            toggleSubscription = { key, threadId, subscribed ->
                toggleCalls += Triple(key, threadId, subscribed)
                toggleHandler(key, threadId, subscribed)
            },
            syncLocalSubscriptions = { key ->
                syncCalls += key
                syncHandler(key)
            },
            observeActiveSubscriptionKey = { keyFlow },
            saveSubscriptionKey = { key -> savedKeys += key },
            generateRandomSubscriptionId = { generatedId },
            missingSubscriptionIdMessage = { missingMessage },
        )
    }

    private fun TestScope.createHolder(
        fakes: Fakes,
        missingMessage: String = "请先设置订阅ID",
    ) = SubscriptionStateHolder(
        dependencies = fakes.dependencies(missingMessage),
        scope = backgroundScope,
    )

    private fun TestScope.collectEffects(
        holder: SubscriptionStateHolder,
    ): List<SubscriptionEffect> {
        val effects = mutableListOf<SubscriptionEffect>()
        backgroundScope.launch { holder.effects.collect { effects += it } }
        runCurrent()
        return effects
    }

    @Test
    fun startupWithActiveKeyLoadsFeed() = runTest {
        val fakes = Fakes().apply { keyFlow.value = "sub-1" }
        val holder = createHolder(fakes)
        runCurrent()

        assertEquals(listOf("sub-1"), fakes.feedCalls)
        assertEquals("sub-1", holder.state.value.subscriptionId)
        assertEquals(false, holder.state.value.isLoading)
        assertSame(fakes.feed, holder.state.value.feeds)
        assertNull(holder.state.value.error)
    }

    @Test
    fun startupWithoutKeyShowsDialogAndLocalizedError() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes, missingMessage = "尚无订阅ID")
        runCurrent()

        assertEquals(emptyList<String>(), fakes.feedCalls)
        assertEquals(true, holder.state.value.isShowSubscriptionIdDialog)
        assertEquals(false, holder.state.value.isLoading)
        assertEquals("尚无订阅ID", holder.state.value.error?.message)
    }

    @Test
    fun pullWithoutKeyDoesNothing() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.OnPull)
        runCurrent()

        assertEquals(emptyList<String>(), fakes.feedCalls)
    }

    @Test
    fun pullReloadsCurrentKey() = runTest {
        val fakes = Fakes().apply { keyFlow.value = "sub-1" }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.OnPull)
        runCurrent()

        assertEquals(listOf("sub-1", "sub-1"), fakes.feedCalls)
    }

    @Test
    fun pushSuccessSyncsReloadsAndEmitsResult() = runTest {
        val fakes = Fakes().apply { keyFlow.value = "sub-1" }
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OnPush)
        runCurrent()

        assertEquals(listOf("sub-1"), fakes.syncCalls)
        assertEquals(listOf("sub-1", "sub-1"), fakes.feedCalls)
        assertEquals(listOf(SubscriptionEffect.PushResult(true, null)), effects)
    }

    @Test
    fun pushFailureEmitsErrorAndDoesNotReload() = runTest {
        val fakes = Fakes().apply {
            keyFlow.value = "sub-1"
            syncHandler = { error("boom") }
        }
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OnPush)
        runCurrent()

        assertEquals(listOf("sub-1"), fakes.feedCalls)
        assertEquals(listOf(SubscriptionEffect.PushResult(false, "boom")), effects)
        assertEquals(false, holder.state.value.isLoading)
    }

    @Test
    fun pushWithoutKeyDoesNothing() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.OnPush)
        runCurrent()

        assertEquals(emptyList<String>(), fakes.syncCalls)
    }

    @Test
    fun setSubscriptionIdSavesKeyHidesDialogAndLoadsFeed() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()
        assertEquals(true, holder.state.value.isShowSubscriptionIdDialog)

        holder.onEvent(Event.OnSetSubscriptionId("new-key"))
        runCurrent()

        assertEquals(listOf("new-key"), fakes.savedKeys)
        assertEquals(listOf("new-key"), fakes.feedCalls)
        assertEquals("new-key", holder.state.value.subscriptionId)
        assertEquals(false, holder.state.value.isShowSubscriptionIdDialog)
        assertEquals(false, holder.state.value.isLoading)
    }

    @Test
    fun generateRandomUsesGeneratorAndSavesKey() = runTest {
        val fakes = Fakes().apply { generatedId = "random-42" }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.OnGenerateRandomSubscriptionId)
        runCurrent()

        assertEquals(listOf("random-42"), fakes.savedKeys)
        assertEquals(listOf("random-42"), fakes.feedCalls)
        assertEquals("random-42", holder.state.value.subscriptionId)
    }

    @Test
    fun unsubscribeSuccessUsesServerMessageAndCurrentKey() = runTest {
        val fakes = Fakes().apply {
            keyFlow.value = "sub-1"
            toggleHandler = { _, _, _ -> Result.success("已取消") }
        }
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OnUnsubscribe("thread-9"))
        runCurrent()

        assertEquals(
            listOf(Triple("sub-1", "thread-9", true)),
            fakes.toggleCalls,
        )
        assertEquals(
            listOf(SubscriptionEffect.UnsubscribeResult(true, "已取消")),
            effects,
        )
    }

    @Test
    fun unsubscribeFailureCarriesDetail() = runTest {
        val fakes = Fakes().apply {
            keyFlow.value = "sub-1"
            toggleHandler = { _, _, _ -> Result.failure(IllegalStateException("no network")) }
        }
        val holder = createHolder(fakes)
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OnUnsubscribe("thread-9"))
        runCurrent()

        assertEquals(
            listOf(SubscriptionEffect.UnsubscribeResult(false, "no network")),
            effects,
        )
    }

    @Test
    fun unsubscribeWithoutKeyDoesNothing() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.OnUnsubscribe("thread-9"))
        runCurrent()

        assertEquals(emptyList<Triple<String, String, Boolean>>(), fakes.toggleCalls)
    }

    @Test
    fun dialogEventsToggleState() = runTest {
        val fakes = Fakes()
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.OnHideSubscriptionIdDialog)
        assertEquals(false, holder.state.value.isShowSubscriptionIdDialog)

        holder.onEvent(Event.OnShowSubscriptionIdDialog)
        assertEquals(true, holder.state.value.isShowSubscriptionIdDialog)
    }

    @Test
    fun loadFailureExposesAppErrorAndPullRetries() = runTest {
        val fakes = Fakes().apply {
            keyFlow.value = "sub-1"
            feedHandler = { error("feed failed") }
        }
        val holder = createHolder(fakes)
        runCurrent()

        assertEquals("feed failed", holder.state.value.error?.message)
        assertEquals(false, holder.state.value.isLoading)

        fakes.feedHandler = { flowOf(PagingData.empty()) }
        holder.onEvent(Event.OnPull)
        runCurrent()

        assertNull(holder.state.value.error)
        assertEquals(false, holder.state.value.isLoading)
        assertEquals(listOf("sub-1", "sub-1"), fakes.feedCalls)
    }
}
