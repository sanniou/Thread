package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.feature.FakeContentLinkRepository
import ai.saniou.thread.feature.FakeInboxRepository
import ai.saniou.thread.feature.runAppViewModelTest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Adapter tests for [InboxViewModel]: filters are forwarded to the holder and one-shot
 * link-resolution outcomes are exposed as adapter effects.
 */
class InboxViewModelTest {

    @Test
    fun exposesTheHolderDefaultFilter() = runAppViewModelTest {
        val viewModel = InboxViewModelHarness().createViewModel()

        assertEquals("", viewModel.state.value.filter.query)
        assertEquals(false, viewModel.state.value.filter.unreadOnly)
    }

    @Test
    fun filterEventsAreForwardedToTheHolder() = runAppViewModelTest {
        val viewModel = InboxViewModelHarness().createViewModel()
        runCurrent()

        viewModel.onEvent(InboxContract.Event.QueryChanged("reply"))
        viewModel.onEvent(InboxContract.Event.UnreadOnlyChanged(true))
        viewModel.onEvent(InboxContract.Event.SourceChanged("tieba"))

        val filter = viewModel.state.value.filter
        assertEquals("reply", filter.query)
        assertTrue(filter.unreadOnly)
        assertEquals("tieba", filter.sourceId)
    }

    @Test
    fun openReferenceEmitsTheResolvedEffect() = runAppViewModelTest {
        val reference = ContentReference(
            kind = ContentReferenceKind.TOPIC,
            id = "topic-1",
            sourceId = "tieba",
        )
        val harness = InboxViewModelHarness()
        harness.links.resolution = LinkResolution.Internal(reference, availableOffline = true)

        val viewModel = harness.createViewModel()
        val effects = mutableListOf<InboxEffect>()
        backgroundScope.launch { viewModel.effects.collect { effects += it } }
        runCurrent()

        viewModel.onEvent(InboxContract.Event.OpenReference(reference))
        runCurrent()

        assertEquals(1, effects.size)
        assertEquals(InboxEffect.OpenInternal(reference), effects.single())
    }

    @Test
    fun readAndMuteMutationsGoThroughTheInjectedRepository() = runAppViewModelTest {
        val harness = InboxViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(InboxContract.Event.MarkRead("event-1"))
        viewModel.onEvent(InboxContract.Event.SetSourceMuted("tieba", true))
        runCurrent()

        assertEquals(listOf("event-1" to true), harness.repository.markedRead)
        assertEquals(listOf("tieba" to true), harness.repository.muted)
    }
}

private class InboxViewModelHarness(
    val repository: FakeInboxRepository = FakeInboxRepository(),
    val links: FakeContentLinkRepository = FakeContentLinkRepository(),
) {
    fun createViewModel(): InboxViewModel = InboxViewModel(
        repository = repository,
        linkRepository = links,
    )
}
