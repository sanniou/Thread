package ai.saniou.thread.feature

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Golden-free screenshot smoke for Home at desktop and phone widths.
 *
 * Deliberately not a pixel comparison: fonts and Skia versions differ per
 * machine. The assertions prove the Compose/Skiko path produced a non-empty,
 * multi-colour bitmap for real Home content at both geometries.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchHomeScreenshotTest {

    @Test
    fun homeDesktopRasterizesContent() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { WorkbenchPreviewHost(width = 1280.dp, height = 800.dp) }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("继续阅读").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("workbench-home-compose").assertExists()

        val image = onRoot().captureToImage()
        assertRasterized(image, "desktop")
        writePng(image, "workbench-home-desktop.png")
    }

    @Test
    fun homePhoneRasterizesContent() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { WorkbenchPreviewHost(width = 390.dp, height = 844.dp) }
        waitForIdle()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("继续阅读").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("workbench-bottom-bar").assertExists()

        val image = onRoot().captureToImage()
        assertRasterized(image, "phone")
        writePng(image, "workbench-home-phone.png")
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val directory = File("build/reports/screenshots")
        directory.mkdirs()
        ImageIO.write(image.toAwtImage(), "png", File(directory, name))
    }

    private fun assertRasterized(image: ImageBitmap, label: String) {
        assertTrue(
            image.width > 0 && image.height > 0,
            "$label captureToImage returned an empty bitmap: ${image.width}x${image.height}",
        )
        val pixels = image.toPixelMap()
        assertTrue(
            pixels.width == image.width && pixels.height == image.height,
            "$label pixel map ${pixels.width}x${pixels.height} does not match bitmap",
        )
        val histogram = HashMap<Int, Int>(pixels.width * 2)
        var opaque = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                histogram[argb] = (histogram[argb] ?: 0) + 1
                if (argb ushr 24 != 0) opaque++
            }
        }
        assertTrue(opaque > 0, "$label capture is fully transparent")
        assertTrue(histogram.size > 1, "$label capture is a single flat colour")
        val background = histogram.maxByOrNull { it.value }!!.value
        assertTrue(
            pixels.width * pixels.height - background > 0,
            "$label capture has no content outside its background fill",
        )
    }
}
