package ai.saniou.thread.feature.channels

import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.feature.ChannelScreen
import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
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
 * The same page rendered in all three palettes.
 *
 * Themes ship together (m27842): a token edit that only looks right on Paper is a regression
 * on Graphite/Amoled, and a screenshot is the cheapest proof that the whole surface — not just
 * the background — followed the mode. No pixel goldens; the assertions are "it rendered" and
 * "dark modes are actually darker".
 */
@OptIn(ExperimentalTestApi::class)
class ThemeParityScreenshotTest {

    @Composable
    private fun Host(mode: ThreadThemeModeV2) {
        val dependencies = remember { FakeChannelDependencies() }
        TestTheme(width = 1280.dp, height = 800.dp, mode = mode) {
            ChannelScreen(dependencies = dependencies, sourceId = "nmb")
        }
    }

    @Test
    fun channelsRenderInEveryPalette() = runComposeUiTest {
        val luminance = mutableMapOf<ThreadThemeModeV2, Float>()
        ThreadThemeModeV2.entries.forEach { mode ->
            setContent { Host(mode) }
            waitForIdle()
            val image = onNodeWithTag("feature-thread-channels-page").captureToImage()
            luminance[mode] = image.meanLuminance()
            writePng(image, "channels-${mode.name.lowercase()}.png")
        }

        // Amoled is pure black; Graphite is a dark grey; Paper is light. If a surface stops
        // reading its mode the three means collapse toward each other.
        assertTrue(luminance.getValue(ThreadThemeModeV2.Amoled) < 0.12f, "amoled not dark: $luminance")
        assertTrue(luminance.getValue(ThreadThemeModeV2.Graphite) < 0.35f, "graphite not dark: $luminance")
        assertTrue(luminance.getValue(ThreadThemeModeV2.Paper) > 0.6f, "paper not light: $luminance")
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
