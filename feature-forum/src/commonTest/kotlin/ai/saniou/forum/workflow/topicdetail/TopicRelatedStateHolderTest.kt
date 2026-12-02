package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.usecase.thread.FetchTopicImagePageUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicImagesUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TopicRelatedStateHolderTest {

    private val reference = ContentReference(
        kind = ContentReferenceKind.TOPIC,
        id = TEST_TOPIC_ID,
        sourceId = TEST_SOURCE_ID,
    )

    @Test
    fun relatedPagerIsCreatedForTheTopicAndExposedInState() = runTest {
        val harness = createHarness()

        runCurrent()

        assertEquals(listOf(reference), harness.graph.relatedReferences)
        assertSame(harness.graph.relatedFlow, harness.store.state.value.related)
    }

    @Test
    fun loadingTheTopicRebuildsTheContentGraphOnce() = runTest {
        val harness = createHarness()
        runCurrent()
        assertTrue(harness.graph.rebuildReferences.isEmpty())

        harness.store.dispatch(TopicDetailAction.MetadataLoaded(testTopicMetadata()))
        runCurrent()

        assertEquals(listOf(reference), harness.graph.rebuildReferences)

        // Re-emitting an equal metadata object must not rebuild again (LaunchedEffect equality).
        harness.store.dispatch(TopicDetailAction.MetadataLoaded(testTopicMetadata()))
        runCurrent()

        assertEquals(listOf(reference), harness.graph.rebuildReferences)
    }

    @Test
    fun enteringTheScreenMarksTheTopicAsLastContent() = runTest {
        val harness = createHarness()

        runCurrent()

        val saved = harness.workspace.updates.single()
        assertEquals(
            RestorableContentReference(
                kind = RestorableContentKind.TOPIC,
                id = TEST_TOPIC_ID,
                sourceId = TEST_SOURCE_ID,
                workspace = WorkspaceDestination.FORUM,
            ),
            saved.lastContent,
        )
        assertEquals(1_000L, saved.updatedAtEpochMillis)
    }

    @Test
    fun leaveClearsTheMatchingLastContentThenEmitsNavigateBack() = runTest {
        val harness = createHarness()
        val effects = collectEffects(harness.store)
        runCurrent()

        harness.holder.leave()
        runCurrent()

        assertNull(harness.workspace.session.value.lastContent)
        assertEquals(listOf(TopicDetailEffect.NavigateBack), effects)
    }

    @Test
    fun leaveKeepsAnUnrelatedLastContent() = runTest {
        val harness = createHarness()
        runCurrent()

        val unrelated = RestorableContentReference(
            kind = RestorableContentKind.ARTICLE,
            id = "article-1",
            workspace = WorkspaceDestination.READER,
        )
        harness.workspace.session.value =
            harness.workspace.session.value.copy(lastContent = unrelated)

        harness.holder.leave()
        runCurrent()

        assertEquals(unrelated, harness.workspace.session.value.lastContent)
    }

    @Test
    fun imageProviderUsesTheCurrentMetadataChannel() = runTest {
        val harness = createHarness()
        runCurrent()

        harness.store.dispatch(TopicDetailAction.MetadataLoaded(testTopicMetadata(channelId = "42")))
        runCurrent()
        val withMetadata = harness.holder.imageProvider()
        assertTrue(withMetadata.supportsPaging)

        harness.store.dispatch(TopicDetailAction.MetadataLoading)
        val withoutMetadata = harness.holder.imageProvider()
        assertFalse(withoutMetadata.supportsPaging)
    }

    private fun TestScope.createHarness(
        initial: TopicDetailUiState = TopicDetailUiState(),
    ): Harness {
        val graph = FakeContentGraphRepository()
        val workspace = FakeWorkspaceSessionRepository()
        val store = TopicDetailStore(initial)
        val topicRepository = FakeTopicRepository()
        val holder = TopicRelatedStateHolder(
            dependencies = TopicRelatedDependencies(
                sourceId = TEST_SOURCE_ID,
                topicId = TEST_TOPIC_ID,
                contentGraph = graph,
                workspace = UpdateWorkspaceSessionUseCase(workspace),
                getTopicImages = GetTopicImagesUseCase(topicRepository),
                fetchTopicImagePage = FetchTopicImagePageUseCase(topicRepository),
                clock = { 1_000L },
            ),
            store = store,
            scope = backgroundScope,
        )
        return Harness(holder, store, graph, workspace)
    }

    private class Harness(
        val holder: TopicRelatedStateHolder,
        val store: TopicDetailStore,
        val graph: FakeContentGraphRepository,
        val workspace: FakeWorkspaceSessionRepository,
    )
}
