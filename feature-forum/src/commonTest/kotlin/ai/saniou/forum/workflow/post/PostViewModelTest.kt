package ai.saniou.forum.workflow.post

import ai.saniou.forum.workflow.FakeSourceCatalog
import ai.saniou.forum.workflow.runForumViewModelTest
import ai.saniou.forum.workflow.viewModelSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.usecase.post.CreateReplyUseCase
import ai.saniou.thread.domain.usecase.post.CreateThreadUseCase
import ai.saniou.thread.domain.usecase.post.DiscardPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.GetPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.SavePostDraftUseCase
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter tests for [PostViewModel]: the adapter resolves attachment capability through the
 * injected [ai.saniou.thread.domain.source.SourceCatalog], exposes holder state and forwards
 * editor events (including the debounced draft save).
 */
class PostViewModelTest {

    @Test
    fun paramsAndAttachmentCapabilityAreWiredIntoTheHolder() = runForumViewModelTest {
        val harness = PostViewModelHarness(supportsAttachments = true)

        val viewModel = harness.createViewModel()
        runCurrent()

        assertEquals("Forum", viewModel.state.value.forumName)
        assertTrue(viewModel.state.value.supportsAttachments)
        assertFalse(viewModel.state.value.isDraftLoading)
        assertNull(viewModel.state.value.postBody.title)
    }

    @Test
    fun unsupportedSourceDisablesAttachments() = runForumViewModelTest {
        val viewModel = PostViewModelHarness(supportsAttachments = false).createViewModel()
        runCurrent()

        assertFalse(viewModel.state.value.supportsAttachments)
    }

    @Test
    fun editorEventsAreForwardedToTheHolder() = runForumViewModelTest {
        val harness = PostViewModelHarness(supportsAttachments = false)
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(PostContract.Event.UpdateTitle("Hello"))
        assertEquals("Hello", viewModel.state.value.postBody.title)

        viewModel.onEvent(PostContract.Event.UpdateContent(ComposerText.of("Body", 4)))
        assertEquals("Body", viewModel.state.value.postBody.content)
        assertEquals(4, viewModel.state.value.content.cursor)

        viewModel.onEvent(PostContract.Event.ToggleConfirmDialog)
        assertTrue(viewModel.state.value.showConfirmDialog)
        viewModel.onEvent(PostContract.Event.ToggleConfirmDialog)
        assertFalse(viewModel.state.value.showConfirmDialog)
    }

    @Test
    fun debouncedDraftSaveUsesTheInjectedDraftRepository() = runForumViewModelTest {
        val harness = PostViewModelHarness()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(PostContract.Event.UpdateTitle("Draft title"))
        advanceTimeBy(1_000)
        runCurrent()

        val saved = assertNotNull(harness.drafts.saves.lastOrNull())
        assertEquals("Draft title", saved.draft.title)
    }
}

private class PostViewModelHarness(
    supportsAttachments: Boolean = true,
    val drafts: FakePostDraftRepository = FakePostDraftRepository(),
    val posts: FakePostRepository = FakePostRepository(),
) {
    private val catalog = FakeSourceCatalog(
        sources = listOf(
            viewModelSource(
                capabilities = SourceCapabilities(supportsAttachments = supportsAttachments),
            ),
        ),
    )

    fun createViewModel(): PostViewModel = PostViewModel(
        createThreadUseCase = CreateThreadUseCase(posts),
        createReplyUseCase = CreateReplyUseCase(posts),
        getPostDraft = GetPostDraftUseCase(drafts),
        savePostDraft = SavePostDraftUseCase(drafts),
        discardPostDraft = DiscardPostDraftUseCase(drafts),
        sourceCatalog = catalog,
        params = PostViewModelParams(
            sourceId = "tieba",
            channelId = "channel-1",
            forumName = "Forum",
        ),
    )
}
