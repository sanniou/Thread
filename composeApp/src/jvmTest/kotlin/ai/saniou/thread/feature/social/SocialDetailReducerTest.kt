package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.social.SocialInteraction
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SocialDetailReducerTest {

    private val initial = SocialDetailUiState()
    private val post = testSocialPost()

    @Test
    fun loadStartedClearsThePreviousError() {
        val state = SocialDetailReducer.reduce(
            initial.copy(error = "old", isLoading = false),
            SocialDetailAction.LoadStarted,
        )

        assertTrue(state.isLoading)
        assertNull(state.error)
    }

    @Test
    fun postLoadedReplacesThePostAndStopsLoading() {
        val state = SocialDetailReducer.reduce(
            initial.copy(isLoading = true, error = "old"),
            SocialDetailAction.PostLoaded(post),
        )

        assertFalse(state.isLoading)
        assertEquals(post, state.post)
        assertNull(state.error)
    }

    @Test
    fun loadFailedShowsTheErrorAndStopsLoading() {
        val state = SocialDetailReducer.reduce(
            initial.copy(isLoading = true, post = post),
            SocialDetailAction.LoadFailed("offline"),
        )

        assertFalse(state.isLoading)
        assertEquals("offline", state.error)
        assertEquals(post, state.post)
    }

    @Test
    fun messageShownClearsTheTransientMessage() {
        val state = SocialDetailReducer.reduce(
            initial.copy(message = "rate limited"),
            SocialDetailAction.MessageShown,
        )

        assertNull(state.message)
    }

    @Test
    fun interactionSucceededReplacesThePostAndClearsTheMessage() {
        val updated = post.copy(activeInteractions = setOf(SocialInteraction.LIKE))
        val state = SocialDetailReducer.reduce(
            initial.copy(post = post, message = "old"),
            SocialDetailAction.InteractionSucceeded(updated),
        )

        assertEquals(updated, state.post)
        assertNull(state.message)
    }

    @Test
    fun interactionFailedKeepsThePostAndShowsTheMessage() {
        val state = SocialDetailReducer.reduce(
            initial.copy(post = post),
            SocialDetailAction.InteractionFailed("rate limited"),
        )

        assertEquals(post, state.post)
        assertEquals("rate limited", state.message)
    }

    @Test
    fun relatedPagerReplacementKeepsTheRestOfTheState() {
        val pager = flowOf(PagingData.empty<RelatedContent>())
        val state = SocialDetailReducer.reduce(
            initial.copy(post = post),
            SocialDetailAction.RelatedPagerChanged(pager),
        )

        assertSame(pager, state.related)
        assertEquals(post, state.post)
    }
}
