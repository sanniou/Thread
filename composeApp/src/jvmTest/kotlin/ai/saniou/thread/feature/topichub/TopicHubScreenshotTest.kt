package ai.saniou.thread.feature.topichub

import ai.saniou.thread.feature.TopicHubScreen
import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** Render proof for the real topic-hub page at desktop and phone widths. */
@OptIn(ExperimentalTestApi::class)
class TopicHubScreenshotTest {

    @Test
    fun topicHubDesktopScreenshot() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies()
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                TopicHubScreen("tieba", "hub-1", "摄影", dependencies, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("秋季摄影").fetchSemanticsNodes().isNotEmpty()
        }
        writePng(onNodeWithTag("thread-topic-hub-page").captureToImage(), "topic-hub-desktop.png")
    }

    @Test
    fun topicHubPhoneScreenshot() = runComposeUiTest {
        val dependencies = FakeTopicHubDependencies()
        setContent {
            TestTheme(width = 390.dp, height = 844.dp) {
                TopicHubScreen("tieba", "hub-1", "摄影", dependencies, onBack = {})
            }
        }
        waitUntil(timeoutMillis = 5_000) {
            onAllNodesWithText("秋季摄影").fetchSemanticsNodes().isNotEmpty()
        }
        writePng(onNodeWithTag("thread-topic-hub-page").captureToImage(), "topic-hub-phone.png")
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
