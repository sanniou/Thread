package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.home.testChannel
import ai.saniou.thread.domain.model.forum.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TopicMetadataStateHolderTest {

    @Test
    fun channelNameIsMirroredIntoState() = runTest {
        val (_, store) = createHolder(nameFlow = flowOf("Forum name"))

        assertEquals("Forum name", store.state.value.channelName)
    }

    @Test
    fun missingChannelNameDefaultsToEmptyString() = runTest {
        val (_, store) = createHolder(nameFlow = flowOf(null))

        assertEquals("", store.state.value.channelName)
    }

    @Test
    fun channelDetailSuccessIsMirrored() = runTest {
        val channel = testChannel(id = "c1")
        val (_, store) = createHolder(detailFlow = flowOf(channel))

        assertEquals(UiStateWrapper.Success(channel), store.state.value.channelDetail)
    }

    @Test
    fun missingChannelDetailBecomesLocalizedError() = runTest {
        val (_, store) = createHolder(detailFlow = flowOf(null))

        val error = store.state.value.channelDetail as UiStateWrapper.Error
        assertEquals("missing-detail", error.error.message)
    }

    @Test
    fun channelDetailFailureBecomesError() = runTest {
        val failure = IllegalStateException("detail boom")
        val (_, store) = createHolder(
            detailFlow = flow { throw failure },
        )

        val error = store.state.value.channelDetail as UiStateWrapper.Error
        assertSame(failure, error.error.throwable)
    }

    @Test
    fun initialPageIsRequestedAndJumpSwitchesThePager() = runTest {
        val feed = FakeTopicFeedSource()
        val (holder, store) = createHolder(feed = feed)
        backgroundScope.launch { store.state.value.topics.collect { } }
        runCurrent()

        assertEquals(listOf(1), feed.pageCalls)

        holder.jumpToPage(3)
        runCurrent()

        assertEquals(listOf(1, 3), feed.pageCalls)
    }

    @Test
    fun pagingFlowIsInstalledIntoStateAndSurvivesUnrelatedActions() = runTest {
        val feed = FakeTopicFeedSource()
        val (holder, store) = createHolder(feed = feed)

        // The paging flow is one field of the state snapshot, not a parallel holder property.
        val paging = store.state.value.topics
        backgroundScope.launch { paging.collect { } }
        runCurrent()

        assertEquals(listOf(1), feed.pageCalls)

        holder.toggleInfoDialog(true)
        assertTrue(store.state.value.showInfoDialog)
        assertSame(paging, store.state.value.topics)
    }

    @Test
    fun contentBlocksAreObserved() = runTest {
        val feed = FakeTopicFeedSource()
        createHolder(feed = feed)

        assertEquals(1, feed.blockCollections)
    }

    @Test
    fun infoDialogIsMirrored() = runTest {
        val (holder, store) = createHolder()

        holder.toggleInfoDialog(true)
        assertTrue(store.state.value.showInfoDialog)
    }

    @Test
    fun scrollToTopEmitsOneShotEffect() = runTest {
        val (holder, store) = createHolder()
        val effect = async { store.effects.first() }

        holder.scrollToTop()

        assertEquals(TopicContract.Effect.ScrollToTop, effect.await())
    }

    private fun TestScope.createHolder(
        nameFlow: Flow<String?> = flowOf(""),
        detailFlow: Flow<Channel?> = flowOf(null),
        feed: FakeTopicFeedSource = FakeTopicFeedSource(),
        initial: TopicUiState = TopicUiState(),
    ): Pair<TopicMetadataStateHolder, TopicStateStore> {
        val store = TopicStateStore(initial)
        val holder = TopicMetadataStateHolder(
            dependencies = TopicMetadataDependencies(
                channelName = { nameFlow },
                channelDetail = { detailFlow },
                feed = feed,
                text = FakeTopicText(),
            ),
            store = store,
            scope = backgroundScope,
        )
        runCurrent()
        return holder to store
    }
}