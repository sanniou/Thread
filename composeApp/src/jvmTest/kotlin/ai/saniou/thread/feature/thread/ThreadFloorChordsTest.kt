package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Floor chords: R/Q/L/S/B/E/Shift+1/D, F/Shift+R/Shift+S.
 *
 * The pure matrix is the contract — every chord is gated by the same condition as the button
 * it mirrors, so "the action is unavailable" means `null` (the key bubbles) rather than a
 * swallowed key that looks broken.
 */
class ThreadFloorChordsTest {

    private val tieba = threadState()

    private fun focused(state: ThreadState, postId: String = "op-1001") =
        state.copy(focusPostId = postId)

    @Test
    fun noFocusedFloorMeansNoChord() {
        assertNull(threadFloorChord(tieba, Key.R))
        assertNull(threadFloorChord(tieba.copy(focusPostId = "missing"), Key.R))
    }

    @Test
    fun replyAndQuoteRequireAComposer() {
        val state = focused(tieba)
        assertEquals(ThreadEvent.ReplyTo("op-1001"), threadFloorChord(state, Key.R))
        assertEquals(ThreadEvent.Quote("op-1001"), threadFloorChord(state, Key.Q))

        val locked = state.copy(header = state.header!!.copy(locked = true))
        assertNull(threadFloorChord(locked, Key.R))
        assertNull(threadFloorChord(locked, Key.Q))

        val noQuote = state.copy(dialect = state.dialect.copy(supportsQuote = false))
        assertNull(threadFloorChord(noQuote, Key.Q))
    }

    @Test
    fun likeAndSaveFollowTheDialect() {
        val state = focused(threadState(capabilities = PreviewTiebaCapabilities.copy(supportsBookmarks = true)))
        assertEquals(ThreadEvent.ToggleLike("op-1001"), threadFloorChord(state, Key.L))
        assertEquals(ThreadEvent.ToggleSaved("op-1001"), threadFloorChord(state, Key.S))

        val plain = state.copy(dialect = state.dialect.copy(supportsLike = false, supportsSave = false))
        assertNull(threadFloorChord(plain, Key.L))
        assertNull(threadFloorChord(plain, Key.S))
    }

    @Test
    fun boostNeedsBothThePluginAndTheServersOwnCanBoost() {
        val discourse = focused(
            threadState(capabilities = PreviewDiscourseCapabilities.copy(supportsBoost = true)),
        )
        // The fixture floors carry canBoost = false: the plugin exists, this floor refuses one.
        assertNull(threadFloorChord(discourse, Key.B))

        val boostable = discourse.copy(posts = discourse.posts.map { it.copy(canBoost = true) })
        assertEquals(ThreadEvent.OpenBoostComposer("op-1001"), threadFloorChord(boostable, Key.B))

        // Tieba has no Boost connector; even a canBoost payload cannot make the chord fire.
        val tiebaBoostable = focused(tieba).let { state ->
            state.copy(posts = state.posts.map { it.copy(canBoost = true) })
        }
        assertNull(threadFloorChord(tiebaBoostable, Key.B))
    }

    @Test
    fun editAndDeleteFollowTheServerGates() {
        val state = focused(threadState(capabilities = PreviewDiscourseCapabilities))
        assertNull(threadFloorChord(state, Key.E))
        assertNull(threadFloorChord(state, Key.D))
        assertNull(threadFloorChord(state, Key.One, shift = true))

        val editable = state.copy(posts = state.posts.map { it.copy(canEdit = true, canDelete = true) })
        assertEquals(ThreadEvent.EditPost("op-1001"), threadFloorChord(editable, Key.E))
        assertEquals(ThreadEvent.RequestDeletePost("op-1001"), threadFloorChord(editable, Key.D))
        assertEquals(
            ThreadEvent.RequestDeletePost("op-1001"),
            threadFloorChord(editable, Key.One, shift = true),
        )
        // Plain 1 is not a delete chord; only Shift+1 is.
        assertNull(threadFloorChord(editable, Key.One))
    }

    @Test
    fun shareAndCopyLinkNeedARealUrl() {
        val state = focused(tieba)
        assertEquals(ThreadEvent.SharePost("op-1001"), threadFloorChord(state, Key.F))
        assertEquals(ThreadEvent.SharePost("op-1001"), threadFloorChord(state, Key.R, shift = true))
        assertEquals(ThreadEvent.CopyPostLink("op-1001"), threadFloorChord(state, Key.S, shift = true))

        val noLink = state.copy(
            header = state.header!!.copy(link = ""),
            posts = state.posts.map { it.copy(link = "") },
        )
        assertNull(threadFloorChord(noLink, Key.F))
        assertNull(threadFloorChord(noLink, Key.R, shift = true))
        assertNull(threadFloorChord(noLink, Key.S, shift = true))
    }

    @Test
    fun modifiedKeysAndDeletedFloorsAreInert() {
        val state = focused(tieba)
        assertNull(threadFloorChord(state, Key.R, ctrl = true))
        assertNull(threadFloorChord(state, Key.L, alt = true))

        val deleted = state.copy(
            posts = state.posts.map { it.copy(isDeleted = true, canEdit = true, canDelete = true) },
        )
        assertNull(threadFloorChord(deleted, Key.L))
        assertNull(threadFloorChord(deleted, Key.E))
        assertNull(threadFloorChord(deleted, Key.D))
    }

    @Test
    fun unboundKeysStayWithTheShell() {
        val state = focused(tieba)
        assertNull(threadFloorChord(state, Key.X))
        assertNull(threadFloorChord(state, Key.G))
        // Shift+L is 跳到首条未读, handled before the floor chords.
        assertNull(threadFloorChord(state, Key.L, shift = true))
    }
}
