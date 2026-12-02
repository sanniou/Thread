package ai.saniou.forum.workflow.reference

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReferenceReducerTest {

    private fun reduce(state: ReferenceUiState, action: ReferenceAction) =
        ReferenceReducer.reduce(state, action)

    @Test
    fun loadingKeepsPreviousReplyAndClearsError() {
        val state = reduce(
            ReferenceUiState(reply = testComment("old"), error = "old error"),
            ReferenceAction.Loading,
        )

        assertTrue(state.isLoading)
        assertEquals("old", state.reply?.id)
        assertNull(state.error)
    }

    @Test
    fun loadedStopsLoadingAndStoresReply() {
        val state = reduce(
            ReferenceUiState(isLoading = true),
            ReferenceAction.Loaded(testComment("7")),
        )

        assertFalse(state.isLoading)
        assertEquals("7", state.reply?.id)
        assertNull(state.error)
    }

    @Test
    fun loadFailedStopsLoadingAndKeepsReply() {
        val state = reduce(
            ReferenceUiState(isLoading = true, reply = testComment("old")),
            ReferenceAction.LoadFailed("failed:boom"),
        )

        assertFalse(state.isLoading)
        assertEquals("old", state.reply?.id)
        assertEquals("failed:boom", state.error)
    }

    @Test
    fun clearedResetsEverything() {
        val state = reduce(
            ReferenceUiState(isLoading = true, reply = testComment("1"), error = "e"),
            ReferenceAction.Cleared,
        )

        assertEquals(ReferenceUiState(), state)
    }
}
