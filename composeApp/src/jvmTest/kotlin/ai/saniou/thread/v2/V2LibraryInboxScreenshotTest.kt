package ai.saniou.thread.v2

import ai.saniou.thread.v2.inbox.InboxPageV2
import ai.saniou.thread.v2.inbox.InboxReducerV2
import ai.saniou.thread.v2.library.LibraryPageV2
import ai.saniou.thread.v2.library.LibraryReducerV2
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
 * Render proof for the two migrated destinations. PNGs land in
 * `build/reports/v2-screenshots/`; assertions only check that the real page
 * produced a non-empty, multi-colour bitmap (no pixel goldens).
 */
@OptIn(ExperimentalTestApi::class)
class V2LibraryInboxScreenshotTest {

    @Composable
    private fun LibraryHost() {
        var state by remember { mutableStateOf(libraryPreviewState()) }
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            LibraryPageV2(
                state = state,
                onEvent = { event -> state = LibraryReducerV2.reduce(state, event).state },
            )
        }
    }

    @Composable
    private fun InboxHost() {
        var state by remember { mutableStateOf(inboxPreviewState()) }
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            InboxPageV2(
                state = state,
                onEvent = { event -> state = InboxReducerV2.reduce(state, event).state },
            )
        }
    }

    @Test
    fun libraryDesktopScreenshot() = runComposeUiTest {
        setContent { LibraryHost() }
        waitForIdle()
        val image = onNodeWithTag("v2-library-page").captureToImage()
        writePng(image, "library-desktop.png")
    }

    @Test
    fun inboxDesktopScreenshot() = runComposeUiTest {
        setContent { InboxHost() }
        waitForIdle()
        val image = onNodeWithTag("v2-inbox-page").captureToImage()
        writePng(image, "inbox-desktop.png")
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
