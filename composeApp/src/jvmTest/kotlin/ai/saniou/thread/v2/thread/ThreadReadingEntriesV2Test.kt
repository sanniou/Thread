package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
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
class ThreadReadingEntriesV2Test {

    private val topicLink = "https://example.test/t/1001"

    private fun floorPost(link: String = ""): ThreadPostV2 = ThreadPostV2(
        id = "r2",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        timeLabel = "2 小时前",
        body = "我投 42em 一票。",
        link = link,
    )

    @Test
    fun theTopicMenuOpensTheCanonicalUrl() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        setContent {
            V2TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeaderV2(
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

        assertEquals(listOf<ThreadEventV2>(OpenExternalUrl(topicLink)), events)
    }

    @Test
    fun theTopicMenuHidesTheEntryWhenNoLinkWasDelivered() = runComposeUiTest {
        val base = previewThreadState()
        val state = base.copy(header = base.header!!.copy(link = ""))
        setContent {
            V2TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeaderV2(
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
            V2TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeaderV2(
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
            V2TestTheme(width = 1_280.dp, height = 800.dp) {
                ThreadReadingHeaderV2(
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
        val events = mutableListOf<ThreadEventV2>()
        val permalink = "$topicLink#floor-2"
        val post = floorPost(link = permalink)
        var state by mutableStateOf(threadState(posts = listOf(post)))
        setContent {
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItemV2(
                    post = post,
                    state = state,
                    onEvent = { event ->
                        events += event
                        state = ThreadReducerV2.reduce(state, event).state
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
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadPostItemV2(
                    post = post,
                    state = state,
                    onEvent = { event -> state = ThreadReducerV2.reduce(state, event).state },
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
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadNestedSheetV2(
                    post = post,
                    sheet = ThreadNestedSheetV2(postId = post.id),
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
            V2TestTheme(width = 900.dp, height = 800.dp) {
                ThreadNestedSheetV2(
                    post = floorPost(),
                    sheet = ThreadNestedSheetV2(postId = "r2"),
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

    private class Harness(initial: ThreadStateV2 = previewThreadState()) {
        var state by mutableStateOf(initial)
        val events = mutableListOf<ThreadEventV2>()
        val onEvent: (ThreadEventV2) -> Unit = { event ->
            events += event
            state = ThreadReducerV2.reduce(state, event).state
        }
    }

    /** Only the summary port is real; the store's live channel honestly fails and is ignored. */
    private class SummaryDependencies(
        private val result: Result<ThreadSummaryV2> =
            Result.success(ThreadSummaryV2(text = "这是一段摘要")),
    ) : ThreadDependenciesV2 {
        override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> =
            Result.failure(UnsupportedOperationException("not used in this test"))

        override suspend fun cachedSummary(
            sourceId: String,
            topicId: String,
        ): Result<ThreadSummaryV2?> = Result.success(null)

        override suspend fun generateSummary(
            sourceId: String,
            topicId: String,
            regenerate: Boolean,
        ): Result<ThreadSummaryV2> = result
    }

    @Composable
    private fun PageHost(harness: Harness, dependencies: ThreadDependenciesV2? = null) {
        V2TestTheme(width = 1_280.dp, height = 900.dp) {
            ThreadPageV2(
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

        onNodeWithTag("v2-thread-page").performKeyInput {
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

        onNodeWithTag("v2-thread-page").performKeyInput {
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

        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.O) }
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

        onNodeWithTag("v2-thread-page").performKeyInput { pressKey(Key.O) }
        waitForIdle()

        runOnIdle {
            assertFalse(harness.events.any { it is OpenExternalUrl })
        }
    }
}
