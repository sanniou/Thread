package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
import ai.saniou.thread.v2.preview.previewThreadState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Reading tools store: TOC extraction, cached-vs-generated summary, revision navigation and
 * the live loop's new-reply counting.
 *
 * Every assertion is on the store's own state or on the exact port call, not on a rendered
 * string: a tool that silently closes on failure would still pass a snapshot test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThreadReadingStoreV2Test {

    private class FakeReadingDependencies(
        var summary: ThreadSummaryV2? = null,
        var generated: Result<ThreadSummaryV2> = Result.success(ThreadSummaryV2(text = "生成摘要")),
        var revision: Result<ThreadRevisionV2> = Result.success(revisionV2()),
        var presence: Result<ThreadPresenceV2> = Result.success(ThreadPresenceV2(emptyList())),
        val polls: MutableList<Result<ThreadLivePollV2>> = mutableListOf(),
    ) : ThreadDependenciesV2 {
        val cachedCalls = mutableListOf<String>()
        val generateCalls = mutableListOf<Triple<String, String, Boolean>>()
        val revisionCalls = mutableListOf<Pair<String, Int?>>()

        override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
            Result.success(
                ThreadPageDataV2(
                    header = previewHeader(PreviewDiscourseCapabilities),
                    capabilities = PreviewDiscourseCapabilities,
                    posts = previewPosts(),
                ),
            )

        override suspend fun cachedSummary(sourceId: String, topicId: String): Result<ThreadSummaryV2?> {
            cachedCalls += topicId
            return Result.success(summary)
        }

        override suspend fun generateSummary(
            sourceId: String,
            topicId: String,
            regenerate: Boolean,
        ): Result<ThreadSummaryV2> {
            generateCalls += Triple(sourceId, topicId, regenerate)
            return generated
        }

        override suspend fun postRevision(
            sourceId: String,
            postId: String,
            version: Int?,
        ): Result<ThreadRevisionV2> {
            revisionCalls += postId to version
            return revision
        }

        override suspend fun pollLive(
            sourceId: String,
            channels: Map<String, Long>,
        ): Result<ThreadLivePollV2> = polls.removeFirstOrNull()
            ?: Result.failure(UnsupportedOperationException("该来源未接入实时频道"))

        override suspend fun typingPresence(
            sourceId: String,
            topicId: String,
        ): Result<ThreadPresenceV2> = presence

        override suspend fun reportTyping(sourceId: String, topicId: String): Result<Unit> =
            Result.success(Unit)
    }

    private fun stateWith(body: String = previewPosts().first().body): ThreadStateV2 {
        val posts = previewPosts().mapIndexed { index, post ->
            if (index == 0) {
                post.copy(kind = PostKindV2.Original, body = body, floor = 1)
            } else {
                post.copy(floor = (index + 1).toLong())
            }
        }
        return previewThreadState().copy(
            header = previewHeader(PreviewDiscourseCapabilities),
            posts = posts,
            phase = ThreadPhaseV2.Ready,
        )
    }

    private fun store(
        dependencies: FakeReadingDependencies,
        scope: kotlinx.coroutines.CoroutineScope,
        state: ThreadStateV2 = stateWith(),
        onEvent: (ThreadEventV2) -> Unit = {},
    ): ThreadReadingStoreV2 = ThreadReadingStoreV2(
        dependencies = dependencies,
        scope = scope,
        mainState = MutableStateFlow(state),
        onEvent = onEvent,
    )

    @Test
    fun tocComesFromTheOriginalPostHeadings() = runTest {
        val dependencies = FakeReadingDependencies()
        val store = store(dependencies, this, stateWith("<h2>甲</h2><p>x</p><h3>乙</h3><h2>丙</h2>"))

        store.start()
        runCurrent()
        store.stop()

        assertEquals(listOf("甲", "乙", "丙"), store.state.value.toc.map { it.text })
        assertEquals(listOf(2, 3, 2), store.state.value.toc.map { it.level })
        assertTrue(store.state.value.hasToc)
    }

    @Test
    fun twoHeadingsAreNotEnoughForAToc() = runTest {
        val dependencies = FakeReadingDependencies()
        val store = store(dependencies, this, stateWith("<h2>甲</h2><h2>乙</h2>"))

        store.start()
        runCurrent()
        store.stop()

        assertFalse(store.state.value.hasToc)
    }

    @Test
    fun immersiveIsALocalToggle() = runTest {
        val dependencies = FakeReadingDependencies()
        val store = store(dependencies, this)

        store.toggleImmersive()
        assertTrue(store.state.value.immersive)

        store.toggleImmersive()
        assertFalse(store.state.value.immersive)
    }

    @Test
    fun aCachedSummaryIsShownWithoutGenerating() = runTest {
        val dependencies = FakeReadingDependencies(summary = ThreadSummaryV2(text = "缓存摘要"))
        val store = store(dependencies, this)

        store.openSummary()
        advanceUntilIdle()

        assertEquals("缓存摘要", store.state.value.summary.summary?.text)
        assertEquals(listOf(previewHeader(PreviewDiscourseCapabilities).topicId), dependencies.cachedCalls)
        assertTrue(dependencies.generateCalls.isEmpty())
        assertFalse(store.state.value.summary.loading)
    }

    @Test
    fun aMissingSummaryIsGeneratedOnce() = runTest {
        val dependencies = FakeReadingDependencies(summary = null)
        val store = store(dependencies, this)

        store.openSummary()
        advanceUntilIdle()

        assertEquals(
            listOf(Triple("discourse", previewHeader(PreviewDiscourseCapabilities).topicId, false)),
            dependencies.generateCalls,
        )
        assertEquals("生成摘要", store.state.value.summary.summary?.text)
    }

    @Test
    fun aFailedGenerationKeepsItsMessage() = runTest {
        val dependencies = FakeReadingDependencies(
            summary = null,
            generated = Result.failure(IllegalStateException("AI 摘要未启用")),
        )
        val store = store(dependencies, this)

        store.openSummary()
        advanceUntilIdle()

        assertTrue(store.state.value.summary.open)
        assertEquals("AI 摘要未启用", store.state.value.summary.error)
        assertFalse(store.state.value.summary.loading)
    }

    @Test
    fun revisionsOpenAtTheLatestAndStepByVersion() = runTest {
        val dependencies = FakeReadingDependencies()
        val store = store(dependencies, this)
        val post = previewPosts().first().copy(
            serverPostId = "77",
            canViewEditHistory = true,
        )

        store.openRevisions(post)
        advanceUntilIdle()
        store.showRevision(2)
        advanceUntilIdle()

        assertEquals(listOf("77" to null, "77" to 2), dependencies.revisionCalls)
        assertTrue(store.state.value.revisions.open)
        assertNotNull(store.state.value.revisions.revision)
    }

    @Test
    fun aPostWithoutEditHistoryOpensNothing() = runTest {
        val dependencies = FakeReadingDependencies()
        val store = store(dependencies, this)

        store.openRevisions(previewPosts().first().copy(canViewEditHistory = false))
        advanceUntilIdle()

        assertFalse(store.state.value.revisions.open)
        assertTrue(dependencies.revisionCalls.isEmpty())
    }

    @Test
    fun livePollCountsOnlyFloorsAboveTheLoadedWindow() = runTest {
        val dependencies = FakeReadingDependencies(
            polls = mutableListOf(
                Result.success(
                    ThreadLivePollV2(
                        events = listOf(
                            livePost(4, 4),
                            livePost(5, 5),
                            // A post the reader already has must not inflate the badge.
                            livePost(2, 2),
                        ),
                    ),
                ),
            ),
        )
        val events = mutableListOf<ThreadEventV2>()
        val store = store(dependencies, this, onEvent = { events += it })

        store.start()
        runCurrent()
        advanceTimeBy(200)
        runCurrent()
        store.stop()

        // The second poll reports the connector missing; the count already shown must survive.
        assertFalse(store.state.value.live.supported)
        assertEquals(2, store.state.value.live.newReplies)
        assertEquals(5, store.state.value.live.newestFloor)

        store.jumpToNewest()
        assertEquals(listOf<ThreadEventV2>(ThreadEventV2.JumpToFloor("5")), events)
    }

    @Test
    fun anUnsupportedLiveConnectorStopsTheLoopAndHidesTheStrip() = runTest {
        val dependencies = FakeReadingDependencies()
        val store = store(dependencies, this)

        store.start()
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        store.stop()

        assertFalse(store.state.value.live.supported)
        assertTrue(store.state.value.live.newReplies == 0)
    }

    private fun livePost(id: Long, floor: Long): ThreadLiveEventV2 = ThreadLiveEventV2(
        channel = "/topic/t1",
        messageId = id,
        kind = ThreadLiveKindV2.PostCreated,
        postId = "p$id",
        postNumber = floor,
    )
}

private fun revisionV2(): ThreadRevisionV2 = ThreadRevisionV2(
    postId = "77",
    currentRevision = 2,
    firstRevision = 1,
    previousRevision = 1,
    nextRevision = null,
    lastRevision = 2,
    versionCount = 2,
    username = "alice",
)
