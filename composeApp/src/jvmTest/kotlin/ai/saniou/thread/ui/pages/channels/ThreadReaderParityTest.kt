package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import ai.saniou.thread.feature.thread.PostMedia
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reader parity of the m30298 board: wide drops the duplicate toolbar, the title meta pairs
 * real counts with a ⋯ menu, floors keep `#N` in their own gutter, reply lives in the dock,
 * and the image grid follows the board's 2×1 / 3×1 / 2×2 / 3-column shapes.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReaderParityTest {

    private fun ComposeUiTest.showReader(
        state: ThreadState = previewThreadState(),
        onBack: (() -> Unit)? = null,
        onEvent: (ThreadEvent) -> Unit = {},
    ) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadReaderPane(state = state, onEvent = onEvent, onBack = onBack)
            }
        }
        waitForIdle()
    }

    @Test
    fun theNmbPageCounterFitsItsSlotAndKeepsTheFullWording() =
        runDesktopComposeUiTest(width = 1200, height = 900) {
            val capabilities = SourceCapabilities(
                commentPageSize = 19,
                supportsPagination = true,
                hasPageJump = true,
            )
            showReader(
                state = previewThreadState(capabilities = capabilities).copy(
                    pageIndex = 3,
                    totalPages = 52,
                ),
            )

            onNodeWithText("3/52").assertExists()
            val counter = onNodeWithTag(ThreadChannelsTestTags.FloorCounter).fetchSemanticsNode()
            assertEquals(
                listOf("第 3 页，共 52 页"),
                counter.config[SemanticsProperties.ContentDescription],
            )
            val layouts = mutableListOf<TextLayoutResult>()
            counter.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertTrue(layouts.isNotEmpty(), "the counter exposes its text layout")
            val text = layouts.first()
            // 64dp column - 12dp end padding - 2 x 8dp pill padding = 36dp of text.
            val textSlot = with(density) { 36.dp.toPx() }
            assertTrue(
                text.size.width <= textSlot,
                "the compact counter (${text.size.width}px) must fit its ${textSlot}px slot",
            )
            assertEquals(1, text.lineCount, "the counter stays on one line")
            assertTrue(
                counter.size.width <= with(density) { 52.dp.toPx() },
                "the pill must stay inside the rail column (${counter.size.width}px)",
            )
        }

    @Test
    fun wideReaderDropsTheToolbarAndPrintsTheTitleOnce() =
        runDesktopComposeUiTest(width = 1200, height = 900) {
            showReader()
            onAllNodesWithText("Thread 2.0 的阅读列应该多宽？").assertCountEquals(1)
            onNodeWithContentDescription("刷新主题").assertDoesNotExist()
            onNodeWithContentDescription("返回主题列表").assertDoesNotExist()
            onNodeWithTag(ThreadTitleMenuTag).assertExists()
            onNodeWithContentDescription("回复 24").assertExists()
            onNodeWithContentDescription("浏览 3200").assertExists()
        }

    @Test
    fun compactReaderKeepsOnlyTheBackBar() = runDesktopComposeUiTest(width = 1000, height = 800) {
        showReader(onBack = {})
        onNodeWithContentDescription("返回主题列表").assertExists()
        onAllNodesWithText("Thread 2.0 的阅读列应该多宽？").assertCountEquals(2)
    }

    @Test
    fun theTitleMenuCarriesOnlyJumpReportAndBookmark() =
        runDesktopComposeUiTest(width = 1200, height = 900) {
            val base = previewThreadState(
                capabilities = PreviewTiebaCapabilities.copy(supportsBookmarks = true),
            )
            val state = base.copy(
                posts = base.posts.mapIndexed { index, post ->
                    if (index == 0) post.copy(canReport = true) else post
                },
            )
            val events = mutableListOf<ThreadEvent>()
            showReader(state = state, onEvent = { events += it })

            onNodeWithTag(ThreadTitleMenuTag).performClick()
            waitForIdle()
            onNodeWithText("跳转楼层").assertExists()
            onNodeWithText("举报主题").assertExists()
            onNodeWithText("取消收藏").assertExists()

            onNodeWithText("取消收藏").performClick()
            waitForIdle()
            assertEquals(ThreadEvent.ToggleSaved("op-1001"), events.last())
        }

    @Test
    fun anImageLessTopicDrawsNoCoverBand() =
        runDesktopComposeUiTest(width = 1200, height = 900) {
            showReader()
            onNodeWithTag(ThreadReaderCoverTag).assertDoesNotExist()
        }

    @Test
    fun theTopicsOwnCoverDrawsAboveTheTitle() =
        runDesktopComposeUiTest(width = 1200, height = 900) {
            val base = previewThreadState()
            val state = base.copy(
                header = base.header?.copy(coverUrl = "https://example.test/cover.jpg"),
            )
            showReader(state = state)
            onNodeWithTag(ThreadReaderCoverTag).assertExists()
            val cover = onNodeWithTag(ThreadReaderCoverTag).getUnclippedBoundsInRoot()
            // The title block sits below the band, so the copy never rides on the photo.
            val title = onAllNodesWithText("Thread 2.0 的阅读列应该多宽？")[0]
                .getUnclippedBoundsInRoot()
            assertTrue(cover.bottom <= title.top, "the cover is not above the title")
        }

    @Test
    fun floorsKeepTheirNumberInAGutterAndOfferTheReplyGlyph() =
        runDesktopComposeUiTest(width = 1200, height = 900) {
            val base = previewThreadState()
            val state = base.copy(
                posts = base.posts.take(2).map { post ->
                    post.copy(images = emptyList(), poll = null, quote = null, media = emptyList())
                },
            )
            showReader(state = state)
            onAllNodesWithText("#1").assertCountEquals(1)
            onAllNodesWithText("#2").assertCountEquals(1)
            onNodeWithContentDescription("回复第 1 楼").assertExists()
            onNodeWithContentDescription("第 1 楼更多操作").assertExists()
        }

    @Test
    fun twoImagesTileTwoByOne() = verifyGrid(size = 2, columns = 2)

    @Test
    fun threeImagesTileThreeByOne() = verifyGrid(size = 3, columns = 3)

    @Test
    fun fourImagesTileTwoByTwo() = verifyGrid(size = 4, columns = 2)

    @Test
    fun sixImagesFillTheThreeColumnGrid() = verifyGrid(size = 6, columns = 3)

    private fun verifyGrid(size: Int, columns: Int) = runDesktopComposeUiTest(width = 720, height = 760) {
        val media = (1..size).map { index ->
            PostMedia(
                id = "m$index",
                url = "https://example.com/image-$index.jpg",
                width = 1600,
                height = 900,
                description = "示例图片 $index",
            )
        }
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper) {
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides { _ ->
                        ThreadRemoteImageLoad(ThreadImagePhase.Loading) { }
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.surface)
                            .padding(24.dp)
                            .testTag("grid-$size"),
                    ) {
                        PostImages(media)
                    }
                }
            }
        }
        waitForIdle()

        val tiles = onAllNodesWithTag(ThreadPostImageTileTag)
        tiles.assertCountEquals(size)
        val first = tiles[0].getUnclippedBoundsInRoot()
        val second = tiles[1].getUnclippedBoundsInRoot()
        // Same row: the second tile shares the first one's top edge.
        assertTrue(abs((second.top - first.top).value) < 1f, "tiles 1–2 are not on one row")
        if (size > columns) {
            val nextRow = tiles[columns].getUnclippedBoundsInRoot()
            assertTrue(nextRow.top > first.top, "tile ${columns + 1} did not wrap")
            assertTrue(
                abs((nextRow.left - first.left).value) < 1f,
                "the second row did not start at the first column",
            )
        }
        if (size == 4) {
            val fourth = tiles[3].getUnclippedBoundsInRoot()
            assertTrue(fourth.left > first.left, "four images did not use two columns")
        }
    }
}
