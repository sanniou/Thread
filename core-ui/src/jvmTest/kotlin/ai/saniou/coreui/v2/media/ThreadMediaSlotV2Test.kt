package ai.saniou.coreui.v2.media

import ai.saniou.coreui.v2.ThreadV2TestTheme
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
class ThreadMediaSlotV2Test {

    private class FakePlayback(private val supported: Boolean = true) : ThreadMediaPlaybackV2 {
        val requests = mutableListOf<MediaPlaybackRequestV2>()
        var fail: ((String) -> Unit)? = null

        override fun supports(kind: MediaKindV2): Boolean = supported

        @Composable
        override fun Playback(
            request: MediaPlaybackRequestV2,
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

    private val video = MediaRefV2(
        url = "https://h.test/uploads/clip.mp4",
        kind = MediaKindV2.Video,
        posterUrl = "https://h.test/uploads/poster.jpg",
        label = "演示视频",
    )
    private val audio = MediaRefV2(
        url = "https://h.test/uploads/voice.mp3",
        kind = MediaKindV2.Audio,
        label = "语音",
    )

    @Composable
    private fun Host(
        clip: MediaRefV2,
        playback: ThreadMediaPlaybackV2?,
        onOpenExternal: (String) -> Unit = {},
    ) {
        ThreadV2TestTheme {
            Box(Modifier.requiredSize(520.dp, 400.dp)) {
                ThreadMediaSlotV2(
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

            onNodeWithTag(ThreadMediaVideoSlotTestTagV2).assertIsDisplayed()
            onNodeWithTag(ThreadMediaPlayActionTestTagV2).assertIsDisplayed()
            assertTrue(fake.requests.isEmpty(), "the element must not be composed before play")

            onNodeWithTag(ThreadMediaPlayActionTestTagV2).performClick()
            waitForIdle()

            assertEquals(1, fake.requests.size)
            assertEquals("https://h.test/uploads/clip.mp4", fake.requests.single().url)
            assertEquals(MediaKindV2.Video, fake.requests.single().kind)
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
            onNodeWithTag(ThreadMediaPlayActionTestTagV2).performClick()
            waitForIdle()

            fake.fail?.invoke("浏览器不支持这个编码")
            waitForIdle()

            onNodeWithText("浏览器不支持这个编码").assertIsDisplayed()
            onNodeWithTag(ThreadMediaErrorTestTagV2).assertIsDisplayed()
            onNodeWithTag(ThreadMediaExternalActionTestTagV2).performClick()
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

            onNodeWithTag(ThreadMediaPlayActionTestTagV2).assertDoesNotExist()
            onNodeWithText("当前平台没有内置播放器，可用系统浏览器打开这个地址。").assertIsDisplayed()
            onNodeWithTag(ThreadMediaExternalActionTestTagV2).performClick()
            waitForIdle()
        }
        assertEquals("https://h.test/uploads/clip.mp4", opened)
    }

    @Test
    fun aDecliningPlatformIsTreatedAsUnsupported() {
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(video, FakePlayback(supported = false)) }
            waitForIdle()

            onNodeWithTag(ThreadMediaPlayActionTestTagV2).assertDoesNotExist()
            onNodeWithTag(ThreadMediaExternalActionTestTagV2).assertIsDisplayed()
        }
    }

    @Test
    fun anHlsManifestNeverFakesPlayback() {
        val fake = FakePlayback()
        val stream = video.copy(url = "https://h.test/live/index.m3u8")
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(stream, fake) }
            waitForIdle()

            onNodeWithTag(ThreadMediaPlayActionTestTagV2).assertDoesNotExist()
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

            onNodeWithTag(ThreadMediaAudioSlotTestTagV2).assertIsDisplayed()
            onNodeWithText("语音").assertIsDisplayed()

            onNodeWithTag(ThreadMediaPlayActionTestTagV2).performClick()
            waitForIdle()
            assertEquals(1, fake.requests.size)
            assertEquals(MediaKindV2.Audio, fake.requests.single().kind)

            onNodeWithText("停止").performClick()
            waitForIdle()
            onNodeWithTag(ThreadMediaPlayActionTestTagV2).assertIsDisplayed()
        }
    }

    @Test
    fun audioErrorsAreSpelledOutNextToTheRow() {
        val fake = FakePlayback()
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent { Host(audio, fake) }
            waitForIdle()
            onNodeWithTag(ThreadMediaPlayActionTestTagV2).performClick()
            waitForIdle()

            fake.fail?.invoke("网络错误：无法加载媒体地址")
            waitForIdle()

            onNodeWithTag(ThreadMediaErrorTestTagV2).assertIsDisplayed()
            onNodeWithTag(ThreadMediaExternalActionTestTagV2).assertIsDisplayed()
        }
    }

    @Test
    fun imageClipsRenderNothing() {
        runSkikoComposeUiTest(size = Size(520f, 400f)) {
            setContent {
                Host(
                    clip = MediaRefV2("https://h.test/a.png", MediaKindV2.Image),
                    playback = FakePlayback(),
                )
            }
            waitForIdle()
            onNodeWithTag(ThreadMediaSlotTestTagV2).assertDoesNotExist()
        }
    }
}