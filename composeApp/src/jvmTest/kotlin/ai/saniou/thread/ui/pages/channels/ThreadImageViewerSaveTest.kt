package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.coreui.platform.LocalMediaFileService
import ai.saniou.coreui.platform.MediaFileService
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The viewer's 保存 key is a real action: it calls the platform port, reports the path it
 * really got, and never claims success when nothing was written.
 *
 * The image loader is pinned through `LocalThreadRemoteImageLoad`, so no test touches the
 * network and the assertions are about the save path only.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadImageViewerSaveTest {

    /** Records what it was asked to save and answers with a scripted outcome. */
    private class FakeMediaFileService(
        private val canSave: Boolean = true,
        private val outcome: (String, String) -> Result<String>,
    ) : MediaFileService {
        val saved = mutableListOf<Pair<String, String>>()

        override fun canSaveImage(): Boolean = canSave

        override suspend fun saveImage(url: String, suggestedFileName: String): Result<String> {
            saved += url to suggestedFileName
            return outcome(url, suggestedFileName)
        }

        override fun canCopyImage(): Boolean = false
    }

    private val items = listOf(
        ThreadImageItem(url = "https://h.test/photos/one.jpg", description = "第一张"),
        ThreadImageItem(url = "https://h.test/photos/two.jpg", description = "第二张"),
    )

    /** Records the clipboard write the viewer's copy fallback performs. */
    private class FakeClipboardManager : ClipboardManager {
        var text: String? = null

        override fun getText(): AnnotatedString? = text?.let(::AnnotatedString)

        override fun setText(annotatedString: AnnotatedString) {
            text = annotatedString.text
        }

        override fun hasText(): Boolean = text != null
    }

    /** The viewer over a fake port; the loader is pinned so nothing touches the network. */
    @Composable
    private fun Host(
        service: MediaFileService?,
        onShare: ((String) -> Unit)? = null,
        clipboard: ClipboardManager = FakeClipboardManager(),
    ) {
        val state = remember {
            // Qualified: inside `apply` a bare `items` is the state's own (empty) list.
            ThreadImageViewerState().apply { open(this@ThreadImageViewerSaveTest.items, 0) }
        }
        CompositionLocalProvider(
            LocalMediaFileService provides service,
            LocalClipboardManager provides clipboard,
            LocalThreadRemoteImageLoad provides { _ ->
                ThreadRemoteImageLoad(ThreadImagePhase.Loaded) {}
            },
        ) {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ThreadImageViewerHost(state = state, onShare = onShare)
                }
            }
        }
    }

    @Test
    fun shareWithAPlatformSheetReportsThatTheSheetOpened() = runDesktopComposeUiTest(width = 1200, height = 800) {
        var shared: String? = null
        val clipboard = FakeClipboardManager()
        setContent {
            Host(service = null, onShare = { url -> shared = url }, clipboard = clipboard)
        }
        waitForIdle()

        onNodeWithContentDescription("分享图片").performClick()
        waitForIdle()

        assertEquals("https://h.test/photos/one.jpg", shared)
        onNodeWithText("已打开分享").assertExists()
        assertNull(clipboard.text)
    }

    @Test
    fun shareWithoutAPlatformSheetCopiesTheUrlAndSaysSo() = runDesktopComposeUiTest(width = 1200, height = 800) {
        val clipboard = FakeClipboardManager()
        setContent { Host(service = null, clipboard = clipboard) }
        waitForIdle()

        onNodeWithContentDescription("分享图片").performClick()
        waitForIdle()

        assertEquals("https://h.test/photos/one.jpg", clipboard.text)
        onNodeWithText("已复制图片链接").assertExists()
    }

    @Test
    fun saveReportsTheRealPath() = runDesktopComposeUiTest(width = 1200, height = 800) {
        val service = FakeMediaFileService { _, name -> Result.success("/home/reader/Pictures/$name") }
        setContent { Host(service) }
        waitForIdle()

        onNodeWithContentDescription("保存图片").performClick()
        waitForIdle()

        assertEquals(listOf("https://h.test/photos/one.jpg" to "one.jpg"), service.saved)
        onNodeWithText("已保存到 /home/reader/Pictures/one.jpg").assertExists()
    }

    @Test
    fun saveFailureIsReportedAndNotDressedAsSuccess() = runDesktopComposeUiTest(width = 1200, height = 800) {
        val service = FakeMediaFileService { _, _ ->
            Result.failure(IllegalStateException("图片请求失败：HTTP 404"))
        }
        setContent { Host(service) }
        waitForIdle()

        onNodeWithContentDescription("保存图片").performClick()
        waitForIdle()

        onNodeWithText("保存失败：图片请求失败：HTTP 404").assertExists()
        onNodeWithTag(ThreadImageViewerSaveTestTags.Feedback, useUnmergedTree = true).assertExists()
    }

    @Test
    fun blankPathIsAFailureNotASuccess() = runDesktopComposeUiTest(width = 1200, height = 800) {
        val service = FakeMediaFileService { _, _ -> Result.success("  ") }
        setContent { Host(service) }
        waitForIdle()

        onNodeWithContentDescription("保存图片").performClick()
        waitForIdle()

        onNodeWithText("没有拿到保存路径，无法确认是否写入").assertExists()
    }

    @Test
    fun hostWithoutASavePortHidesTheKeyInsteadOfFakingOne() = runDesktopComposeUiTest(width = 1200, height = 800) {
        setContent { Host(service = null) }
        waitForIdle()

        onNodeWithContentDescription("保存图片").assertDoesNotExist()
        // The rest of the chrome is still there: the viewer did not degrade into an error.
        onNodeWithText("1 / 2").assertExists()
    }

    @Test
    fun controllerRefusesToClaimSuccessWithoutAPlatformPath() {
        val controller = ThreadViewerSaveController(null)
        assertFalse(controller.canSave)
    }

    @Test
    fun screenshotOfTheSaveConfirmation() = runDesktopComposeUiTest(width = 1200, height = 800) {
        val service = FakeMediaFileService { _, name -> Result.success("/home/reader/Pictures/$name") }
        setContent { Host(service) }
        waitForIdle()

        onNodeWithContentDescription("保存图片").performClick()
        waitForIdle()
        onNodeWithText("已保存到 /home/reader/Pictures/one.jpg").assertExists()

        val image = onRoot().captureToImage()
        writePng(image, "design-viewer-save.png")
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
        assertTrue(colors.size > 1, "$name is a flat fill; the viewer did not render")

        val directory = File("build/reports/workspace")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
