package ai.saniou.thread.feature.thread

import ai.saniou.coreui.v2.media.LocalThreadMediaPlaybackV2
import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaPlaybackRequestV2
import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.coreui.v2.media.ThreadMediaAudioSlotTestTagV2
import ai.saniou.coreui.v2.media.ThreadMediaPlayActionTestTagV2
import ai.saniou.coreui.v2.media.ThreadMediaSlotTestTagV2
import ai.saniou.coreui.v2.media.ThreadMediaVideoSlotTestTagV2
import ai.saniou.coreui.v2.media.ThreadMediaPlaybackV2
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Reading-surface smoke: a post whose body carries a video/audio URL renders the
 * media slot, mounts the platform element only on play, and a post with no
 * clips renders none. The platform port is a fake — the JCEF element itself is a
 * manual/screenshot check, never part of unit tests.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPostMediaSmokeTest {

    private class FakePlayback : ThreadMediaPlaybackV2 {
        val requests = mutableListOf<MediaPlaybackRequestV2>()

        override fun supports(kind: MediaKindV2): Boolean = true

        @Composable
        override fun Playback(
            request: MediaPlaybackRequestV2,
            onError: (String) -> Unit,
            modifier: Modifier,
        ) {
            LaunchedEffect(request.url) { requests += request }
        }
    }

    private fun stateWithMedia(vararg clips: MediaRefV2): ThreadState {
        val base = previewThreadState()
        return base.copy(
            posts = base.posts.mapIndexed { index, post ->
                if (index != 0) {
                    post
                } else {
                    // Keep the slot inside the first screen: the smoke test is about
                    // the slot rendering, not about scrolling a long post.
                    post.copy(
                        body = "媒体",
                        images = emptyList(),
                        quote = null,
                        poll = null,
                        nestedReplies = emptyList(),
                        nestedTotal = 0,
                        media = clips.toList(),
                    )
                }
            },
        )
    }

    @Composable
    private fun Host(state: ThreadState, playback: ThreadMediaPlaybackV2) {
        TestTheme(width = 900.dp, height = 1200.dp) {
            CompositionLocalProvider(LocalThreadMediaPlaybackV2 provides playback) {
                Box(Modifier.fillMaxSize()) {
                    ThreadPage(state = state, onEvent = {})
                }
            }
        }
    }

    @Test
    fun aPostWithAVideoRendersTheVideoSlotAndMountsOnlyOnPlay() = runComposeUiTest {
        val playback = FakePlayback()
        setContent {
            Host(
                stateWithMedia(MediaRefV2("https://h.test/clip.mp4", MediaKindV2.Video)),
                playback,
            )
        }
        waitForIdle()

        onNodeWithTag(ThreadMediaVideoSlotTestTagV2).assertIsDisplayed()
        assertTrue(playback.requests.isEmpty())

        onNodeWithTag(ThreadMediaPlayActionTestTagV2).performClick()
        waitForIdle()

        assertEquals(listOf("https://h.test/clip.mp4"), playback.requests.map { it.url })
    }

    @Test
    fun aPostWithVoiceRendersTheAudioSlot() = runComposeUiTest {
        setContent {
            Host(
                stateWithMedia(MediaRefV2("https://h.test/voice.mp3", MediaKindV2.Audio, label = "语音")),
                FakePlayback(),
            )
        }
        waitForIdle()
        onNodeWithTag(ThreadMediaAudioSlotTestTagV2).assertIsDisplayed()
    }

    @Test
    fun aPostWithoutClipsRendersNoMediaSlot() = runComposeUiTest {
        setContent { Host(previewThreadState(), FakePlayback()) }
        waitForIdle()
        onNodeWithTag(ThreadMediaSlotTestTagV2).assertDoesNotExist()
    }
}