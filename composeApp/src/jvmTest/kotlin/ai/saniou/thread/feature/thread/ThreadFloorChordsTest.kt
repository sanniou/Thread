package ai.saniou.thread.feature.thread

import ai.saniou.coreui.design.primitives.LocalThreadTextInputFocusTracker
import ai.saniou.coreui.design.primitives.ThreadTextInputFocusTracker
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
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

/**
 * The same chords through the real page: focus with J, then the chord.
 *
 * The reducer-only tests above prove the gates; these prove the page wires the focused floor
 * (and only the focused floor) and that the text-input focus tracker really suppresses them.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadFloorChordPageTest {

    private class Harness {
        var state by mutableStateOf(previewThreadState())
        val events = mutableListOf<ThreadEvent>()
        val onEvent: (ThreadEvent) -> Unit = { event ->
            events += event
            state = ThreadReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness) {
        // The workbench shell provides this tracker in production; the page's chord guard
        // and the composer field must see the same counter in a test too.
        val tracker = remember { ThreadTextInputFocusTracker() }
        CompositionLocalProvider(LocalThreadTextInputFocusTracker provides tracker) {
            TestTheme(width = 1_280.dp, height = 900.dp) {
                ThreadPage(state = harness.state, onEvent = harness.onEvent)
            }
        }
    }

    @Test
    fun rRepliesToTheFocusedFloor() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.J) }
        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.R) }
        waitForIdle()

        runOnIdle {
            assertTrue(harness.state.composer.expanded)
            // J starts at the first post and moves one further, so the focused floor is r2.
            // The floor is the *anchor* (`quotePostId`), the id the connectors thread by;
            // `replyToPostId` is reserved for 楼中楼 targets and stays empty here.
            assertEquals("r2", harness.state.composer.quotePostId)
            assertEquals(null, harness.state.composer.replyToPostId)
        }
    }

    @Test
    fun unavailableChordsLeaveThePageUntouched() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        // The Tieba fixture floors are not editable/deletable by this reader.
        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.J) }
        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.E) }
        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.D) }
        waitForIdle()

        runOnIdle {
            assertNull(harness.state.composer.editingPostId)
            assertNull(harness.state.deleteTargetPostId)
            assertFalse(harness.events.any { it is ThreadEvent.EditPost })
            assertFalse(harness.events.any { it is ThreadEvent.RequestDeletePost })
        }
    }

    @Test
    fun chordsDoNotFireWhileATextFieldHasFocus() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.J) }
        // Focus the composer: the page's tracker must hand every floor chord back to the field.
        onNodeWithContentDescription("回复内容").performTextInput("hello")
        onNodeWithContentDescription("回复内容").performKeyInput { pressKey(Key.L) }
        waitForIdle()

        runOnIdle {
            assertTrue(harness.state.post("op-1001")!!.liked, "L must not toggle the like while typing")
        }
    }
}
