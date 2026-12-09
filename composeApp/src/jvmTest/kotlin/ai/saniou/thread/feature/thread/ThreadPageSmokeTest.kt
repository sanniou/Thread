package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.LocalThreadTextInputFocusTracker
import ai.saniou.coreui.components.primitives.ThreadTextInputFocusTracker
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ThreadPageSmokeTest {

    private class Harness {
        var state by mutableStateOf(previewThreadState())
        val onEvent: (ThreadEvent) -> Unit = { event ->
            state = ThreadReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness, width: Dp, height: Dp) {
        TestTheme(width = width, height = height) {
            // The page and its composer dock must share one focus tracker, exactly as the
            // real shell provides it; otherwise "inert while typing" is untestable here.
            val tracker = remember { ThreadTextInputFocusTracker() }
            CompositionLocalProvider(LocalThreadTextInputFocusTracker provides tracker) {
                ThreadPage(state = harness.state, onEvent = harness.onEvent)
            }
        }
    }

    private val title = previewThreadState().header!!.title
    private val opBody = previewThreadState().posts.first().body.take(12)

    @Test
    fun rendersReadingColumnOnPhone() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness, 392.dp, 844.dp) }
        waitForIdle()
        onAllNodesWithText(title)[0].assertIsDisplayed()
        onAllNodesWithText(opBody, substring = true)[0].assertIsDisplayed()
        onNodeWithText("回复主题…").assertIsDisplayed()
    }

    @Test
    fun theWatchSheetOpensFromTheMenuAndWritesAChosenLevel() = runComposeUiTest {
        val harness = Harness()
        // Tracking is a Discourse capability; the Tieba preview source has no connector.
        harness.state = previewThreadState(capabilities = PreviewDiscourseCapabilities)
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        // The composer dock has its own ⋯; index 0 is the reading header's menu.
        onAllNodesWithContentDescription("更多操作")[0].performClick()
        waitForIdle()
        onNodeWithText("关注级别：", substring = true).performClick()
        waitForIdle()

        onNodeWithText("已静音").performClick()
        waitForIdle()

        assertEquals(ThreadWatchLevel.Muted, harness.state.watchPending)
        assertTrue(harness.state.watchSheetOpen, "the sheet waits for the server")
    }

    @Test
    fun aSourceWithoutTrackingOffersNoWatchOrUnreadEntry() = runComposeUiTest {
        val harness = Harness()
        // The Tieba preview source has no `TopicTrackingConnector`.
        harness.state = previewThreadState(capabilities = PreviewTiebaCapabilities)
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        // The composer dock has its own ⋯; index 0 is the reading header's menu.
        onAllNodesWithContentDescription("更多操作")[0].performClick()
        waitForIdle()

        onNodeWithText("标记为未读").assertDoesNotExist()
        onNodeWithText("关注级别：", substring = true).assertDoesNotExist()
    }

    @Test
    fun theOverflowMenuChordsActuallyDoSomething() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        // `G` opens the jump dialog the ⋯ menu advertises.
        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.G) }
        waitForIdle()
        assertTrue(harness.state.jumpDialogOpen)

        // Esc closes it again, and `Shift+L` jumps to the first unread row.
        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertTrue(!harness.state.jumpDialogOpen)

        val firstUnread = harness.state.firstUnreadPostId
        if (firstUnread != null) {
            onNodeWithTag("thread-thread-page").performKeyInput {
                keyDown(Key.ShiftLeft)
                pressKey(Key.L)
                keyUp(Key.ShiftLeft)
            }
            waitForIdle()
            assertEquals(firstUnread, harness.state.focusPostId)
        }
    }

    @Test
    fun shiftThreeOpensTheSameJumpDialogAsG() = runComposeUiTest {
        val harness = Harness()
        // Tieba fixtures plus the in-topic search field: the typing half of the test needs
        // a field that registers with the shared text-input focus tracker.
        harness.state = previewThreadState(
            capabilities = PreviewTiebaCapabilities.copy(supportsTopicSearch = true),
        )
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        // §4.2 row 16: the reference advertises `⇧3`; `G` and `⇧3` open one dialog.
        onNodeWithTag("thread-thread-page").performKeyInput {
            keyDown(Key.ShiftLeft)
            pressKey(Key.Three)
            keyUp(Key.ShiftLeft)
        }
        waitForIdle()
        assertTrue(harness.state.jumpDialogOpen)

        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertTrue(!harness.state.jumpDialogOpen)

        // Never while a text field has focus: the in-topic search field (a
        // ThreadTextField, which registers with the shared focus tracker) keeps the key.
        onNodeWithTag(TOPIC_SEARCH_FIELD_TAG).performTextInput("x")
        waitForIdle()
        onNodeWithTag(TOPIC_SEARCH_FIELD_TAG).performKeyInput {
            keyDown(Key.ShiftLeft)
            pressKey(Key.Three)
            keyUp(Key.ShiftLeft)
        }
        waitForIdle()
        assertTrue(!harness.state.jumpDialogOpen)
    }

    @Test
    fun rendersReadingColumnOnTablet() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness, 1024.dp, 768.dp) }
        waitForIdle()
        onAllNodesWithText(title)[0].assertIsDisplayed()
        onNodeWithText("全部回复 24").assertIsDisplayed()
        onNodeWithText("回复主题…").assertIsDisplayed()
    }

    @Test
    fun rendersReadingColumnOnDesktop() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText(title)[0].assertIsDisplayed()
        onAllNodesWithText(opBody, substring = true)[0].assertIsDisplayed()
        onNodeWithText("只看楼主").assertIsDisplayed()
    }

    @Test
    fun composerExpandsOnTypingAndEnterInsertsNewline() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performTextInput("hello")
        waitForIdle()
        runOnIdle {
            assertEquals("hello", harness.state.composer.text)
            assertTrue(harness.state.composer.expanded)
        }

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performKeyInput { pressKey(Key.Enter) }
        onNodeWithContentDescription("回复内容").performTextInput("world")
        waitForIdle()
        runOnIdle { assertTrue(harness.state.composer.text.contains("\n")) }
        onNodeWithContentDescription("发送回复").assertIsEnabled()
    }

    @Test
    fun ctrlEnterRequestsSend() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performTextInput("hello")
        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Enter)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        runOnIdle { assertTrue(harness.state.composer.sending) }
    }

    @Test
    fun participantsActionOnlyShowsWhenTheSourceCanManageRecipients() = runComposeUiTest {
        var opened = 0
        val state = previewThreadState()
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ThreadPage(
                    state = state.copy(
                        header = state.header?.copy(privateMessage = true),
                    ),
                    onEvent = {},
                    onOpenParticipants = { opened += 1 },
                )
            }
        }
        waitForIdle()

        onNodeWithTag("pm-participants-button").assertIsDisplayed()
        onNodeWithTag("pm-participants-button").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aDeletedFloorKeepsItsPlaceAndOffersRecover() = runComposeUiTest {
        val deleted = previewThreadState().posts.first().copy(
            id = "p9",
            kind = PostKind.Reply,
            floor = 9,
            body = "gone",
            isDeleted = true,
            canRecover = true,
        )
        // A stateful host: the ⋯ menu only renders when the reducer records `menuPostId`.
        val harness = Harness()
        harness.state = previewThreadState().copy(posts = listOf(deleted))
        setContent { Host(harness, 1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag("thread-post-deleted-p9").assertExists()
        // The reading header has its own ⋯; the floor's is the last one.
        onAllNodesWithContentDescription("更多操作").onLast().performClick()
        waitForIdle()
        onNodeWithText("恢复").assertExists()
        onNodeWithText("编辑").assertDoesNotExist()
    }

    @Test
    fun suggestedTopicsRenderAsAFooterSectionAndOpenTheTopicTheyCarry() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val base = previewThreadState()
        val state = base.copy(
            hasNext = false,
            suggestedTopics = listOf(
                ThreadSuggestedTopic(topicId = "9001", title = "推荐 A", replyCount = 12),
                ThreadSuggestedTopic(topicId = "9002", title = "推荐 B"),
            ),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ThreadPage(
                    state = state,
                    onEvent = {},
                    onOpenTopic = { topicId -> opened += topicId },
                )
            }
        }
        waitForIdle()

        // The footer sits at the end of the stream, so the lazy list has to reach it first.
        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("thread-suggested-topics"))
        waitForIdle()
        onNodeWithText("相关话题").assertExists()
        onNodeWithTag("thread-suggested-9002").performClick()
        waitForIdle()
        assertEquals(listOf("9002"), opened)
    }

    @Test
    fun suggestedTopicsStayHiddenWhenTheHostCannotRouteThem() = runComposeUiTest {
        val base = previewThreadState()
        val state = base.copy(
            hasNext = false,
            suggestedTopics = listOf(ThreadSuggestedTopic(topicId = "9001", title = "推荐 A")),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ThreadPage(state = state, onEvent = {}, onOpenTopic = null)
            }
        }
        waitForIdle()

        onNodeWithTag("thread-suggested-topics").assertDoesNotExist()
    }

    @Test
    fun participantsActionIsAbsentForSourcesWithoutTheCapability() = runComposeUiTest {
        val state = previewThreadState()
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                ThreadPage(
                    state = state.copy(
                        header = state.header?.copy(privateMessage = true),
                    ),
                    onEvent = {},
                    onOpenParticipants = null,
                )
            }
        }
        waitForIdle()

        onNodeWithTag("pm-participants-button").assertDoesNotExist()
    }
}
