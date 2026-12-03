package ai.saniou.thread.v2.article

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * Render proof for the article reader at desktop and phone width. PNGs land in
 * `build/reports/v2-screenshots/`; assertions only prove a non-empty,
 * multi-colour bitmap (no pixel goldens across Skia versions).
 */
@OptIn(ExperimentalTestApi::class)
class ArticleScreenshotTest {

    @Composable
    private fun Host(width: Int, height: Int) {
        var state by remember { mutableStateOf(testReadyArticleState()) }
        V2TestTheme(width = width.dp, height = height.dp) {
            ArticlePageV2(
                state = state,
                onEvent = { event -> state = ArticleReducerV2.reduce(state, event).state },
                onBack = {},
            )
        }
    }

    @Test
    fun articleDesktopScreenshot() = runComposeUiTest {
        setContent { Host(width = 1280, height = 800) }
        waitForIdle()
        val image = onNodeWithTag(ARTICLE_PAGE_TAG).captureToImage()
        writePng(image, "article-desktop.png")
    }

    @Test
    fun articlePhoneScreenshot() = runComposeUiTest {
        setContent { Host(width = 390, height = 844) }
        waitForIdle()
        val image = onNodeWithTag(ARTICLE_PAGE_TAG).captureToImage()
        writePng(image, "article-phone.png")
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
