package ai.saniou.thread.v2.compose

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Render smoke for the Compose surface at the two required sizes. PNGs land in
 * `build/reports/v2-screenshots/`; assertions check real content and a non-flat
 * bitmap, not pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class ComposePageV2SmokeTest {

    @Composable
    private fun Host(
        width: Int,
        height: Int,
        sourceId: String,
    ) {
        val dependencies = remember { FakeComposeDependencies() }
        V2TestTheme(width = width.dp, height = height.dp) {
            ComposeScreenV2(
                dependencies = dependencies,
                initialSourceId = sourceId,
                initialChannelId = "2",
            )
        }
    }

    @Test
    fun desktopComposeRendersTheRealFormAndScreenshots() = runComposeUiTest {
        setContent { Host(width = 1280, height = 800, sourceId = "discourse") }
        waitForIdle()

        onNodeWithTag("v2-compose-page").assertExists()
        onNodeWithText("Linux.do").assertExists()
        onNodeWithText("技术版").assertExists()
        // Discourse-style source: the title field is part of the form.
        onNodeWithText("标题").assertExists()
        onNodeWithText("发布").assertExists()

        onNodeWithTag("v2-compose-body-field").performTextInput("这是要发布的正文。")
        waitForIdle()
        onNodeWithText("9 / 20000").assertExists()

        writePng(onNodeWithTag("v2-compose-page").captureToImage(), "compose-desktop.png")
    }

    @Test
    fun phoneComposeHidesTheTitleForFloorSourcesAndScreenshots() = runComposeUiTest {
        setContent { Host(width = 390, height = 844, sourceId = "tieba") }
        waitForIdle()

        onNodeWithTag("v2-compose-page").assertExists()
        onNodeWithText("贴吧").assertExists()
        onNodeWithText("技术版").assertExists()
        // Tieba prepends an optional title into the body; the field must not exist.
        onNodeWithText("标题").assertDoesNotExist()
        onNodeWithText("发布").assertExists()

        onNodeWithTag("v2-compose-body-field").performTextInput("手机上写的一小段。")
        waitForIdle()

        writePng(onNodeWithTag("v2-compose-page").captureToImage(), "compose-phone.png")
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

        val directory = File("build/reports/v2-screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
