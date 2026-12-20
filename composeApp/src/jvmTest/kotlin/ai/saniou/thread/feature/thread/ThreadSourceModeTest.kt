package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.preview.previewThreadState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Desktop source mode (VS Code reading chrome): the reducer flag and the floor cursor.
 */
class ThreadSourceModeTest {

    @Test
    fun reducerTogglesTheFlagAndEntryKeepsIt() {
        val on = ThreadReducer.reduce(previewThreadState(), ThreadEvent.ToggleSourceMode).state
        assertTrue(on.sourceMode)
        val off = ThreadReducer.reduce(on, ThreadEvent.ToggleSourceMode).state
        assertTrue(!off.sourceMode)
    }

    @Test
    fun jkMovesTheFloorCursorAndScrollsToIt() {
        val state = previewThreadState()
        val ids = state.posts.map { it.id }
        val moved = ThreadReducer.reduce(
            state.copy(focusPostId = ids.first()),
            ThreadEvent.FocusAdjacentPost(1),
        ).state
        assertEquals(ids[1], moved.focusPostId)
        assertEquals(ids[1], moved.scrollRequest?.postId)
    }
}
