package ai.saniou.thread.feature

import ai.saniou.thread.feature.feed.FeedPage
import ai.saniou.thread.feature.feed.FeedSourceFailure
import ai.saniou.thread.feature.feed.FeedState
import ai.saniou.thread.feature.preview.PreviewFeedState
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import ai.saniou.thread.feature.thread.ThreadReaction
import ai.saniou.thread.feature.thread.ThreadPage
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Rasterizes both pages at desktop width and writes PNGs under
 * `build/reports/screenshots/`. Assertions are render-proof, not pixel
 * goldens: font/Skia versions differ across machines.
 */
@OptIn(ExperimentalTestApi::class)
class ScreenshotTest {

    @Composable
    private fun FeedHost(initial: FeedState = PreviewFeedState) {
        var state by remember(initial) { mutableStateOf(initial) }
        TestTheme(width = 1280.dp, height = 800.dp) {
            FeedPage(
                state = state,
                onEvent = { event -> state = ai.saniou.thread.feature.feed.FeedReducer.reduce(state, event).state },
            )
        }
    }

    @Composable
    private fun ThreadHost(initial: ThreadState = previewThreadState()) {
        var state by remember(initial) { mutableStateOf(initial) }
        TestTheme(width = 1280.dp, height = 800.dp) {
            ThreadPage(
                state = state,
                onEvent = { event ->
                    state = ai.saniou.thread.feature.thread.ThreadReducer.reduce(state, event).state
                },
            )
        }
    }

    @Test
    fun feedScreenshot() = runComposeUiTest {
        setContent { FeedHost() }
        waitForIdle()
        val image = onNodeWithTag("feature-thread-feed-page").captureToImage()
        writePng(image, "feed-desktop.png")
    }

    @Test
    fun feedPartialFailureScreenshot() = runComposeUiTest {
        setContent {
            FeedHost(
                PreviewFeedState.copy(
                    sourceFailures = listOf(
                        FeedSourceFailure("nmb", "NMBXD", "A岛超时，请稍后重试"),
                        FeedSourceFailure("tieba", "贴吧", "网络连接已断开"),
                    ),
                ),
            )
        }
        waitForIdle()
        val image = onNodeWithTag("feature-thread-feed-page").captureToImage()
        writePng(image, "feed-partial-failure.png")
    }

    @Test
    fun threadScreenshot() = runComposeUiTest {
        setContent { ThreadHost() }
        waitForIdle()
        val image = onNodeWithTag("thread-thread-page").captureToImage()
        writePng(image, "thread-desktop.png")
    }

    @Test
    fun threadPollScreenshot() = runComposeUiTest {
        val base = previewThreadState(PreviewDiscourseCapabilities)
        val state = base.copy(
            availableReactions = listOf("heart", "+1"),
            posts = base.posts.map { post ->
                when {
                    post.poll != null -> post.copy(reactions = listOf(ThreadReaction("heart", 2)))
                    else -> post
                }
            },
        )
        setContent { ThreadHost(state) }
        waitForIdle()
        // The poll sits under the OP body; scroll it into the captured frame.
        onNodeWithTag("thread-thread-stream").performScrollToNode(hasTestTag("poll-block"))
        waitForIdle()
        val image = onNodeWithTag("thread-thread-page").captureToImage()
        writePng(image, "thread-poll-desktop.png")
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        var opaque = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                colors += argb
                if (argb ushr 24 != 0) opaque++
            }
        }
        assertTrue(opaque > 0, "$name is fully transparent")
        assertTrue(colors.size > 1, "$name is a flat fill; the page did not render")

        val directory = File("build/reports/screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
