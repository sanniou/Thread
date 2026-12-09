package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.LocalThreadImageDisplay
import ai.saniou.coreui.components.primitives.LocalThreadImageUrlTransformer
import ai.saniou.coreui.components.primitives.ThreadImageDisplayPolicyNeverTestTag
import ai.saniou.coreui.components.primitives.ThreadImageDisplayPolicyOriginalTestTag
import ai.saniou.coreui.components.primitives.ThreadImageLoadPolicy
import ai.saniou.coreui.components.primitives.ThreadImageDisplay
import ai.saniou.coreui.components.primitives.ThreadImageThumbUnloadedTestTag
import ai.saniou.coreui.components.primitives.ThreadImageViewerDisplayTestTag
import ai.saniou.coreui.components.primitives.ThreadImageViewerTestTag
import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.ThreadMediaAudioSlotTestTag
import ai.saniou.thread.feature.wiring.postMediaSplit
import ai.saniou.coreui.components.primitives.ThreadMediaViewerHost
import ai.saniou.thread.feature.TestTheme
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
class ThreadPostMediaDisplayTest {

    private val images = listOf(
        PostMedia(
            id = "m0",
            url = "https://invalid.invalid/full/one.jpg",
            thumbnailUrl = "https://invalid.invalid/thumb/one.jpg",
            description = "图一",
        ),
        PostMedia(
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
                TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageDisplay provides ThreadImageDisplay(
                            loadPolicy = ThreadImageLoadPolicy.Original,
                        ),
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        PostMediaGrid(images = images)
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
                TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        PostMediaGrid(images = images)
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
                TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageDisplay provides ThreadImageDisplay(
                            loadPolicy = ThreadImageLoadPolicy.Never,
                        ),
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        PostMediaGrid(images = images)
                    }
                }
            }
            waitForIdle()
            // Both cells keep their reserved box and announce why they are empty.
            // One labelled box per cell that would have shown a picture.
            assertEquals(
                images.size,
                onAllNodesWithTag(ThreadImageThumbUnloadedTestTag, useUnmergedTree = true)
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
        val split = postMediaSplit(images = emptyList(), body = body, idPrefix = "p")
        assertEquals(1, split.clips.size)
        assertEquals(MediaKind.Audio, split.clips.single().kind)
        assertEquals("https://tiebac.baidu.com/c/p/voice?voice_md5=abc&play_from=pb_voice_play", split.clips.single().url)
        assertEquals("语音 4″", split.clips.single().label)

        runComposeUiTest {
            setContent {
                TestTheme {
                    PostMediaClips(clips = split.clips)
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadMediaAudioSlotTestTag).assertIsDisplayed()
        }
    }

    @Test
    fun theHostSheetChangesWhatTheGridLoadsAfterTheViewerCloses() {
        val requested = mutableListOf<String>()
        runComposeUiTest {
            setContent {
                TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        ThreadMediaViewerHost(modifier = Modifier) {
                            PostMediaGrid(images = images)
                        }
                    }
                }
            }
            waitForIdle()
            assertTrue(requested.contains("https://invalid.invalid/thumb/one.jpg"), requested.toString())

            // Open the viewer from the first cell, then switch the reader to 无图.
            onNodeWithContentDescription("图一").performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerTestTag).assertIsDisplayed()
            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageDisplayPolicyNeverTestTag).performClick()
            waitForIdle()
            // The sheet is modal: leave it before reaching the viewer's own HUD.
            onNodeWithText("完成").performClick()
            waitForIdle()
            onNodeWithContentDescription("Close").performClick()
            waitForIdle()

            onNodeWithTag(ThreadImageViewerTestTag).assertDoesNotExist()
            requested.clear()

            // Back on the reading surface the grid now refuses to fetch, which is the
            // difference between a viewer toy and a reader mode.
            assertEquals(
                images.size,
                onAllNodesWithTag(ThreadImageThumbUnloadedTestTag, useUnmergedTree = true)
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
                TestTheme {
                    CompositionLocalProvider(
                        LocalThreadImageUrlTransformer provides { url ->
                            requested += url
                            url
                        },
                    ) {
                        ThreadMediaViewerHost(modifier = Modifier) {
                            PostMediaGrid(images = images)
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithContentDescription("图一").performClick()
            waitForIdle()
            onNodeWithTag(ThreadImageViewerDisplayTestTag).performClick()
            waitForIdle()
            requested.clear()
            onNodeWithTag(ThreadImageDisplayPolicyOriginalTestTag).performClick()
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

            onNodeWithTag(ThreadImageViewerTestTag).assertDoesNotExist()
        }
    }
}
