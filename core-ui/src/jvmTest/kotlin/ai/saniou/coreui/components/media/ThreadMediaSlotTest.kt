package ai.saniou.coreui.components.media

import ai.saniou.coreui.components.ThreadTestTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slot behaviour against a fake platform port: the real element is only composed
 * after play, a codec/URL failure becomes a real error state, and a host without a
 * player only offers the external action.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadMediaSlotTest {

    private class FakePlayback(private val supported: Boolean = true) : ThreadMediaPlayback {
        val requests = mutableListOf<MediaPlaybackRequest>()
        var fail: ((String) -> Unit)? = null

        override fun supports(kind: MediaKind): Boolean = supported

        @Composable
        override fun Playback(
            request: MediaPlaybackRequest,
            onError: (String) -> Unit,
            modifier: Modifier,
        ) {
            LaunchedEffect(request.url) {
                requests += request
                fail = onError
            }
            Box(modifier.background(Color.DarkGray))
        }
    }

    private val video = MediaRef(
        url = "https://h.test/uploads/clip.mp4",
        kind = MediaKind.Video,
        posterUrl = "https://h.test/uploads/poster.jpg",
        label = "演示视频",
    )
    private val audio = MediaRef(
        url = "https://h.test/uploads/voice.mp3",
        kind = MediaKind.Audio,
        label = "语音",
    )

    @Composable
    private fun Host(
        clip: MediaRef,
        playback: ThreadMediaPlayback?,
        onOpenExternal: (String) -> Unit = {},
    ) {
        ThreadTestTheme {
            Box(Modifier.requiredSize(520.dp, 400.dp)) {
                ThreadMediaSlot(
                    clip = clip,
                    playback = playback,
                    onOpenExternal = onOpenExternal,
                )
            }
        }
    }

    @Test
    fun videoMountsTheElementOnlyAfterPlay() {
        val fake = FakePlayback()
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(video, fake) }
            waitForIdle()

            onNodeWithTag(ThreadMediaVideoSlotTestTag).assertIsDisplayed()
            onNodeWithTag(ThreadMediaPlayActionTestTag).assertIsDisplayed()
            assertTrue(fake.requests.isEmpty(), "the element must not be composed before play")

            onNodeWithTag(ThreadMediaPlayActionTestTag).performClick()
            waitForIdle()

            assertEquals(1, fake.requests.size)
            assertEquals("https://h.test/uploads/clip.mp4", fake.requests.single().url)
            assertEquals(MediaKind.Video, fake.requests.single().kind)
            assertEquals("https://h.test/uploads/poster.jpg", fake.requests.single().posterUrl)
        }
    }

    @Test
    fun aFailedElementBecomesAnErrorStateWithTheExternalAction() {
        val fake = FakePlayback()
        var opened: String? = null
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(video, fake, onOpenExternal = { opened = it }) }
            waitForIdle()
            onNodeWithTag(ThreadMediaPlayActionTestTag).performClick()
            waitForIdle()

            fake.fail?.invoke("浏览器不支持这个编码")
            waitForIdle()

            onNodeWithText("浏览器不支持这个编码").assertIsDisplayed()
            onNodeWithTag(ThreadMediaErrorTestTag).assertIsDisplayed()
            onNodeWithTag(ThreadMediaExternalActionTestTag).performClick()
            waitForIdle()
        }
        assertEquals("https://h.test/uploads/clip.mp4", opened)
    }

    @Test
    fun aHostWithoutAPlayerOffersOnlyTheExternalAction() {
        var opened: String? = null
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(video, playback = null, onOpenExternal = { opened = it }) }
            waitForIdle()

            onNodeWithTag(ThreadMediaPlayActionTestTag).assertDoesNotExist()
            onNodeWithText("当前平台没有内置播放器，可用系统浏览器打开这个地址。").assertIsDisplayed()
            onNodeWithTag(ThreadMediaExternalActionTestTag).performClick()
            waitForIdle()
        }
        assertEquals("https://h.test/uploads/clip.mp4", opened)
    }

    @Test
    fun aDecliningPlatformIsTreatedAsUnsupported() {
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(video, FakePlayback(supported = false)) }
            waitForIdle()

            onNodeWithTag(ThreadMediaPlayActionTestTag).assertDoesNotExist()
            onNodeWithTag(ThreadMediaExternalActionTestTag).assertIsDisplayed()
        }
    }

    @Test
    fun anHlsManifestNeverFakesPlayback() {
        val fake = FakePlayback()
        val stream = video.copy(url = "https://h.test/live/index.m3u8")
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(stream, fake) }
            waitForIdle()

            onNodeWithTag(ThreadMediaPlayActionTestTag).assertDoesNotExist()
            onNodeWithText("这是 HLS/DASH 流地址，内置播放器只能打开普通媒体文件。").assertIsDisplayed()
            assertTrue(fake.requests.isEmpty())
        }
    }

    @Test
    fun audioPlaysInlineAndCanBeStopped() {
        val fake = FakePlayback()
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(audio, fake) }
            waitForIdle()

            onNodeWithTag(ThreadMediaAudioSlotTestTag).assertIsDisplayed()
            onNodeWithText("语音").assertIsDisplayed()

            onNodeWithTag(ThreadMediaPlayActionTestTag).performClick()
            waitForIdle()
            assertEquals(1, fake.requests.size)
            assertEquals(MediaKind.Audio, fake.requests.single().kind)

            onNodeWithText("停止").performClick()
            waitForIdle()
            onNodeWithTag(ThreadMediaPlayActionTestTag).assertIsDisplayed()
        }
    }

    @Test
    fun audioErrorsAreSpelledOutNextToTheRow() {
        val fake = FakePlayback()
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(audio, fake) }
            waitForIdle()
            onNodeWithTag(ThreadMediaPlayActionTestTag).performClick()
            waitForIdle()

            fake.fail?.invoke("网络错误：无法加载媒体地址")
            waitForIdle()

            onNodeWithTag(ThreadMediaErrorTestTag).assertIsDisplayed()
            onNodeWithTag(ThreadMediaExternalActionTestTag).assertIsDisplayed()
        }
    }

    @Test
    fun imageClipsRenderNothing() {
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent {
                Host(
                    clip = MediaRef("https://h.test/a.png", MediaKind.Image),
                    playback = FakePlayback(),
                )
            }
            waitForIdle()
            onNodeWithTag(ThreadMediaSlotTestTag).assertDoesNotExist()
        }
    }
}