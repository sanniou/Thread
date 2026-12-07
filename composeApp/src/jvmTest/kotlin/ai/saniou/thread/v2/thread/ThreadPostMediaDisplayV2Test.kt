package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.LocalThreadImageDisplayV2
import ai.saniou.coreui.v2.primitives.LocalThreadImageUrlTransformer
import ai.saniou.coreui.v2.primitives.ThreadImageDisplayPolicyNeverTestTagV2
import ai.saniou.coreui.v2.primitives.ThreadImageDisplayPolicyOriginalTestTagV2
import ai.saniou.coreui.v2.primitives.ThreadImageLoadPolicyV2
import ai.saniou.coreui.v2.primitives.ThreadImageDisplayV2
import ai.saniou.coreui.v2.primitives.ThreadImageThumbUnloadedTestTagV2
import ai.saniou.coreui.v2.primitives.ThreadImageViewerDisplayTestTagV2
import ai.saniou.coreui.v2.primitives.ThreadImageViewerTestTagV2
import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.ThreadMediaAudioSlotTestTagV2
import ai.saniou.thread.v2.wiring.postMediaSplitV2
import ai.saniou.coreui.v2.primitives.ThreadMediaViewerHostV2
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Reader-level image display policy applied to the real post grid.
 *
 * The URLs are recorded through [LocalThreadImageUrlTransformer], the loader's single
 * resolution point, so the assertions are about what the app actually asks the network
 * for — not about which painter ended up on screen.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPostMediaDisplayV2Test {

    private val images = listOf(
        PostMediaV2(
            id = "m0",
            url = "https://invalid.invalid/full/one.jpg",
            thumbnailUrl = "https://invalid.invalid/thumb/one.jpg",
            description = "图一",
        ),
        PostMediaV2(
            id = "m1",
            url = "https://invalid.invalid/full/two.jpg",
            thumbnailUrl = "https://invalid.invalid/thumb/two.jpg",
            description = "图二",
        ),
    )

    @Test
    fun originalModeAsksTheGridForFullImages() {
        val requested = mutableListOf<String>()
        runComposeUiTest {
            setContent {
                V2TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageDisplayV2 provides ThreadImageDisplayV2(
                            loadPolicy = ThreadImageLoadPolicyV2.Original,
                        ),
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        PostMediaGridV2(images = images)
                    }
                }
            }
            waitForIdle()
        }

        assertTrue(requested.contains("https://invalid.invalid/full/one.jpg"), requested.toString())
        assertTrue(requested.contains("https://invalid.invalid/full/two.jpg"), requested.toString())
        assertFalse(requested.contains("https://invalid.invalid/thumb/one.jpg"), requested.toString())
    }

    @Test
    fun smartModeAsksForThumbnails() {
        val requested = mutableListOf<String>()
        runComposeUiTest {
            setContent {
                V2TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        PostMediaGridV2(images = images)
                    }
                }
            }
            waitForIdle()
        }

        assertTrue(requested.contains("https://invalid.invalid/thumb/one.jpg"), requested.toString())
        assertFalse(requested.contains("https://invalid.invalid/full/one.jpg"), requested.toString())
    }

    @Test
    fun noImagePolicyRequestsNothingAndSaysSo() {
        val requested = mutableListOf<String>()
        runComposeUiTest {
            setContent {
                V2TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageDisplayV2 provides ThreadImageDisplayV2(
                            loadPolicy = ThreadImageLoadPolicyV2.Never,
                        ),
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        PostMediaGridV2(images = images)
                    }
                }
            }
            waitForIdle()
            // Both cells keep their reserved box and announce why they are empty.
            // One labelled box per cell that would have shown a picture.
            assertEquals(
                images.size,
                onAllNodesWithTag(ThreadImageThumbUnloadedTestTagV2, useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )
        }

        assertTrue(requested.isEmpty(), "无图 must issue no image request: $requested")
    }

    @Test
    fun aTiebaVoiceMessageReachesTheAudioSlot() {
        // The two halves the voice row needs: TiebaMapper writes this exact element
        // (pinned in core-data's TiebaMediaMappingTest) and the body split turns it into
        // an audio clip even though the endpoint URL has no file extension.
        val body = """听一下<audio src="https://tiebac.baidu.com/c/p/voice?voice_md5=abc""" +
            """&amp;play_from=pb_voice_play" title="语音 4″"></audio>"""
        val split = postMediaSplitV2(images = emptyList(), body = body, idPrefix = "p")
        assertEquals(1, split.clips.size)
        assertEquals(MediaKindV2.Audio, split.clips.single().kind)
        assertEquals("https://tiebac.baidu.com/c/p/voice?voice_md5=abc&play_from=pb_voice_play", split.clips.single().url)
        assertEquals("语音 4″", split.clips.single().label)

        runComposeUiTest {
            setContent {
                V2TestTheme {
                    PostMediaClipsV2(clips = split.clips)
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadMediaAudioSlotTestTagV2).assertIsDisplayed()
        }
    }

    @Test
    fun theHostSheetChangesWhatTheGridLoadsAfterTheViewerCloses() {
        val requested = mutableListOf<String>()
        runComposeUiTest {
            setContent {
                V2TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        ThreadMediaViewerHostV2(modifier = Modifier) {
                            PostMediaGridV2(images = images)
                        }
                    }
                }
            }
            waitForIdle()
            assertTrue(requested.contains("https://invalid.invalid/thumb/one.jpg"), requested.toString())

            // Open the viewer from the first cell, then switch the reader to 无图.
            onNodeWithContentDescription("图一").performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerTestTagV2).assertIsDisplayed()
            onNodeWithTag(ThreadImageViewerDisplayTestTagV2).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageDisplayPolicyNeverTestTagV2).performClick()
            waitForIdle()
            // The sheet is modal: leave it before reaching the viewer's own HUD.
            onNodeWithText("完成").performClick()
            waitForIdle()
            onNodeWithContentDescription("Close").performClick()
            waitForIdle()

            onNodeWithTag(ThreadImageViewerTestTagV2).assertDoesNotExist()
            requested.clear()

            // Back on the reading surface the grid now refuses to fetch, which is the
            // difference between a viewer toy and a reader mode.
            assertEquals(
                images.size,
                onAllNodesWithTag(ThreadImageThumbUnloadedTestTagV2, useUnmergedTree = true)
                    .fetchSemanticsNodes().size,
            )
        }
        assertTrue(requested.isEmpty(), "reader mode must survive the viewer: $requested")
    }

    @Test
    fun theHostSheetCanSwitchTheGridBackToOriginals() {
        val requested = mutableListOf<String>()
        runComposeUiTest {
            setContent {
                V2TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        ThreadMediaViewerHostV2(modifier = Modifier) {
                            PostMediaGridV2(images = images)
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("图一").performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerDisplayTestTagV2).performClick()
            waitForIdle()
            requested.clear()
            onNodeWithTag(ThreadImageDisplayPolicyOriginalTestTagV2).performClick()
            waitForIdle()

            // Both cells are re-requested at full size while the viewer is still open.
            assertTrue(
                requested.contains("https://invalid.invalid/full/two.jpg"),
                "原图模式 must re-request the grid at full size: $requested",
            )
            onNodeWithText("完成").performClick()
            waitForIdle()
            onNodeWithContentDescription("Close").performClick()
            waitForIdle()

            onNodeWithTag(ThreadImageViewerTestTagV2).assertDoesNotExist()
        }
    }
}
