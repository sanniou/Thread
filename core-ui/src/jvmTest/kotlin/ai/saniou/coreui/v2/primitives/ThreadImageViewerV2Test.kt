package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.v2.ThreadV2TestTheme
import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaPlaybackRequestV2
import ai.saniou.coreui.v2.media.LocalThreadMediaPlaybackV2
import ai.saniou.coreui.v2.media.ThreadMediaPlaybackV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Desktop/JVM proofs for the v2 media viewer. Remote URLs are reserved-domain
 * names, so Sketch resolves to its error placeholder without hitting a real
 * host; these tests exercise layout, semantics and navigation only.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadImageViewerV2Test {

    private val desktop = DpSize(1280.dp, 800.dp)
    private val phone = DpSize(390.dp, 844.dp)

    private val items = listOf(
        ThreadMediaItemV2(
            url = "https://invalid.invalid/first.png",
            thumbnailUrl = "https://invalid.invalid/first-thumb.png",
            description = "First image",
            width = 1200,
            height = 800,
        ),
        ThreadMediaItemV2(
            url = "https://invalid.invalid/second.png",
            description = "Second image",
            width = 800,
            height = 1200,
        ),
    )

    /** Records what the viewer asked the platform to write, exactly as a host would. */
    private class FakeMediaFileService(
        private val saveResult: (String, String) -> Result<String> = { _, name ->
            Result.success("/home/u/Pictures/$name")
        },
        private val copyResult: (String) -> Result<Unit> = { Result.success(Unit) },
        private val canSave: Boolean = true,
        private val canCopy: Boolean = true,
    ) : MediaFileService {
        val savedUrls = mutableListOf<String>()
        val savedNames = mutableListOf<String>()
        val copiedUrls = mutableListOf<String>()

        override fun canSaveImage(): Boolean = canSave

        override suspend fun saveImage(url: String, suggestedFileName: String): Result<String> {
            savedUrls += url
            savedNames += suggestedFileName
            return saveResult(url, suggestedFileName)
        }

        override fun canCopyImage(): Boolean = canCopy

        override suspend fun copyImage(url: String): Result<Unit> {
            copiedUrls += url
            return copyResult(url)
        }
    }

    @Composable
    private fun ViewerHost(
        size: DpSize = desktop,
        media: List<ThreadMediaItemV2> = items,
        onDismiss: () -> Unit = {},
        fileService: MediaFileService? = null,
        playback: ThreadMediaPlaybackV2? = null,
    ) {
        ThreadV2TestTheme {
            CompositionLocalProvider(LocalThreadMediaPlaybackV2 provides playback) {
                Box(Modifier.requiredSize(size.width, size.height)) {
                    ThreadImageViewerV2(
                        items = media,
                        initialIndex = 0,
                        onDismiss = onDismiss,
                        mediaFileService = fileService,
                    )
                }
            }
        }
    }

    @Test
    fun viewerRendersAtDesktopAndPhoneSizes() {
        listOf(desktop, phone).forEach { size ->
            runSkikoComposeUiTest(size = Size(size.width.value, size.height.value)) {
                setContent { ViewerHost(size = size) }
                waitForIdle()

                onNodeWithTag(ThreadImageViewerTestTagV2).assertIsDisplayed()
                onNodeWithContentDescription("Close").assertIsDisplayed()
                onNodeWithText("1 / 2").assertIsDisplayed()
                onNodeWithContentDescription("First image").assertIsDisplayed()
                onNodeWithContentDescription("Close").assertHeightIsAtLeast(44.dp)
            }
        }
    }

    @Test
    fun closeButtonDismisses() {
        var dismissals = 0
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(onDismiss = { dismissals++ }) }
            waitForIdle()

            onNodeWithContentDescription("Close").performClick()
            waitForIdle()
        }
        assertEquals(1, dismissals)
    }

    @Test
    fun thumbnailClickOpensViewerAndEscapeClosesIt() {
        var dismissals = 0
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent {
                ThreadV2TestTheme {
                    Box(Modifier.requiredSize(desktop.width, desktop.height)) {
                        var open by remember { mutableStateOf(false) }
                        if (!open) {
                            ThreadImageThumbV2(
                                item = items.first(),
                                onClick = { open = true },
                                modifier = Modifier.requiredSize(120.dp),
                            )
                        } else {
                            ThreadImageViewerV2(
                                items = items,
                                initialIndex = 0,
                                onDismiss = {
                                    dismissals++
                                    open = false
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("First image").performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerTestTagV2).assertIsDisplayed()
            onNodeWithText("1 / 2").assertIsDisplayed()

            onNodeWithTag(ThreadImageViewerTestTagV2).requestFocus()
            onNodeWithTag(ThreadImageViewerTestTagV2)
                .performKeyInput { pressKey(Key.Escape) }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerTestTagV2).assertDoesNotExist()
        }
        assertEquals(1, dismissals)
    }

    @Test
    fun arrowKeysChangeThePage() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent {
                ViewerHost(
                    media = items + ThreadMediaItemV2(
                        url = "https://invalid.invalid/third.png",
                        description = "Third image",
                    ),
                )
            }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerTestTagV2).requestFocus()

            onNodeWithTag(ThreadImageViewerTestTagV2)
                .performKeyInput { pressKey(Key.DirectionRight) }
            waitForIdle()
            onNodeWithText("2 / 3").assertIsDisplayed()

            onNodeWithTag(ThreadImageViewerTestTagV2)
                .performKeyInput { pressKey(Key.DirectionLeft) }
            waitForIdle()
            onNodeWithText("1 / 3").assertIsDisplayed()
        }
    }

    @Test
    fun doubleTapZoomsAndShowsZoomedState() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPageTestTagV2)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Fit to screen"))

            onNodeWithTag(ThreadImageViewerPagerTestTagV2)
                .performTouchInput { doubleClick(center) }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPageTestTagV2)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Zoomed in"))
            // A double-tap is a zoom, never two chrome toggles: the tap that zoomimage
            // sees is reported only after the double-tap window, and the second tap owns
            // that window.
            mainClock.advanceTimeBy(800)
            waitForIdle()
            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertExists()
        }
    }

    /** Taps the image and lets zoomimage's double-tap window expire before asserting. */
    private fun androidx.compose.ui.test.ComposeUiTest.tapImageAt(offset: androidx.compose.ui.geometry.Offset? = null) {
        onNodeWithTag(ThreadImageViewerPagerTestTagV2).performTouchInput {
            click(offset ?: center)
        }
        mainClock.advanceTimeBy(800)
        waitForIdle()
    }

    @Test
    fun aSingleTapTogglesTheChromeBothWays() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertExists()
            onNodeWithTag(ThreadImageViewerCounterTestTagV2).assertIsDisplayed()

            tapImageAt()
            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertDoesNotExist()
            onNodeWithTag(ThreadImageViewerCounterTestTagV2).assertDoesNotExist()

            // The hidden layer must not eat the tap that brings it back.
            tapImageAt()
            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertExists()
            onNodeWithContentDescription("Close").assertIsDisplayed()
        }
    }

    @Test
    fun aHiddenChromeCannotSwallowClicksAndItsControlsNeverFire() {
        val fake = FakeMediaFileService()
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(fileService = fake) }
            waitForIdle()
            tapImageAt()
            onNodeWithTag(ThreadImageViewerSaveTestTagV2).assertDoesNotExist()

            // Tap exactly where the save action used to be (top-end corner).
            tapImageAt(
                androidx.compose.ui.geometry.Offset(
                    desktop.width.value - 60f,
                    40f,
                ),
            )
            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertExists()
        }
        assertTrue(
            fake.savedUrls.isEmpty(),
            "the hidden chrome's save action received the tap",
        )
    }

    @Test
    fun aMouseClickTogglesTheChromeToo() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()

            // Desktop matters: this is a mouse press/release, not a touch tap.
            onNodeWithTag(ThreadImageViewerPagerTestTagV2).performMouseInput {
                moveTo(center)
                click(center)
            }
            mainClock.advanceTimeBy(800)
            waitForIdle()

            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertDoesNotExist()
        }
    }

    @Test
    fun escapeStillClosesWhileTheChromeIsHidden() {
        var dismissals = 0
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(onDismiss = { dismissals++ }) }
            waitForIdle()
            tapImageAt()
            onNodeWithTag(ThreadImageViewerChromeTestTagV2).assertDoesNotExist()

            onNodeWithTag(ThreadImageViewerTestTagV2).requestFocus()
            onNodeWithTag(ThreadImageViewerTestTagV2)
                .performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
        }
        assertEquals(1, dismissals)
    }

    @Test
    fun pinchZoomsImage() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPagerTestTagV2)
                .performTouchInput {
                    val start = center
                    pinch(
                        start0 = start + androidx.compose.ui.geometry.Offset(-40f, 0f),
                        end0 = start + androidx.compose.ui.geometry.Offset(-160f, 0f),
                        start1 = start + androidx.compose.ui.geometry.Offset(40f, 0f),
                        end1 = start + androidx.compose.ui.geometry.Offset(160f, 0f),
                    )
                }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPageTestTagV2)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Zoomed in"))
        }
    }

    @Test
    fun swipeDoesNotPageWhileZoomed() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPagerTestTagV2)
                .performTouchInput { doubleClick(center) }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerPageTestTagV2)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Zoomed in"))

            onNodeWithTag(ThreadImageViewerPagerTestTagV2)
                .performTouchInput { swipeLeft() }
            waitForIdle()

            onNodeWithText("1 / 2").assertIsDisplayed()
            onNodeWithTag(ThreadImageViewerPageTestTagV2)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Zoomed in"))
        }
    }

    @Test
    fun horizontalSwipePagesWhenNotZoomed() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPagerTestTagV2)
                .performTouchInput { swipeLeft() }
            waitForIdle()

            onNodeWithText("2 / 2").assertIsDisplayed()
        }
    }

    @Test
    fun dragDownDismisses() {
        var dismissals = 0
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(onDismiss = { dismissals++ }) }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerPagerTestTagV2)
                .performTouchInput {
                    // Vertical drag covering most of the 800dp viewport.
                    down(center)
                    moveBy(androidx.compose.ui.geometry.Offset(0f, 600f))
                    up()
                }
            waitForIdle()
        }
        assertEquals(1, dismissals)
    }

    @Test
    fun saveWritesTheOriginalImageAndReportsThePath() {
        val fake = FakeMediaFileService()
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(fileService = fake) }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerSaveTestTagV2).assertIsDisplayed()
            onNodeWithTag(ThreadImageViewerSaveTestTagV2).performClick()
            waitUntil(timeoutMillis = 2_000) {
                onAllNodesWithTag(ThreadImageViewerStatusTestTagV2).fetchSemanticsNodes().isNotEmpty()
            }

            onNodeWithText("已保存到 /home/u/Pictures/first.png").assertIsDisplayed()
        }
        // The thumbnail is displayed in the viewer, but the bytes come from the original.
        assertEquals(listOf("https://invalid.invalid/first.png"), fake.savedUrls)
        assertEquals(listOf("first.png"), fake.savedNames)
    }

    @Test
    fun aFailedSaveIsReportedInsteadOfSilentlyDoingNothing() {
        val fake = FakeMediaFileService(saveResult = { _, _ ->
            Result.failure(IllegalStateException("磁盘已满"))
        })
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(fileService = fake) }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerSaveTestTagV2).performClick()
            waitUntil(timeoutMillis = 2_000) {
                onAllNodesWithTag(ThreadImageViewerStatusTestTagV2).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("保存失败：磁盘已满").assertIsDisplayed()
        }
    }

    @Test
    fun copyImageUsesTheOriginalUrlToo() {
        val fake = FakeMediaFileService()
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(fileService = fake) }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerCopyTestTagV2).performClick()
            waitUntil(timeoutMillis = 2_000) {
                onAllNodesWithTag(ThreadImageViewerStatusTestTagV2).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("已复制图片到剪贴板").assertIsDisplayed()
        }
        assertEquals(listOf("https://invalid.invalid/first.png"), fake.copiedUrls)
    }

    @Test
    fun aHostWithoutASavePathShowsNoSaveAction() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(fileService = null) }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerSaveTestTagV2).assertDoesNotExist()
            onNodeWithTag(ThreadImageViewerCopyTestTagV2).assertDoesNotExist()
            // The external-open action stays: it needs no platform service.
            onNodeWithTag(ThreadImageViewerOpenTestTagV2).assertIsDisplayed()
        }
    }

    @Test
    fun theSourceToggleSwitchesTheWholeViewer() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerSourceToggleTestTagV2).assert(hasText("原图"))
            onNodeWithTag(ThreadImageViewerSourceToggleTestTagV2).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerSourceToggleTestTagV2).assert(hasText("缩略图"))
            onNodeWithTag(ThreadImageViewerSourceToggleTestTagV2).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerSourceToggleTestTagV2).assert(hasText("原图"))
        }
    }

    @Test
    fun theSourceToggleIsHiddenWhenNoItemCarriesAThumbnail() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent {
                ViewerHost(media = listOf(items[1]))
            }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerSourceToggleTestTagV2).assertDoesNotExist()
        }
    }

    @Test
    fun anImageViewerNeverInstantiatesTheMediaPlayer() {
        var playbackRequests = 0
        val playback = object : ThreadMediaPlaybackV2 {
            override fun supports(kind: MediaKindV2): Boolean = true

            @Composable
            override fun Playback(
                request: MediaPlaybackRequestV2,
                onError: (String) -> Unit,
                modifier: Modifier,
            ) {
                playbackRequests++
            }
        }
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(playback = playback) }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerPagerTestTagV2).performTouchInput { swipeLeft() }
            waitForIdle()
            onNodeWithText("2 / 2").assertIsDisplayed()
        }
        assertEquals(0, playbackRequests)
    }

    @Test
    fun mediaViewerDesktopScreenshot() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()
            // Let Sketch finish its failed request and fade in the error
            // painter; otherwise the capture lands mid-crossfade.
            Thread.sleep(700)
            waitForIdle()

            val image = onNodeWithTag(ThreadImageViewerTestTagV2).captureToImage()
            writePng(image, "media-viewer-desktop.png")
        }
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

        val directory = File("build/reports/v2-screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
