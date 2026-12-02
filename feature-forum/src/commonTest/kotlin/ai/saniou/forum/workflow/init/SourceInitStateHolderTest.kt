package ai.saniou.forum.workflow.init

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.init.SourceInitContract.Event
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SourceInitStateHolderTest {

    private class Fakes {
        val calls = mutableListOf<String>()
        var activeKey: String? = null
        var generatedId = "random-key"
        var addHandler: suspend (String) -> Unit = {}
        var markHandler: suspend () -> Unit = {}

        fun dependencies() = SourceInitDependencies(
            sourceName = "贴吧",
            getActiveSubscriptionKey = {
                calls += "getKey"
                activeKey
            },
            addSubscriptionKey = { key ->
                calls += "add:$key"
                addHandler(key)
            },
            generateRandomSubscriptionId = {
                calls += "generate"
                generatedId
            },
            markInitialized = {
                calls += "mark"
                markHandler()
            },
        )
    }

    private fun TestScope.createHolder(fakes: Fakes) =
        SourceInitStateHolder(fakes.dependencies(), backgroundScope)

    @Test
    fun initialNameComesFromDependencies() = runTest {
        val holder = createHolder(Fakes())
        runCurrent()

        assertEquals("贴吧", holder.state.value.sourceName)
        assertEquals(false, holder.state.value.isInitialized)
        assertEquals(UiStateWrapper.Success(Unit), holder.state.value.uiState)
    }

    @Test
    fun completionCreatesSubscriptionKeyThenMarksInitialized() = runTest {
        val fakes = Fakes().apply { activeKey = null }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.CompleteInitialization)
        runCurrent()

        assertEquals(
            listOf("getKey", "generate", "add:random-key", "mark"),
            fakes.calls,
        )
        assertTrue(holder.state.value.isInitialized)
        assertEquals(UiStateWrapper.Success(Unit), holder.state.value.uiState)
    }

    @Test
    fun existingSubscriptionKeyIsKept() = runTest {
        val fakes = Fakes().apply { activeKey = "existing-key" }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.CompleteInitialization)
        runCurrent()

        assertEquals(listOf("getKey", "mark"), fakes.calls)
        assertTrue(holder.state.value.isInitialized)
    }

    @Test
    fun keyCreationFailureShowsErrorAndDoesNotMarkInitialized() = runTest {
        val fakes = Fakes().apply {
            addHandler = { error("add failed") }
        }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.CompleteInitialization)
        runCurrent()

        assertEquals(listOf("getKey", "generate", "add:random-key"), fakes.calls)
        assertEquals(false, holder.state.value.isInitialized)
        val error = assertIs<UiStateWrapper.Error>(holder.state.value.uiState).error
        assertEquals("add failed", error.message)
    }

    @Test
    fun initializedFlagFailureShowsError() = runTest {
        val fakes = Fakes().apply {
            activeKey = "existing-key"
            markHandler = { error("settings unavailable") }
        }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.CompleteInitialization)
        runCurrent()

        assertEquals(false, holder.state.value.isInitialized)
        val error = assertIs<UiStateWrapper.Error>(holder.state.value.uiState).error
        assertEquals("settings unavailable", error.message)
    }

    @Test
    fun retryAfterFailureSucceeds() = runTest {
        val fakes = Fakes().apply {
            activeKey = "existing-key"
            var attempts = 0
            markHandler = {
                attempts++
                if (attempts == 1) error("first failure")
            }
        }
        val holder = createHolder(fakes)
        runCurrent()

        holder.onEvent(Event.CompleteInitialization)
        runCurrent()
        assertIs<UiStateWrapper.Error>(holder.state.value.uiState)

        holder.onEvent(Event.CompleteInitialization)
        runCurrent()

        assertTrue(holder.state.value.isInitialized)
        assertEquals(UiStateWrapper.Success(Unit), holder.state.value.uiState)
    }
}
