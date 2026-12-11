package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.primitives.ThreadToastHostState
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadPageData
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.ui.pilot.WorkspaceThreadDependencies
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reader interactions around the floor rail and the body.
 *
 * The page counter is the reader's one jump affordance on a paged source; the body hold is
 * the one copy gesture. Both are asserted through real input events, because a tag existing
 * is not proof that the gesture reaches the reducer.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReaderInteractionsTest {

    private fun capabilities() = SourceCapabilities(supportsReplies = true, hasPageJump = true)

    private fun page(
        body: String = "第一段 **粗体** 和 [链接](https://example.test/x)",
        jump: Boolean = false,
    ) = ThreadPageData(
        header = ThreadHeader(
            topicId = "t1",
            sourceId = "nmb",
            sourceName = "A岛",
            accent = ThreadSource.Nmbxd,
            channelId = "c1",
            channelName = "综合版",
            title = "真实主题标题",
            authorName = "阿岛",
            replyCount = 1,
        ),
        capabilities = capabilities(),
        posts = listOf(
            ThreadPost(
                id = "op-t1",
                topicId = "t1",
                kind = PostKind.Original,
                floor = 1,
                authorName = "阿岛",
                body = "楼主正文。",
                postLabel = "No.1",
            ),
            ThreadPost(
                id = "r1",
                topicId = "t1",
                kind = PostKind.Reply,
                floor = 2,
                authorName = "岛友",
                timeLabel = "1 小时前",
                body = body,
                postLabel = "No.2",
            ),
        ),
        totalItems = 2,
        pageIndex = if (jump) 3 else null,
        totalPages = if (jump) 52 else null,
        jumpCapability = if (jump) {
            JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT)
        } else {
            null
        },
    )

    @Test
    fun thePageCounterOpensTheExistingPageJumpDialog() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = WorkspaceThreadDependencies(page = { Result.success(page(jump = true)) })
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.FloorCounter).assertTextContains("3/52")
            onNodeWithTag(ThreadChannelsTestTags.FloorCounter).performClick()
            waitForIdle()

            onNodeWithText("跳转页码").assertExists()
        }

    @Test
    fun anOutOfRangePageStaysInlineAndDoesNotRequestAPage() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = WorkspaceThreadDependencies(page = { Result.success(page(jump = true)) })
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()
            val requestsBefore = threads.requests.size

            onNodeWithTag(ThreadChannelsTestTags.FloorCounter).performClick()
            waitForIdle()
            onNode(hasSetTextAction() and hasText("3")).performTextReplacement("99")
            onNodeWithText("跳转").performClick()
            waitForIdle()

            onNodeWithText("页码超出范围（共 52 页）").assertExists()
            assertEquals(requestsBefore, threads.requests.size)
            assertTrue(threads.requests.none { it.jump != null })
        }

    private fun longPage(
        startFloor: Int,
        count: Int,
        next: PageToken?,
        pageIndex: Int,
        totalPages: Int = 2,
    ) = ThreadPageData(
        header = ThreadHeader(
            topicId = "t1",
            sourceId = "nmb",
            sourceName = "A岛",
            accent = ThreadSource.Nmbxd,
            channelId = "c1",
            channelName = "综合版",
            title = "真实主题标题",
            replyCount = 80,
        ),
        capabilities = capabilities(),
        posts = (0 until count).map { offset ->
            val floor = startFloor + offset
            ThreadPost(
                id = "r$floor",
                topicId = "t1",
                kind = PostKind.Reply,
                floor = floor.toLong(),
                authorName = "岛友",
                body = "第 $floor 楼正文。",
                postLabel = "No.$floor",
            )
        },
        nextToken = next,
        totalItems = 80,
        totalPages = totalPages,
        pageIndex = pageIndex,
        hasNext = next != null,
    )

    @Test
    fun scrollingNearTheEndLoadsTheNextPageOnlyOnce() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val first = longPage(startFloor = 2, count = 60, next = PageToken("2"), pageIndex = 1)
            val second = longPage(startFloor = 62, count = 20, next = null, pageIndex = 2)
            val threads = WorkspaceThreadDependencies(
                page = { request ->
                    Result.success(if (request.token == null) first else second)
                },
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()
            assertEquals(1, threads.requests.size)

            onNodeWithTag(ThreadChannelsTestTags.ReaderFloors).performScrollToIndex(61)
            waitUntil(timeoutMillis = 5_000) { threads.requests.size >= 2 }
            waitForIdle()
            assertEquals(2, threads.requests.size)
            assertEquals("2", threads.requests[1].token?.value)

            // The next page is the end: scrolling its footer must not request page 3.
            onNodeWithTag(ThreadChannelsTestTags.ReaderFloors).performScrollToIndex(81)
            waitForIdle()
            assertEquals(2, threads.requests.size)
        }

    @Test
    fun aJumpedPageKeepsPreviousInTheJumpDialogNotTheBottomFooter() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val third = longPage(2, 60, PageToken("4"), pageIndex = 3, totalPages = 4).copy(
                hasPrevious = true,
                previousToken = PageToken("2"),
                jumpCapability = JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT),
            )
            val second = longPage(62, 20, null, pageIndex = 2, totalPages = 4)
            val threads = WorkspaceThreadDependencies(
                page = { request ->
                    Result.success(if (request.token == null) third else second)
                },
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()

            // Previous is a page-counter action: open the jump sheet from 3/4.
            onNodeWithTag(ThreadChannelsTestTags.FloorCounter).performClick()
            waitForIdle()
            onNodeWithText("上一页").assertExists()
            onNodeWithText("上一页").performClick()
            waitUntil(timeoutMillis = 5_000) { threads.requests.size >= 2 }
            waitForIdle()

            assertEquals("2", threads.requests.last().token?.value)
            // The sheet closed and the bottom still has no previous action.
            onNodeWithText("上一页").assertDoesNotExist()
        }

    @Test
    fun theEndFooterHasNoPreviousAction() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val last = page(jump = true).copy(
                hasNext = false,
                nextToken = null,
                hasPrevious = true,
                previousToken = PageToken("2"),
            )
            val threads = WorkspaceThreadDependencies(page = { Result.success(last) })
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()

            onNodeWithText("已经到底了").assertExists()
            onNodeWithText("上一页").assertDoesNotExist()
        }

    @Test
    fun scrollingAJumpedPageThreeLoadsPageFourNotPageTwo() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val third = longPage(2, 60, PageToken("4"), pageIndex = 3, totalPages = 4).copy(
                hasPrevious = true,
                previousToken = PageToken("2"),
                jumpCapability = JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT),
            )
            val fourth = longPage(62, 20, null, pageIndex = 4, totalPages = 4).copy(
                hasPrevious = true,
                previousToken = PageToken("3"),
            )
            val threads = WorkspaceThreadDependencies(
                page = { request ->
                    Result.success(if (request.token == null) third else fourth)
                },
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.ReaderFloors).performScrollToIndex(61)
            waitUntil(timeoutMillis = 5_000) { threads.requests.size >= 2 }
            waitForIdle()

            assertEquals("4", threads.requests.last().token?.value)
            assertTrue(threads.requests.none { it.token?.value == "2" })
        }

    @Test
    fun aDesktopBodyHoldCopiesThePlainTextAndSaysCopied() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = WorkspaceThreadDependencies(page = { Result.success(page()) })
            val toast = ThreadToastHostState()
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                        toastHost = toast,
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(threadPostBodyTag("r1")).performMouseInput { longClick() }
            waitForIdle()

            assertEquals(listOf("第一段 粗体 和 链接"), threads.copied)
            assertEquals("已复制", toast.toasts.single().message)

            // Touch has no secondary button, so the same hold must reach the same copy path.
            threads.copied.clear()
            onNodeWithTag(threadPostBodyTag("r1")).performTouchInput { longClick() }
            waitForIdle()
            assertEquals(listOf("第一段 粗体 和 链接"), threads.copied)
        }

    @Test
    fun aTouchHoldOnALinkDoesNotCopyTheFloor() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val threads = WorkspaceThreadDependencies(
                page = { Result.success(page(body = "[链接](https://example.test/x)")) },
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadReaderHost(
                        topicId = "t1",
                        sourceId = "nmb",
                        sourceName = "A岛",
                        accent = ThreadSource.Nmbxd,
                        capabilities = capabilities(),
                        channelName = "综合版",
                        dependencies = threads,
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(threadPostBodyTag("r1")).performTouchInput { longClick(centerLeft) }
            waitForIdle()

            assertTrue(threads.copied.isEmpty(), "a link owns its own hold")
        }
}
