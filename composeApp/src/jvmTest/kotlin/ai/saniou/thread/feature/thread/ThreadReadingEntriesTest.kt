package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Escape hatches and the AI summary entry point.
 *
 * 在浏览器打开 must carry the URL the source delivered — the topic's canonical link or the
 * floor's own permalink — and must be absent when the payload has none. The summary entry is
 * advertised only where the source ships the connector; a failing port reports inside the
 * sheet instead of the entry promising something it cannot produce.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReadingEntriesTest {

    private val topicLink = "https://example.test/t/1001"

    private fun floorPost(link: String = ""): ThreadPost = ThreadPost(
        id = "r2",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        timeLabel = "2 小时前",
        body = "我投 42em 一票。",
        link = link,
    )

    @Test
    fun theTopicMenuOpensTheCanonicalUrl() = runComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        setContent {
            TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeader(
                    state = previewThreadState(),
                    onEvent = { events += it },
                    onBack = null,
                    onOpenParticipants = null,
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("更多操作").performClick()
        waitForIdle()
        onNodeWithText("在浏览器打开").performClick()
        waitForIdle()

        assertEquals(listOf<ThreadEvent>(OpenExternalUrl(topicLink)), events)
    }

    @Test
    fun theTopicMenuHidesTheEntryWhenNoLinkWasDelivered() = runComposeUiTest {
        val base = previewThreadState()
        val state = base.copy(header = base.header!!.copy(link = ""))
        setContent {
            TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeader(
                    state = state,
                    onEvent = {},
                    onBack = null,
                    onOpenParticipants = null,
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("更多操作").performClick()
        waitForIdle()
        onNodeWithText("在浏览器打开").assertDoesNotExist()
    }

    @Test
    fun theSummaryEntryOnlyAppearsWhereTheSourceShipsTheConnector() = runComposeUiTest {
        var opened = 0
        val tieba = previewThreadState()
        setContent {
            TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeader(
                    state = tieba,
                    onEvent = {},
                    onBack = null,
                    onOpenParticipants = null,
                    onOpenSummary = { opened += 1 },
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("更多操作").performClick()
        waitForIdle()
        onNodeWithText("AI 摘要").assertDoesNotExist()
        assertEquals(0, opened)
    }

    @Test
    fun theSummaryEntryOpensTheSheetOnADiscourseSource() = runComposeUiTest {
        var opened = 0
        setContent {
            TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeader(
                    state = previewThreadState(capabilities = PreviewDiscourseCapabilities),
                    onEvent = {},
                    onBack = null,
                    onOpenParticipants = null,
                    onOpenSummary = { opened += 1 },
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("更多操作").performClick()
        waitForIdle()
        onNodeWithText("AI 摘要").performClick()
        waitForIdle()

        assertEquals(1, opened)
    }

    @Test
    fun theFloorMenuOffersItsOwnPermalink() = runComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        val permalink = "$topicLink#floor-2"
        val post = floorPost(link = permalink)
        var state by mutableStateOf(threadState(posts = listOf(post)))
        setContent {
            TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItem(
                    post = post,
                    state = state,
                    onEvent = { event ->
                        events += event
                        state = ThreadReducer.reduce(state, event).state
                    },
                )
            }
        }
        waitForIdle()

        onAllNodesWithContentDescription("更多操作")[0].performClick()
        waitForIdle()
        onNodeWithText("在浏览器打开").performClick()
        waitForIdle()

        assertEquals(
            listOf(permalink),
            events.filterIsInstance<OpenExternalUrl>().map { it.url },
        )
    }

    @Test
    fun aFloorWithoutAPermalinkHasNoBrowserEntry() = runComposeUiTest {
        val post = floorPost(link = "")
        var state by mutableStateOf(threadState(posts = listOf(post)))
        setContent {
            TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItem(
                    post = post,
                    state = state,
                    onEvent = { event -> state = ThreadReducer.reduce(state, event).state },
                )
            }
        }
        waitForIdle()

        onAllNodesWithContentDescription("更多操作")[0].performClick()
        waitForIdle()
        onNodeWithText("在浏览器打开").assertDoesNotExist()
    }

    @Test
    fun theNestedSheetOpensTheFloorInTheBrowser() = runComposeUiTest {
        var opened = 0
        val post = floorPost(link = "$topicLink#floor-2")
        setContent {
            TestTheme(width = 900.dp, height = 800.dp) {
                ThreadNestedSheet(
                    post = post,
                    sheet = ThreadNestedSheet(postId = post.id),
                    replies = emptyList(),
                    loading = false,
                    error = null,
                    canCompose = false,
                    onDismiss = {},
                    onReplyTo = {},
                    onClearTarget = {},
                    onLoadMore = {},
                    onDraftChanged = {},
                    onSend = {},
                    onOpenExternal = { opened += 1 },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(NESTED_OPEN_EXTERNAL_TAG).assertIsDisplayed()
        onNodeWithTag(NESTED_OPEN_EXTERNAL_TAG).performClick()
        waitForIdle()
        assertEquals(1, opened)
    }

    @Test
    fun theNestedSheetHidesTheEntryWithoutALink() = runComposeUiTest {
        setContent {
            TestTheme(width = 900.dp, height = 800.dp) {
                ThreadNestedSheet(
                    post = floorPost(),
                    sheet = ThreadNestedSheet(postId = "r2"),
                    replies = emptyList(),
                    loading = false,
                    error = null,
                    canCompose = false,
                    onDismiss = {},
                    onReplyTo = {},
                    onClearTarget = {},
                    onLoadMore = {},
                    onDraftChanged = {},
                    onSend = {},
                )
            }
        }
        waitForIdle()

        onNodeWithTag(NESTED_OPEN_EXTERNAL_TAG).assertDoesNotExist()
    }

    // --- chords through the page -------------------------------------------------------------

    private class Harness(initial: ThreadState = previewThreadState()) {
        var state by mutableStateOf(initial)
        val events = mutableListOf<ThreadEvent>()
        val onEvent: (ThreadEvent) -> Unit = { event ->
            events += event
            state = ThreadReducer.reduce(state, event).state
        }
    }

    /** Only the summary port is real; the store's live channel honestly fails and is ignored. */
    private class SummaryDependencies(
        private val result: Result<ThreadSummary> =
            Result.success(ThreadSummary(text = "这是一段摘要")),
    ) : ThreadDependencies {
        override suspend fun loadThread(request: ThreadRequest): Result<ThreadPageData> =
            Result.failure(UnsupportedOperationException("not used in this test"))

        override suspend fun cachedSummary(
            sourceId: String,
            topicId: String,
        ): Result<ThreadSummary?> = Result.success(null)

        override suspend fun generateSummary(
            sourceId: String,
            topicId: String,
            regenerate: Boolean,
        ): Result<ThreadSummary> = result
    }

    @Composable
    private fun PageHost(harness: Harness, dependencies: ThreadDependencies? = null) {
        TestTheme(width = 1_280.dp, height = 900.dp) {
            ThreadPage(
                state = harness.state,
                onEvent = harness.onEvent,
                dependencies = dependencies,
            )
        }
    }

    @Test
    fun ctrlLOpensTheSummarySheetWhereTheConnectorExists() = runComposeUiTest {
        val harness = Harness(previewThreadState(capabilities = PreviewDiscourseCapabilities))
        val dependencies = SummaryDependencies()
        setContent { PageHost(harness, dependencies) }
        waitForIdle()

        onNodeWithTag("thread-thread-page").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.L)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        onNodeWithTag(SUMMARY_SHEET_TAG).assertExists()
        onNodeWithText("这是一段摘要").assertExists()
    }

    @Test
    fun ctrlLStaysInertWithoutTheSummaryConnector() = runComposeUiTest {
        val harness = Harness(previewThreadState())
        val dependencies = SummaryDependencies()
        setContent { PageHost(harness, dependencies) }
        waitForIdle()

        onNodeWithTag("thread-thread-page").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.L)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        onNodeWithTag(SUMMARY_SHEET_TAG).assertDoesNotExist()
    }

    @Test
    fun oOpensTheTopicUrl() = runComposeUiTest {
        val harness = Harness()
        setContent { PageHost(harness) }
        waitForIdle()

        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.O) }
        waitForIdle()

        runOnIdle {
            assertTrue(harness.events.contains(OpenExternalUrl(topicLink)), "events: ${harness.events}")
        }
    }

    @Test
    fun oIsInertWhenTheTopicHasNoLink() = runComposeUiTest {
        val base = previewThreadState()
        val harness = Harness(base.copy(header = base.header!!.copy(link = "")))
        setContent { PageHost(harness) }
        waitForIdle()

        onNodeWithTag("thread-thread-page").performKeyInput { pressKey(Key.O) }
        waitForIdle()

        runOnIdle {
            assertFalse(harness.events.any { it is OpenExternalUrl })
        }
    }
}
