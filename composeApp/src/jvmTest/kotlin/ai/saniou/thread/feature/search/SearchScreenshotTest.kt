package ai.saniou.thread.feature.search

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
 * Render proof for Search at the two required sizes. PNGs land in
 * `build/reports/screenshots/`; assertions only check that the real page
 * produced a non-empty, multi-colour bitmap (no pixel goldens).
 */
@OptIn(ExperimentalTestApi::class)
class SearchScreenshotTest {

    @Composable
    private fun Host(width: Int, height: Int) {
        TestTheme(width = width.dp, height = height.dp) {
            SearchPage(
                state = previewSearchState(),
                onEvent = {},
            )
        }
    }

    @Test
    fun searchDesktopScreenshot() = runComposeUiTest {
        setContent { Host(1280, 800) }
        waitForIdle()
        val image = onNodeWithTag("thread-search-page").captureToImage()
        writePng(image, "search-desktop.png")
    }

    @Test
    fun searchPhoneScreenshot() = runComposeUiTest {
        setContent { Host(390, 844) }
        waitForIdle()
        val image = onNodeWithTag("thread-search-page").captureToImage()
        writePng(image, "search-phone.png")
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
