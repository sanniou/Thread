package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.feature.social.SocialDetailContract.Event
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SocialDetailStateHolderTest {

    @Test
    fun loadsThePostAndRebuildsItsContentGraphEdges() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        val post = testSocialPost()
        harness.repository.post = post

        runCurrent()

        assertEquals(post, harness.state.post)
        assertFalse(harness.state.isLoading)
        assertNull(harness.state.error)
        assertEquals(
            listOf(ContentReference(ContentReferenceKind.SOCIAL_POST, TEST_SOCIAL_POST_ID, TEST_SOCIAL_SOURCE_ID)),
            harness.repository.getPostCalls.map { (sourceId, postId) ->
                ContentReference(ContentReferenceKind.SOCIAL_POST, postId, sourceId)
            },
        )
        assertEquals(
            listOf(ContentReference(ContentReferenceKind.SOCIAL_POST, TEST_SOCIAL_POST_ID, TEST_SOCIAL_SOURCE_ID)),
            harness.graph.rebuilt,
        )
    }

    @Test
    fun aMissingPostShowsTheUnavailableMessage() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = null

        runCurrent()

        assertFalse(harness.state.isLoading)
        assertNull(harness.state.post)
        assertEquals(POST_UNAVAILABLE_MESSAGE, harness.state.error)
    }

    @Test
    fun loadFailurePrefersTheThrowableMessage() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.getPostFailure = IllegalStateException("offline")

        runCurrent()

        assertEquals("offline", harness.state.error)
        assertFalse(harness.state.isLoading)
    }

    @Test
    fun loadFailureWithoutAMessageFallsBackToTheResolver() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.getPostFailure = IllegalStateException()

        runCurrent()

        assertEquals(LOAD_FAILED_MESSAGE, harness.state.error)
    }

    @Test
    fun retryLoadsThePostAgain() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = null
        runCurrent()
        assertEquals(POST_UNAVAILABLE_MESSAGE, harness.state.error)
        harness.repository.post = testSocialPost()

        harness.holder.onEvent(Event.Retry)
        runCurrent()

        assertEquals(testSocialPost(), harness.state.post)
        assertNull(harness.state.error)
        assertEquals(2, harness.repository.getPostCalls.size)
    }

    @Test
    fun aFailedGraphRebuildDoesNotFailTheLoad() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = testSocialPost()
        harness.graph.rebuildFailure = IllegalStateException("graph unavailable")

        runCurrent()

        assertEquals(testSocialPost(), harness.state.post)
        assertNull(harness.state.error)
    }

    @Test
    fun relatedPagingUsesTheSocialPostReference() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        runCurrent()

        assertEquals(
            listOf(ContentReference(ContentReferenceKind.SOCIAL_POST, TEST_SOCIAL_POST_ID, TEST_SOCIAL_SOURCE_ID)),
            harness.graph.relatedRequests,
        )
    }

    @Test
    fun interactionSuccessReplacesThePost() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = testSocialPost()
        runCurrent()
        val updated = testSocialPost(
            activeInteractions = setOf(SocialInteraction.LIKE),
            interactionCounts = mapOf(SocialInteraction.LIKE to 1L),
        )
        harness.repository.interactionHandler = { _, _, _ -> Result.success(updated) }

        harness.holder.onEvent(Event.Interact(SocialInteraction.LIKE, enabled = true))
        runCurrent()

        assertEquals(updated, harness.state.post)
        assertNull(harness.state.message)
        assertEquals(
            listOf(InteractionCall(TEST_SOCIAL_POST_ID, SocialInteraction.LIKE, true)),
            harness.repository.interactionCalls,
        )
    }

    @Test
    fun interactionFailureShowsTheFailureMessage() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = testSocialPost()
        runCurrent()
        harness.repository.interactionHandler = { _, _, _ ->
            Result.failure(IllegalStateException("rate limited"))
        }

        harness.holder.onEvent(Event.Interact(SocialInteraction.REPOST, enabled = false))
        runCurrent()

        assertEquals("rate limited", harness.state.message)
        assertEquals(testSocialPost(), harness.state.post)
    }

    @Test
    fun interactionFailureWithoutAMessageFallsBackToTheResolver() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = testSocialPost()
        runCurrent()
        harness.repository.interactionHandler = { _, _, _ ->
            Result.failure(IllegalStateException())
        }

        harness.holder.onEvent(Event.Interact(SocialInteraction.BOOKMARK, enabled = true))
        runCurrent()

        assertEquals(INTERACTION_FAILED_MESSAGE, harness.state.message)
    }

    @Test
    fun interactionWithoutALoadedPostIsIgnored() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = null
        runCurrent()

        harness.holder.onEvent(Event.Interact(SocialInteraction.LIKE, enabled = true))
        runCurrent()

        assertTrue(harness.repository.interactionCalls.isEmpty())
        assertNull(harness.state.message)
    }

    @Test
    fun messageShownClearsTheInteractionFailure() = runTest {
        val harness = SocialDetailHarness(backgroundScope)
        harness.repository.post = testSocialPost()
        runCurrent()
        harness.repository.interactionHandler = { _, _, _ ->
            Result.failure(IllegalStateException("rate limited"))
        }
        harness.holder.onEvent(Event.Interact(SocialInteraction.LIKE, enabled = true))
        runCurrent()

        harness.holder.onEvent(Event.MessageShown)

        assertNull(harness.state.message)
    }
}
