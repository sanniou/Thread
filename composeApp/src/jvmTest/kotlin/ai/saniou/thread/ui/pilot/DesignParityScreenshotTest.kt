package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** One screenshot per destination, for design review against the reference boards. */
@OptIn(ExperimentalTestApi::class)
class DesignParityScreenshotTest {

    @Test
    fun home() = shoot(ThreadDestination.Home, "design-home.png")

    @Test
    fun library() = shoot(ThreadDestination.Library, "design-library.png")

    @Test
    fun inbox() = shoot(ThreadDestination.Inbox, "design-inbox.png")

    @Test
    fun chat() = shoot(ThreadDestination.Chat, "design-chat.png")

    @Test
    fun settings() = shoot(ThreadDestination.Settings, "design-settings.png")

    @Test
    fun settingsGraphite() = shoot(ThreadDestination.Settings, "design-settings-graphite.png", ThreadThemeMode.Graphite)

    private fun shoot(
        destination: ThreadDestination,
        fileName: String,
        mode: ThreadThemeMode = ThreadThemeMode.Paper,
    ) = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                initialDestination = destination,
                mode = mode,
            )
        }
        waitForIdle()
        val image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage()
        writePng(image, fileName)
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) colors += pixels[x, y].toArgb()
        }
        assertTrue(colors.size > 1, "$name is a flat fill")
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(image.toAwtImage(), "png", File(directory, name))
    }
}
