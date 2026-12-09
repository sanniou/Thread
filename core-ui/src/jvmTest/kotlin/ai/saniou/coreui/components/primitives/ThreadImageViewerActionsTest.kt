package ai.saniou.coreui.components.primitives

import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.components.ThreadTestTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Viewer actions that belong to the reading surface rather than to one image:
 * share (media.share) and the reader-level display preferences (media.rawMode,
 * media.nightDim, media.loadPolicy).
 *
 * Remote URLs are reserved-domain names, so Sketch renders its error placeholder
 * without touching a host.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadImageViewerActionsTest {

    private val desktop = DpSize(1280.dp, 800.dp)

    private val items = listOf(
        ThreadMediaItem(
            url = "https://invalid.invalid/full/first.png",
            thumbnailUrl = "https://invalid.invalid/thumb/first.png",
            description = "First image",
            width = 1200,
            height = 800,
        ),
    )

    /** Hands the composition-created controller back to the test body. */
    private class ControllerHandle {
        var value: ThreadImageDisplayController? = null
        fun require(): ThreadImageDisplayController = checkNotNull(value) {
            "the controller was not composed"
        }
    }

    private class RecordingShare(private val accepted: Boolean = true) : ShareService {
        val shared = mutableListOf<Pair<String, String?>>()

        override fun shareText(text: String, title: String?): Boolean {
            shared += text to title
            return accepted
        }
    }

    /**
     * The viewer with the surrounding reading surface's providers. [probe] is composed
     * inside the providers so it can observe the reader-level value the viewer writes.
     */
    @Composable
    private fun ViewerHost(
        share: ShareService? = null,
        controller: ThreadImageDisplayController? = null,
        onDismiss: () -> Unit = {},
        probe: @Composable () -> Unit = {},
    ) {
        ThreadTestTheme {
            Box(Modifier.requiredSize(desktop.width, desktop.height)) {
                CompositionLocalProvider(
                    LocalThreadImageDisplayController provides controller,
                    LocalThreadImageDisplay provides (
                        controller?.display ?: ThreadImageDisplay.Default
                        ),
                ) {
                    ThreadImageViewer(
                        items = items,
                        initialIndex = 0,
                        onDismiss = onDismiss,
                        shareService = share,
                        displayController = controller,
                    )
                    probe()
                }
            }
        }
    }

    @Test
    fun withoutASharePortThereIsNoShareButton() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerShareTestTag).assertDoesNotExist()
        }
    }

    @Test
    fun shareHandsTheOriginalUrlToThePlatformAndSaysWhatHappened() {
        val share = RecordingShare()
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(share = share) }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerShareTestTag).assertIsDisplayed()
            onNodeWithTag(ThreadImageViewerShareTestTag).performClick()
            waitUntil(timeoutMillis = 2_000) {
                onAllNodesWithTag(ThreadImageViewerStatusTestTag).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("已复制原图链接，可粘贴分享").assertIsDisplayed()
        }
        // The thumbnail is on screen; the share target is the original.
        assertEquals(
            listOf<Pair<String, String?>>("https://invalid.invalid/full/first.png" to "First image"),
            share.shared,
        )
    }

    @Test
    fun aRefusedShareIsReportedInsteadOfSilentlyDoingNothing() {
        val share = RecordingShare(accepted = false)
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost(share = share) }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerShareTestTag).performClick()
            waitUntil(timeoutMillis = 2_000) {
                onAllNodesWithTag(ThreadImageViewerStatusTestTag).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("分享失败：系统拒绝了这次分享").assertIsDisplayed()
        }
    }

    @Test
    fun withoutAReadingSurfaceThereIsNoDisplaySheet() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            setContent { ViewerHost() }
            waitForIdle()
            onNodeWithTag(ThreadImageViewerDisplayTestTag).assertDoesNotExist()
        }
    }

    @Test
    fun theDisplaySheetWritesTheReaderPolicyNotJustTheViewer() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            val handle = ControllerHandle()
            setContent {
                val controller = rememberThreadImageDisplayController()
                SideEffect { handle.value = controller }
                ViewerHost(
                    controller = controller,
                    probe = {
                        Text(
                            text = "reading:" + LocalThreadImageDisplay.current.loadPolicy.name,
                            modifier = Modifier.requiredSize(1.dp).testTag("probe"),
                        )
                    },
                )
            }
            waitForIdle()
            onNodeWithText("reading:Smart").assertExists()

            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageDisplayPolicyOriginalTestTag).performClick()
            waitForIdle()

            assertEquals(ThreadImageLoadPolicy.Original, handle.require().display.loadPolicy)
            onNodeWithText("reading:Original").assertExists()

            onNodeWithTag(ThreadImageDisplayPolicyNeverTestTag).performClick()
            waitForIdle()
            assertEquals(ThreadImageLoadPolicy.Never, handle.require().display.loadPolicy)
            onNodeWithText("reading:Never").assertExists()
        }
    }

    @Test
    fun theNightDimChipFlipsTheReaderSetting() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            val handle = ControllerHandle()
            setContent {
                val controller = rememberThreadImageDisplayController()
                SideEffect { handle.value = controller }
                ViewerHost(controller = controller)
            }
            waitForIdle()
            assertTrue(handle.require().display.nightDim)

            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageDisplayNightDimTestTag).assert(hasText("压暗列表图片"))
            onNodeWithTag(ThreadImageDisplayNightDimTestTag).performClick()
            waitForIdle()

            assertFalse(handle.require().display.nightDim)
        }
    }

    @Test
    fun escapeClosesTheDisplaySheetAndNotTheViewerBehindIt() {
        var dismissals = 0
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            val handle = ControllerHandle()
            setContent {
                val controller = rememberThreadImageDisplayController()
                SideEffect { handle.value = controller }
                ViewerHost(controller = controller, onDismiss = { dismissals++ })
            }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageDisplayPolicyNeverTestTag).assertIsDisplayed()

            onNodeWithTag(ThreadImageDisplayPolicyNeverTestTag)
                .performKeyInput { pressKey(Key.Escape) }
            waitForIdle()

            // The sheet is gone, the viewer is still there.
            onNodeWithTag(ThreadImageDisplayPolicyNeverTestTag).assertDoesNotExist()
            onNodeWithTag(ThreadImageViewerTestTag).assertIsDisplayed()
        }
        assertEquals(0, dismissals)
    }

    @Test
    fun theSheetDismissesWithItsOwnAction() {
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            val handle = ControllerHandle()
            setContent {
                val controller = rememberThreadImageDisplayController()
                SideEffect { handle.value = controller }
                ViewerHost(controller = controller)
            }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            onNodeWithText("图片显示").assertIsDisplayed()

            onNodeWithText("完成").performClick()
            waitForIdle()
            onNodeWithText("图片显示").assertDoesNotExist()
        }
    }

    @Test
    fun theViewerStillClosesAfterTheSheetWasUsed() {
        var dismissals = 0
        runSkikoComposeUiTest(size = Size(desktop.width.value, desktop.height.value)) {
            val handle = ControllerHandle()
            setContent {
                val controller = rememberThreadImageDisplayController()
                SideEffect { handle.value = controller }
                ViewerHost(controller = controller, onDismiss = { dismissals++ })
            }
            waitForIdle()

            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            onNodeWithText("完成").performClick()
            waitForIdle()

            onNodeWithTag(ThreadImageViewerTestTag).requestFocus()
            onNodeWithTag(ThreadImageViewerTestTag)
                .performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
        }
        // The host owns visibility; the viewer asked it to dismiss exactly once.
        assertEquals(1, dismissals)
    }
}
