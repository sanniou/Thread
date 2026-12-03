package ai.saniou.thread.v2.thread

import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PmParticipantsV2Test {

    private class FakeDependencies(
        var participants: Result<List<PmParticipantV2>> = Result.success(
            listOf(PmParticipantV2("2", "bob", "Bob")),
        ),
        var addResult: Result<Unit> = Result.success(Unit),
        var removeResult: Result<Unit> = Result.success(Unit),
        private val canManage: Boolean = true,
    ) : ThreadDependenciesV2 {
        val loads = mutableListOf<String>()
        val adds = mutableListOf<Pair<String, String>>()
        val removes = mutableListOf<Pair<String, String>>()

        override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
            Result.failure(UnsupportedOperationException("not used"))

        override fun supportsPmParticipants(sourceId: String): Boolean = canManage

        override suspend fun pmParticipants(topicId: String): Result<List<PmParticipantV2>> {
            loads += topicId
            return participants
        }

        override suspend fun addPmParticipant(
            topicId: String,
            username: String,
        ): Result<Unit> {
            adds += topicId to username
            return addResult
        }

        override suspend fun removePmParticipant(
            topicId: String,
            username: String,
        ): Result<Unit> {
            removes += topicId to username
            return removeResult
        }
    }

    @Test
    fun openLoadsTheRealRecipientList() = runTest {
        val dependencies = FakeDependencies()
        val store = PmParticipantsStoreV2(dependencies, "300", this)

        store.dispatch(PmParticipantsEventV2.Open)
        advanceUntilIdle()

        assertTrue(store.state.value.open)
        assertEquals(listOf("300"), dependencies.loads)
        assertEquals(listOf("bob"), store.state.value.participants.map { it.username })
        store.stop()
    }

    @Test
    fun addInvitesThenReReadsTheServerList() = runTest {
        val dependencies = FakeDependencies()
        val store = PmParticipantsStoreV2(dependencies, "300", this)
        store.dispatch(PmParticipantsEventV2.Open)
        advanceUntilIdle()

        store.dispatch(PmParticipantsEventV2.QueryChanged(" carol "))
        store.dispatch(PmParticipantsEventV2.SubmitAdd)
        advanceUntilIdle()

        assertEquals(listOf("300" to "carol"), dependencies.adds)
        assertEquals("", store.state.value.query)
        assertEquals(2, dependencies.loads.size, "the list must come from a re-read")
        assertTrue(store.state.value.banner.orEmpty().contains("carol"))
        store.stop()
    }

    @Test
    fun removeRequiresConfirmationAndAFailureKeepsTheParticipant() = runTest {
        val dependencies = FakeDependencies(
            removeResult = Result.failure(IllegalStateException("不能移除最后一位参与者")),
        )
        val store = PmParticipantsStoreV2(dependencies, "300", this)
        store.dispatch(PmParticipantsEventV2.Open)
        advanceUntilIdle()

        store.dispatch(PmParticipantsEventV2.RequestRemove("bob"))
        assertEquals("bob", store.state.value.confirmRemove)
        assertTrue(dependencies.removes.isEmpty(), "nothing is removed before confirmation")

        store.dispatch(PmParticipantsEventV2.ConfirmRemove)
        advanceUntilIdle()

        assertEquals(listOf("300" to "bob"), dependencies.removes)
        assertEquals("不能移除最后一位参与者", store.state.value.removeError)
        assertEquals(listOf("bob"), store.state.value.participants.map { it.username })
        assertEquals("bob", store.state.value.confirmRemove)
        store.stop()
    }

    @Test
    fun addFailureKeepsTheQueryForRetry() = runTest {
        val dependencies = FakeDependencies(
            addResult = Result.failure(IllegalStateException("用户不存在")),
        )
        val store = PmParticipantsStoreV2(dependencies, "300", this)

        store.dispatch(PmParticipantsEventV2.Open)
        advanceUntilIdle()
        store.dispatch(PmParticipantsEventV2.QueryChanged("nobody"))
        store.dispatch(PmParticipantsEventV2.SubmitAdd)
        advanceUntilIdle()

        assertEquals("nobody", store.state.value.query)
        assertEquals("用户不存在", store.state.value.addError)
        assertFalse(store.state.value.adding)
        store.stop()
    }

    @Test
    fun reducerClosesCleanlyAndDropsPendingConfirmation() {
        val state = PmParticipantsStateV2(
            topicId = "300",
            open = true,
            query = "carol",
            confirmRemove = "bob",
            banner = "已邀请 @carol",
        )

        val closed = PmParticipantsReducerV2.reduce(state, PmParticipantsEventV2.Close)

        assertFalse(closed.open)
        assertNull(closed.confirmRemove)
        assertEquals("", closed.query)
        assertNull(closed.banner)
        assertNotNull(PmParticipantsReducerV2.effects(state, PmParticipantsEventV2.Close).isEmpty())
    }
}
