package ai.saniou.forum.workflow.init

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SourceInitReducerTest {

    private val error = AppError(message = "boom")

    @Test
    fun startShowsLoading() {
        val next = SourceInitReducer.reduce(
            SourceInitUiState(sourceName = "贴吧", isInitialized = true),
            SourceInitAction.InitializationStarted,
        )

        assertEquals(UiStateWrapper.Loading, next.uiState)
        // Loading does not retract a previously reported completion.
        assertTrue(next.isInitialized)
        assertEquals("贴吧", next.sourceName)
    }

    @Test
    fun successMarksInitialized() {
        val next = SourceInitReducer.reduce(
            SourceInitUiState(sourceName = "贴吧"),
            SourceInitAction.InitializationSucceeded,
        )

        assertTrue(next.isInitialized)
        assertEquals(UiStateWrapper.Success(Unit), next.uiState)
    }

    @Test
    fun failureExposesErrorWithoutMarkingInitialized() {
        val next = SourceInitReducer.reduce(
            SourceInitUiState(sourceName = "贴吧"),
            SourceInitAction.InitializationFailed(error),
        )

        assertEquals(false, next.isInitialized)
        assertEquals(error, assertIs<UiStateWrapper.Error>(next.uiState).error)
    }
}
