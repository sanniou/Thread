package ai.saniou.thread

import ai.saniou.thread.app.ChallengeDependencies
import ai.saniou.thread.app.ChallengeStateHolder
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeStateHolderTest {

    @Test
    fun startsWithoutAChallenge() = runTest {
        val harness = Harness(backgroundScope)

        assertNull(harness.state)
    }

    @Test
    fun incomingChallengeIsMirroredIntoState() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()

        val request = harness.challenge(sourceId = "source-a")
        harness.events.tryEmit(request)
        runCurrent()

        assertEquals(request, harness.state)
    }

    @Test
    fun dismissReportsFailureAndClearsTheSurface() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()
        harness.events.tryEmit(harness.challenge())
        runCurrent()

        harness.holder.dismiss()

        assertEquals(listOf(false), harness.results)
        assertNull(harness.state)
    }

    @Test
    fun completeForwardsCookiesReportsSuccessAndClearsTheSurface() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()
        harness.events.tryEmit(harness.challenge(sourceId = "source-b"))
        runCurrent()

        harness.holder.complete("cookies")
        runCurrent()

        assertEquals(listOf(Forwarded("source-b", true, "cookies")), harness.forwarded)
        assertEquals(listOf(true), harness.results)
        assertNull(harness.state)
    }

    @Test
    fun dismissWithoutAChallengeIsANoOp() = runTest {
        val harness = Harness(backgroundScope)

        harness.holder.dismiss()

        assertEquals(emptyList<Boolean>(), harness.results)
    }

    @Test
    fun completeWithoutAChallengeIsANoOp() = runTest {
        val harness = Harness(backgroundScope)

        harness.holder.complete("cookies")
        runCurrent()

        assertEquals(emptyList<Forwarded>(), harness.forwarded)
    }

    private class Harness(scope: CoroutineScope) {
        val events = MutableSharedFlow<UiChallengeHandler.ChallengeRequest>(extraBufferCapacity = 8)
        val results = mutableListOf<Boolean>()
        val forwarded = mutableListOf<Forwarded>()
        val holder = ChallengeStateHolder(
            dependencies = ChallengeDependencies(
                challengeEvents = events,
                forwardResult = { sourceId, success, cookies ->
                    forwarded += Forwarded(sourceId, success, cookies)
                },
            ),
            scope = scope,
        )

        val state get() = holder.state.value

        fun challenge(
            sourceId: String = "source-a",
            url: String = "https://verify",
        ) = UiChallengeHandler.ChallengeRequest(
            sourceId = sourceId,
            url = url,
            onResult = { results += it },
        )
    }

    private data class Forwarded(
        val sourceId: String,
        val success: Boolean,
        val cookies: String?,
    )
}
