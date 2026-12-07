package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.LocalThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.primitives.ThreadTextInputFocusTrackerV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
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
class ThreadFloorChordsV2Test {

    private val tieba = threadState()

    private fun focused(state: ThreadStateV2, postId: String = "op-1001") =
        state.copy(focusPostId = postId)

    @Test
    fun noFocusedFloorMeansNoChord() {
        assertNull(threadFloorChordV2(tieba, Key.R))
        assertNull(threadFloorChordV2(tieba.copy(focusPostId = "missing"), Key.R))
    }

    @Test
    fun replyAndQuoteRequireAComposer() {
        val state = focused(tieba)
        assertEquals(ThreadEventV2.ReplyTo("op-1001"), threadFloorChordV2(state, Key.R))
        assertEquals(ThreadEventV2.Quote("op-1001"), threadFloorChordV2(state, Key.Q))

        val locked = state.copy(header = state.header!!.copy(locked = true))
        assertNull(threadFloorChordV2(locked, Key.R))
        assertNull(threadFloorChordV2(locked, Key.Q))

        val noQuote = state.copy(dialect = state.dialect.copy(supportsQuote = false))
        assertNull(threadFloorChordV2(noQuote, Key.Q))
    }

    @Test
    fun likeAndSaveFollowTheDialect() {
        val state = focused(threadState(capabilities = PreviewTiebaCapabilities.copy(supportsBookmarks = true)))
        assertEquals(ThreadEventV2.ToggleLike("op-1001"), threadFloorChordV2(state, Key.L))
        assertEquals(ThreadEventV2.ToggleSaved("op-1001"), threadFloorChordV2(state, Key.S))

        val plain = state.copy(dialect = state.dialect.copy(supportsLike = false, supportsSave = false))
        assertNull(threadFloorChordV2(plain, Key.L))
        assertNull(threadFloorChordV2(plain, Key.S))
    }

    @Test
    fun boostNeedsBothThePluginAndTheServersOwnCanBoost() {
        val discourse = focused(
            threadState(capabilities = PreviewDiscourseCapabilities.copy(supportsBoost = true)),
        )
        // The fixture floors carry canBoost = false: the plugin exists, this floor refuses one.
        assertNull(threadFloorChordV2(discourse, Key.B))

        val boostable = discourse.copy(posts = discourse.posts.map { it.copy(canBoost = true) })
        assertEquals(ThreadEventV2.OpenBoostComposer("op-1001"), threadFloorChordV2(boostable, Key.B))

        // Tieba has no Boost connector; even a canBoost payload cannot make the chord fire.
        val tiebaBoostable = focused(tieba).let { state ->
            state.copy(posts = state.posts.map { it.copy(canBoost = true) })
        }
        assertNull(threadFloorChordV2(tiebaBoostable, Key.B))
    }

    @Test
    fun editAndDeleteFollowTheServerGates() {
        val state = focused(threadState(capabilities = PreviewDiscourseCapabilities))
        assertNull(threadFloorChordV2(state, Key.E))
        assertNull(threadFloorChordV2(state, Key.D))
        assertNull(threadFloorChordV2(state, Key.One, shift = true))

        val editable = state.copy(posts = state.posts.map { it.copy(canEdit = true, canDelete = true) })
        assertEquals(ThreadEventV2.EditPost("op-1001"), threadFloorChordV2(editable, Key.E))
        assertEquals(ThreadEventV2.RequestDeletePost("op-1001"), threadFloorChordV2(editable, Key.D))
        assertEquals(
            ThreadEventV2.RequestDeletePost("op-1001"),
            threadFloorChordV2(editable, Key.One, shift = true),
        )
        // Plain 1 is not a delete chord; only Shift+1 is.
        assertNull(threadFloorChordV2(editable, Key.One))
    }

    @Test
    fun shareAndCopyLinkNeedARealUrl() {
        val state = focused(tieba)
        assertEquals(ThreadEventV2.SharePost("op-1001"), threadFloorChordV2(state, Key.F))
        assertEquals(ThreadEventV2.SharePost("op-1001"), threadFloorChordV2(state, Key.R, shift = true))
        assertEquals(ThreadEventV2.CopyPostLink("op-1001"), threadFloorChordV2(state, Key.S, shift = true))

        val noLink = state.copy(
            header = state.header!!.copy(link = ""),
            posts = state.posts.map { it.copy(link = "") },
        )
        assertNull(threadFloorChordV2(noLink, Key.F))
        assertNull(threadFloorChordV2(noLink, Key.R, shift = true))
        assertNull(threadFloorChordV2(noLink, Key.S, shift = true))
    }

    @Test
    fun modifiedKeysAndDeletedFloorsAreInert() {
        val state = focused(tieba)
        assertNull(threadFloorChordV2(state, Key.R, ctrl = true))
        assertNull(threadFloorChordV2(state, Key.L, alt = true))

        val deleted = state.copy(
            posts = state.posts.map { it.copy(isDeleted = true, canEdit = true, canDelete = true) },
        )
        assertNull(threadFloorChordV2(deleted, Key.L))
        assertNull(threadFloorChordV2(deleted, Key.E))
        assertNull(threadFloorChordV2(deleted, Key.D))
    }

    @Test
    fun unboundKeysStayWithTheShell() {
        val state = focused(tieba)
        assertNull(threadFloorChordV2(state, Key.X))
        assertNull(threadFloorChordV2(state, Key.G))
        // Shift+L is 跳到首条未读, handled before the floor chords.
        assertNull(threadFloorChordV2(state, Key.L, shift = true))
    }
}

/**
 * The same chords through the real page: focus with J, then the chord.
 *
 * The reducer-only tests above prove the gates; these prove the page wires the focused floor
 * (and only the focused floor) and that the text-input focus tracker really suppresses them.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadFloorChordPageV2Test {

    private class Harness {
        var state by mutableStateOf(previewThreadState())
        val events = mutableListOf<ThreadEventV2>()
        val onEvent: (ThreadEventV2) -> Unit = { event ->
            events += event
            state = ThreadReducerV2.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness) {
        // The workbench shell provides this tracker in production; the page's chord guard
        // and the composer field must see the same counter in a test too.
        val tracker = remember { ThreadTextInputFocusTrackerV2() }
        CompositionLocalProvider(LocalThreadTextInputFocusTrackerV2 provides tracker) {
            V2TestTheme(width = 1_280.dp, height = 900.dp) {
                ThreadPageV2(state = harness.state, onEvent = harness.onEvent)
            }
        }
    }

    @Test
    fun rRepliesToTheFocusedFloor() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.J) }
        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.R) }
        waitForIdle()

        runOnIdle {
            assertTrue(harness.state.composer.expanded)
            // J starts at the first post and moves one further, so the focused floor is r2.
            assertEquals("r2", harness.state.composer.replyToPostId)
        }
    }

    @Test
    fun unavailableChordsLeaveThePageUntouched() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        // The Tieba fixture floors are not editable/deletable by this reader.
        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.J) }
        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.E) }
        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.D) }
        waitForIdle()

        runOnIdle {
            assertNull(harness.state.composer.editingPostId)
            assertNull(harness.state.deleteTargetPostId)
            assertFalse(harness.events.any { it is ThreadEventV2.EditPost })
            assertFalse(harness.events.any { it is ThreadEventV2.RequestDeletePost })
        }
    }

    @Test
    fun chordsDoNotFireWhileATextFieldHasFocus() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.J) }
        // Focus the composer: the page's tracker must hand every floor chord back to the field.
        onNodeWithContentDescription("回复内容").performTextInput("hello")
        onNodeWithContentDescription("回复内容").performKeyInput { pressKey(Key.L) }
        waitForIdle()

        runOnIdle {
            assertTrue(harness.state.post("op-1001")!!.liked, "L must not toggle the like while typing")
        }
    }
}
