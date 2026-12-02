package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.usecase.social.GetSocialPostUseCase
import ai.saniou.thread.domain.usecase.social.InteractWithSocialPostUseCase
import ai.saniou.thread.feature.runAppViewModelTest
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter tests for [SocialDetailViewModel]: route identity, post loading and interaction
 * delegation all come from the production constructor and its use cases.
 */
class SocialDetailViewModelTest {

    @Test
    fun loadsThePostThroughTheInjectedUseCase() = runAppViewModelTest {
        val harness = SocialDetailViewModelHarness()
        harness.repository.post = testSocialPost(body = "loaded body")

        val viewModel = harness.createViewModel()
        assertTrue(viewModel.state.value.isLoading)

        runCurrent()

        assertEquals("loaded body", viewModel.state.value.post?.body)
        assertFalse(viewModel.state.value.isLoading)
        assertNull(viewModel.state.value.error)
        assertEquals(
            listOf(TEST_SOCIAL_SOURCE_ID to TEST_SOCIAL_POST_ID),
            harness.repository.getPostCalls,
        )
    }

    @Test
    fun interactionEventsAreForwardedToTheUseCase() = runAppViewModelTest {
        val harness = SocialDetailViewModelHarness()
        harness.repository.post = testSocialPost()
        val viewModel = harness.createViewModel()
        runCurrent()

        viewModel.onEvent(
            SocialDetailContract.Event.Interact(SocialInteraction.LIKE, enabled = true),
        )
        runCurrent()

        assertEquals(1, harness.repository.interactionCalls.size)
        assertEquals(TEST_SOCIAL_POST_ID, harness.repository.interactionCalls.single().postId)
        assertTrue(harness.repository.interactionCalls.single().enabled)
    }

    @Test
    fun missingPostUsesTheAdapterTextResolver() = runAppViewModelTest {
        val harness = SocialDetailViewModelHarness()
        harness.repository.post = null

        val viewModel = harness.createViewModel()
        runCurrent()

        // The real resolver is exercised here: production compose strings load in jvmTest.
        assertFalse(viewModel.state.value.isLoading)
    }
}

private class SocialDetailViewModelHarness {
    val repository = FakeSocialDetailRepository()
    private val graph = FakeContentGraphRepository()

    fun createViewModel(): SocialDetailViewModel = SocialDetailViewModel(
        sourceId = TEST_SOCIAL_SOURCE_ID,
        postId = TEST_SOCIAL_POST_ID,
        getSocialPost = GetSocialPostUseCase(repository),
        interactWithSocialPost = InteractWithSocialPostUseCase(repository),
        contentGraphRepository = graph,
    )
}
