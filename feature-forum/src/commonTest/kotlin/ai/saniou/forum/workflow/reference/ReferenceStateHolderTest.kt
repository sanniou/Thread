package ai.saniou.forum.workflow.reference

import ai.saniou.forum.workflow.reference.ReferenceContract.Event
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReferenceStateHolderTest {

    @Test
    fun getReferenceShowsLoadingThenReply() = runTest {
        val upstream = MutableSharedFlow<ai.saniou.thread.domain.model.forum.Comment>()
        val repository = FakeReferenceRepository(handler = { upstream })
        val holder = ReferenceStateHolder(referenceDependencies(repository), backgroundScope)

        holder.onEvent(Event.GetReference(42))
        runCurrent()

        assertTrue(holder.state.value.isLoading)
        assertEquals(listOf(42L), repository.requests)

        upstream.emit(testComment("42"))
        runCurrent()

        assertFalse(holder.state.value.isLoading)
        assertEquals("42", holder.state.value.reply?.id)
    }

    @Test
    fun failureIsFormattedByTheInjectedPort() = runTest {
        val repository = FakeReferenceRepository(
            handler = { flow { throw IllegalStateException("network down") } },
        )
        val holder = ReferenceStateHolder(
            referenceDependencies(repository, failureMessage = { "获取引用内容失败: ${it.orEmpty()}" }),
            backgroundScope,
        )

        holder.onEvent(Event.GetReference(1))
        runCurrent()

        val state = holder.state.value
        assertFalse(state.isLoading)
        assertEquals("获取引用内容失败: network down", state.error)
        assertNull(state.reply)
    }

    @Test
    fun clearCancelsInFlightRequestAndResetsState() = runTest {
        val upstream = MutableSharedFlow<ai.saniou.thread.domain.model.forum.Comment>()
        val repository = FakeReferenceRepository(handler = { upstream })
        val holder = ReferenceStateHolder(referenceDependencies(repository), backgroundScope)

        holder.onEvent(Event.GetReference(1))
        runCurrent()
        assertTrue(holder.state.value.isLoading)

        holder.onEvent(Event.Clear)
        runCurrent()
        assertEquals(ReferenceUiState(), holder.state.value)

        // The cancelled collector must not accept the late response.
        upstream.emit(testComment("1"))
        runCurrent()
        assertEquals(ReferenceUiState(), holder.state.value)
    }

    @Test
    fun newerRequestWinsOverSlowOlderResponse() = runTest {
        val first = MutableSharedFlow<ai.saniou.thread.domain.model.forum.Comment>()
        val second = MutableSharedFlow<ai.saniou.thread.domain.model.forum.Comment>()
        val repository = FakeReferenceRepository(
            handler = { id -> if (id == 1L) first else second },
        )
        val holder = ReferenceStateHolder(referenceDependencies(repository), backgroundScope)

        holder.onEvent(Event.GetReference(1))
        runCurrent()
        holder.onEvent(Event.GetReference(2))
        runCurrent()

        first.emit(testComment("1"))
        runCurrent()
        assertNull(holder.state.value.reply)

        second.emit(testComment("2"))
        runCurrent()
        assertEquals("2", holder.state.value.reply?.id)
        assertFalse(holder.state.value.isLoading)
    }
}
