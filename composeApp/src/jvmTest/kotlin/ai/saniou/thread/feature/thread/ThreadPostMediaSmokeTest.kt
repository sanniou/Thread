package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.media.LocalThreadMediaPlayback
import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaPlaybackRequest
import ai.saniou.coreui.components.media.MediaRef
import ai.saniou.coreui.components.media.ThreadMediaAudioSlotTestTag
import ai.saniou.coreui.components.media.ThreadMediaPlayActionTestTag
import ai.saniou.coreui.components.media.ThreadMediaSlotTestTag
import ai.saniou.coreui.components.media.ThreadMediaVideoSlotTestTag
import ai.saniou.coreui.components.media.ThreadMediaPlayback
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

    private class FakePlayback : ThreadMediaPlayback {
        val requests = mutableListOf<MediaPlaybackRequest>()

        override fun supports(kind: MediaKind): Boolean = true

        @Composable
        override fun Playback(
            request: MediaPlaybackRequest,
            onError: (String) -> Unit,
            modifier: Modifier,
        ) {
            LaunchedEffect(request.url) { requests += request }
        }
    }

    private fun stateWithMedia(vararg clips: MediaRef): ThreadState {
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
    private fun Host(state: ThreadState, playback: ThreadMediaPlayback) {
        TestTheme(width = 900.dp, height = 1200.dp) {
            CompositionLocalProvider(LocalThreadMediaPlayback provides playback) {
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
                stateWithMedia(MediaRef("https://h.test/clip.mp4", MediaKind.Video)),
                playback,
            )
        }
        waitForIdle()

        onNodeWithTag(ThreadMediaVideoSlotTestTag).assertIsDisplayed()
        assertTrue(playback.requests.isEmpty())

        onNodeWithTag(ThreadMediaPlayActionTestTag).performClick()
        waitForIdle()

        assertEquals(listOf("https://h.test/clip.mp4"), playback.requests.map { it.url })
    }

    @Test
    fun aPostWithVoiceRendersTheAudioSlot() = runComposeUiTest {
        setContent {
            Host(
                stateWithMedia(MediaRef("https://h.test/voice.mp3", MediaKind.Audio, label = "语音")),
                FakePlayback(),
            )
        }
        waitForIdle()
        onNodeWithTag(ThreadMediaAudioSlotTestTag).assertIsDisplayed()
    }

    @Test
    fun aPostWithoutClipsRendersNoMediaSlot() = runComposeUiTest {
        setContent { Host(previewThreadState(), FakePlayback()) }
        waitForIdle()
        onNodeWithTag(ThreadMediaSlotTestTag).assertDoesNotExist()
    }
}