package ai.saniou.thread.feature.reader

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Render proof for the Reader surface. PNGs land in
 * `build/reports/screenshots/`; assertions only check that the real page
 * produced a non-empty, multi-colour bitmap (no pixel goldens).
 */
@OptIn(ExperimentalTestApi::class)
class ReaderPageScreenshotTest {

    @Composable
    private fun Host(width: Int, height: Int) {
        TestTheme(width = width.dp, height = height.dp) {
            ReaderPage(
                state = readerPreviewState(),
                onEvent = {},
                onBack = {},
            )
        }
    }

    @Test
    fun readerDesktopScreenshot() = runComposeUiTest {
        setContent { Host(width = 1280, height = 800) }
        waitForIdle()
        writePng(onNodeWithTag("thread-reader-page").captureToImage(), "reader-desktop.png")
    }

    @Test
    fun readerPhoneScreenshot() = runComposeUiTest {
        setContent { Host(width = 390, height = 844) }
        waitForIdle()
        writePng(onNodeWithTag("thread-reader-page").captureToImage(), "reader-phone.png")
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
