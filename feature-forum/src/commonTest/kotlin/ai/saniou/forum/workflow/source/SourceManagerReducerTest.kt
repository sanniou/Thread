package ai.saniou.forum.workflow.source

import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceManagerReducerTest {

    private val descriptor = SourceDescriptor(
        id = "discourse",
        type = SourceType.DISCOURSE,
        displayName = "Discourse",
        baseUrl = "https://forum.example.com/",
    )

    @Test
    fun descriptorsLoadedStopsLoading() {
        val next = SourceManagerReducer.reduce(
            SourceManagerUiState(isLoading = true),
            SourceManagerAction.DescriptorsLoaded(listOf(descriptor)),
        )

        assertEquals(listOf(descriptor), next.descriptors)
        assertEquals(false, next.isLoading)
    }

    @Test
    fun addAndEditManageTheEditor() {
        val added = SourceManagerReducer.reduce(
            SourceManagerUiState(editing = descriptor),
            SourceManagerAction.AddRequested,
        )
        assertEquals(true, added.showEditor)
        assertNull(added.editing)

        val edited = SourceManagerReducer.reduce(added, SourceManagerAction.EditRequested(descriptor))
        assertEquals(true, edited.showEditor)
        assertEquals(descriptor, edited.editing)
    }

    @Test
    fun dismissAndCloseClearTheEditor() {
        val dismissed = SourceManagerReducer.reduce(
            SourceManagerUiState(editing = descriptor, showEditor = true),
            SourceManagerAction.EditorDismissed,
        )
        assertNull(dismissed.editing)
        assertEquals(false, dismissed.showEditor)

        val closed = SourceManagerReducer.reduce(
            SourceManagerUiState(editing = descriptor, showEditor = true),
            SourceManagerAction.EditorClosed,
        )
        assertNull(closed.editing)
        assertEquals(false, closed.showEditor)
    }

    @Test
    fun savingFlagTracksMutationWindow() {
        val started = SourceManagerReducer.reduce(
            SourceManagerUiState(),
            SourceManagerAction.SavingStarted,
        )
        assertEquals(true, started.isSaving)

        val finished = SourceManagerReducer.reduce(started, SourceManagerAction.SavingFinished)
        assertEquals(false, finished.isSaving)
    }
}
