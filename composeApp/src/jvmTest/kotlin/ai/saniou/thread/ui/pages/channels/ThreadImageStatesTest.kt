package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad
import ai.saniou.coreui.design.primitives.ThreadImageFailedTestTag
import ai.saniou.coreui.design.primitives.ThreadImageLoadingTestTag
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadImageRetryTestTag
import ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.v2.thread.PostMediaV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Image surfaces read the loader's own state: a failed request draws the broken body and
 * 重试 re-requests that exact URL, a slow one keeps the skeleton, and the viewer's alt text
 * is the source's `description` (`图片 N` only when the payload had none).
 *
 * The loader phase is pinned through `LocalThreadRemoteImageLoad` so the assertions are
 * deterministic and no test touches the network; production passes no probe and reads
 * Sketch's real `PainterState`.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadImageStatesTest {

    private fun media(count: Int): List<PostMediaV2> = (1..count).map { index ->
        PostMediaV2(
            id = "m$index",
            url = "https://h.test/image-$index.jpg",
            width = 1600,
            height = 900,
            description = "示例图片 $index",
        )
    }

    /** Pins one tile to [ThreadImagePhase.Failed]; every other tile reports [defaultPhase]. */
    private fun ComposeUiTest.content(
        media: List<PostMediaV2>,
        failedUrl: String? = null,
        defaultPhase: ThreadImagePhase = ThreadImagePhase.Loaded,
        retries: MutableList<String> = mutableListOf(),
        opener: ThreadImageOpener? = null,
    ) {
        val phases = mutableStateMapOf<String, ThreadImagePhase>()
        if (failedUrl != null) phases[failedUrl] = ThreadImagePhase.Failed
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides { url ->
                        ThreadRemoteImageLoad(phases[url] ?: defaultPhase) {
                            retries += url
                            phases[url] = ThreadImagePhase.Loading
                        }
                    },
                    LocalThreadImageOpener provides opener,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) { PostImages(media) }
                }
            }
        }
    }

    @Test
    fun aFailedTileShowsTheBrokenBodyAndRetryReissuesThatUrl() = runDesktopComposeUiTest(width = 720, height = 760) {
        val retries = mutableListOf<String>()
        var opened = 0
        content(
            media = media(2),
            failedUrl = "https://h.test/image-1.jpg",
            retries = retries,
            opener = ThreadImageOpener { _, _ -> opened += 1 },
        )
        waitForIdle()

        onAllNodesWithTag(ThreadImageFailedTestTag, useUnmergedTree = true).assertCountEquals(1)
        onAllNodesWithTag(ThreadImageLoadingTestTag, useUnmergedTree = true).assertCountEquals(0)

        onNodeWithTag(ThreadImageRetryTestTag, useUnmergedTree = true).performClick()
        waitForIdle()

        assertEquals(listOf("https://h.test/image-1.jpg"), retries)
        // Retrying the image must not fall through to the cell's own tap: no viewer.
        assertEquals(0, opened)
        // The retry really re-entered the loading phase; it did not paint a success.
        onAllNodesWithTag(ThreadImageFailedTestTag, useUnmergedTree = true).assertCountEquals(0)
        onAllNodesWithTag(ThreadImageLoadingTestTag, useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun tenImagesKeepNineTilesAndTheBadgeOnTheNinth() = runDesktopComposeUiTest(width = 720, height = 760) {
        var opened: Pair<List<ThreadImageItem>, Int>? = null
        content(
            media = media(10),
            defaultPhase = ThreadImagePhase.Loading,
            opener = ThreadImageOpener { items, index -> opened = items to index },
        )
        waitForIdle()

        onAllNodesWithTag(ThreadPostImageTileTag).assertCountEquals(9)
        onNodeWithText("+1").assertExists()
        // The badge belongs to the ninth cell, not to a tenth one that was dropped: the
        // tile is one merged click node, so its own text carries the count.
        onAllNodesWithTag(ThreadPostImageTileTag)[8].assert(hasText("+1"))

        // The badge cell is still the ninth image: the viewer pages the whole post.
        onAllNodesWithTag(ThreadPostImageTileTag)[8].performClick()
        waitForIdle()
        val (items, index) = opened ?: error("the +N tile did not open the viewer")
        assertEquals(8, index)
        assertEquals(10, items.size)
    }

    @Test
    fun theOpenerCarriesEveryDescriptionAndTheClickedIndex() = runDesktopComposeUiTest(width = 720, height = 760) {
        var opened: Pair<List<ThreadImageItem>, Int>? = null
        content(
            media = media(4),
            defaultPhase = ThreadImagePhase.Loading,
            opener = ThreadImageOpener { items, index -> opened = items to index },
        )
        waitForIdle()

        onAllNodesWithTag(ThreadPostImageTileTag)[2].performClick()
        waitForIdle()

        val (items, index) = opened ?: error("the tile did not open the viewer")
        assertEquals(2, index)
        assertEquals(
            listOf(
                ThreadImageItem("https://h.test/image-1.jpg", "示例图片 1"),
                ThreadImageItem("https://h.test/image-2.jpg", "示例图片 2"),
                ThreadImageItem("https://h.test/image-3.jpg", "示例图片 3"),
                ThreadImageItem("https://h.test/image-4.jpg", "示例图片 4"),
            ),
            items,
        )
    }

    @Test
    fun theViewerUsesTheDescriptionAndFallsBackToItsPosition() = runDesktopComposeUiTest(width = 1200, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides {
                        ThreadRemoteImageLoad(ThreadImagePhase.Loading) { }
                    },
                ) {
                    val state = remember {
                        ThreadImageViewerState().apply {
                            open(
                                items = listOf(
                                    ThreadImageItem("https://h.test/a.jpg", "楼主的截图"),
                                    ThreadImageItem("https://h.test/b.jpg", "  "),
                                ),
                                index = 0,
                            )
                        }
                    }
                    ThreadImageViewerHost(state)
                }
            }
        }
        waitForIdle()

        onNodeWithContentDescription("楼主的截图").assertExists()
        // Paging to the second entry: it has no usable description, so the real position
        // label is used instead of borrowing the first picture's alt text.
        onNodeWithContentDescription("下一张").performClick()
        waitForIdle()
        onNodeWithContentDescription("图片 2").assertExists()
    }

    @Test
    fun theViewerRetryKeepsTheChrome() = runDesktopComposeUiTest(width = 1200, height = 800) {
        val retries = mutableListOf<String>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides { url ->
                        ThreadRemoteImageLoad(ThreadImagePhase.Failed) { retries += url }
                    },
                ) {
                    val state = remember {
                        ThreadImageViewerState().apply {
                            open(
                                items = listOf(
                                    ThreadImageItem("https://h.test/a.jpg", "楼主的截图"),
                                    ThreadImageItem("https://h.test/b.jpg"),
                                ),
                                index = 0,
                            )
                        }
                    }
                    ThreadImageViewerHost(state)
                }
            }
        }
        waitForIdle()

        onNodeWithText("1 / 2").assertExists()
        onNodeWithTag(ThreadImageRetryTestTag).performClick()
        waitForIdle()

        assertEquals(listOf("https://h.test/a.jpg"), retries)
        // Chrome survives the failed image: the counter, close control and filmstrip stay.
        onNodeWithText("1 / 2").assertExists()
        onNodeWithContentDescription("关闭图片").assertExists()
        onNodeWithContentDescription("第 2 张图片").assertExists()
    }
}
