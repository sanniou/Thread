package ai.saniou.thread.feature

import ai.saniou.thread.feature.inbox.InboxPage
import ai.saniou.thread.feature.inbox.InboxReducer
import ai.saniou.thread.feature.library.LibraryPage
import ai.saniou.thread.feature.library.LibraryReducer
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
 * `build/reports/screenshots/`; assertions only check that the real page
 * produced a non-empty, multi-colour bitmap (no pixel goldens).
 */
@OptIn(ExperimentalTestApi::class)
class LibraryInboxScreenshotTest {

    @Composable
    private fun LibraryHost() {
        var state by remember { mutableStateOf(libraryPreviewState()) }
        TestTheme(width = 1280.dp, height = 800.dp) {
            LibraryPage(
                state = state,
                onEvent = { event -> state = LibraryReducer.reduce(state, event).state },
            )
        }
    }

    @Composable
    private fun InboxHost() {
        var state by remember { mutableStateOf(inboxPreviewState()) }
        TestTheme(width = 1280.dp, height = 800.dp) {
            InboxPage(
                state = state,
                onEvent = { event -> state = InboxReducer.reduce(state, event).state },
            )
        }
    }

    @Test
    fun libraryDesktopScreenshot() = runComposeUiTest {
        setContent { LibraryHost() }
        waitForIdle()
        val image = onNodeWithTag("thread-library-page").captureToImage()
        writePng(image, "library-desktop.png")
    }

    @Test
    fun inboxDesktopScreenshot() = runComposeUiTest {
        setContent { InboxHost() }
        waitForIdle()
        val image = onNodeWithTag("thread-inbox-page").captureToImage()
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

        val directory = File("build/reports/screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
