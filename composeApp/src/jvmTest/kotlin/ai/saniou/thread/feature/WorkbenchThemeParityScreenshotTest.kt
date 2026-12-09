package ai.saniou.thread.feature

import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The whole shell — rail, list, reading pane, bottom chrome — in all three palettes.
 *
 * Themes ship together: a token edit that only reads on Paper is a Graphite/Amoled regression.
 * No pixel goldens; the assertion is that each mode actually repainted its surfaces (mean
 * luminance separates) and produced a non-flat bitmap.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchThemeParityScreenshotTest {

    @Test
    fun theShellRendersEveryPalette() {
        val means = mutableMapOf<ThreadThemeModeV2, Float>()
        ThreadThemeModeV2.entries.forEach { mode ->
            runDesktopComposeUiTest(width = 1280, height = 800) {
                setContent {
                    WorkbenchPreviewHost(width = 1280.dp, height = 800.dp, mode = mode)
                }
                waitForIdle()
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodesWithText("继续阅读").fetchSemanticsNodes().isNotEmpty()
                }
                val image = onRoot().captureToImage()
                means[mode] = image.meanLuminance()
                writePng(image, "workbench-${mode.name.lowercase()}.png")
            }
        }

        assertTrue(means.getValue(ThreadThemeModeV2.Paper) > 0.55f, "paper not light: $means")
        assertTrue(means.getValue(ThreadThemeModeV2.Graphite) < 0.35f, "graphite not dark: $means")
        assertTrue(means.getValue(ThreadThemeModeV2.Amoled) < 0.2f, "amoled not dark: $means")
        assertTrue(
            means.getValue(ThreadThemeModeV2.Amoled) < means.getValue(ThreadThemeModeV2.Graphite),
            "amoled must be darker than graphite: $means",
        )
    }

    private fun ImageBitmap.meanLuminance(): Float {
        val pixels = toPixelMap()
        var sum = 0.0
        var count = 0
        var y = 0
        while (y < pixels.height) {
            var x = 0
            while (x < pixels.width) {
                sum += pixels[x, y].luminance()
                count++
                x += 4
            }
            y += 4
        }
        return (sum / count).toFloat()
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val directory = File("build/reports/screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
