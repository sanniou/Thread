package ai.saniou.forum.workflow.topichub

import ai.saniou.forum.workflow.topichub.TopicHubContract.Effect
import ai.saniou.forum.workflow.topichub.TopicHubContract.Event
import ai.saniou.thread.domain.model.forum.TopicHub
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class TopicHubStateHolderTest {

    private val hub = TopicHub(id = "500", name = "Kotlin 话题", discussCount = 12)

    private fun TestScope.createHolder(
        supportsHub: Boolean = true,
        handler: suspend (String, String, String) -> Result<TopicHub> =
            { _, _, _ -> Result.success(hub) },
        onCall: () -> Unit = {},
    ) = TopicHubStateHolder(
        dependencies = TopicHubDependencies(
            sourceId = "tieba",
            topicId = "500",
            topicName = "route-name",
            supportsTopicHub = supportsHub,
            getTopicHub = { source, topic, name ->
                onCall()
                handler(source, topic, name)
            },
        ),
        scope = backgroundScope,
    )

    private fun TestScope.collectEffects(holder: TopicHubStateHolder): List<Effect> {
        val effects = mutableListOf<Effect>()
        backgroundScope.launch { holder.effect.collect { effects += it } }
        runCurrent()
        return effects
    }

    @Test
    fun supportedSourceLoadsHubOnStartup() = runTest {
        val calls = mutableListOf<Triple<String, String, String>>()
        val holder = createHolder(
            handler = { source, topic, name ->
                calls += Triple(source, topic, name)
                Result.success(hub)
            },
        )
        runCurrent()

        assertEquals(listOf(Triple("tieba", "500", "route-name")), calls)
        assertEquals(hub, holder.state.value.hub)
        assertEquals("Kotlin 话题", holder.state.value.topicName)
        assertEquals(false, holder.state.value.isLoading)
        assertNull(holder.state.value.errorMessage)
    }

    @Test
    fun unsupportedSourceSkipsTheCallAndFinishesLoading() = runTest {
        var calls = 0
        val holder = createHolder(supportsHub = false, onCall = { calls++ })
        runCurrent()

        assertEquals(0, calls)
        assertEquals(false, holder.state.value.isLoading)
        assertEquals(false, holder.state.value.isSupported)
    }

    @Test
    fun failureShowsMessageAndRetryRecovers() = runTest {
        var attempt = 0
        val holder = createHolder(
            handler = { _, _, _ ->
                attempt++
                if (attempt == 1) {
                    Result.failure(IllegalStateException("网络错误"))
                } else {
                    Result.success(hub)
                }
            },
        )
        runCurrent()
        assertEquals("网络错误", holder.state.value.errorMessage)

        holder.onEvent(Event.Retry)
        runCurrent()

        assertEquals(2, attempt)
        assertEquals(hub, holder.state.value.hub)
        assertNull(holder.state.value.errorMessage)
    }

    @Test
    fun failureWithoutMessageUsesLocalizedFallback() = runTest {
        val holder = createHolder(handler = { _, _, _ -> Result.failure(IllegalStateException()) })
        runCurrent()

        assertEquals(TOPIC_HUB_LOAD_FAILED_MESSAGE, holder.state.value.errorMessage)
    }

    @Test
    fun staleLoadResponseDoesNotOverwriteNewerRetry() = runTest {
        val first = CompletableDeferred<Result<TopicHub>>()
        val second = CompletableDeferred<Result<TopicHub>>()
        var attempt = 0
        val holder = createHolder(
            handler = { _, _, _ ->
                attempt++
                if (attempt == 1) first.await() else second.await()
            },
        )
        runCurrent()
        holder.onEvent(Event.Retry)
        runCurrent()

        second.complete(Result.success(hub.copy(name = "new")))
        runCurrent()
        assertEquals("new", holder.state.value.hub?.name)

        first.complete(Result.success(hub.copy(name = "old")))
        runCurrent()
        assertEquals("new", holder.state.value.hub?.name)
    }

    @Test
    fun openThreadEmitsNavigation() = runTest {
        val holder = createHolder()
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OpenThread("thread-3"))
        runCurrent()

        assertEquals(listOf(Effect.NavigateToThread("thread-3")), effects)
    }

    @Test
    fun openChannelEmitsNavigationWithPayload() = runTest {
        val holder = createHolder()
        val effects = collectEffects(holder)
        runCurrent()
        val channel = testHubChannel()

        holder.onEvent(Event.OpenChannel(channel))
        runCurrent()

        assertEquals(listOf(Effect.NavigateToChannel(channel)), effects)
    }
}
