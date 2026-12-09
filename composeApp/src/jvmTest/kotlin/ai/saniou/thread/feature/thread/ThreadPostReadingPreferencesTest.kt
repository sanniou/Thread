package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.BodyDisplay
import ai.saniou.coreui.components.content.LocalBodyDisplay
import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaRef
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.previewPosts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test

/**
 * 阅读 -> 正文 is consumed by the real floor renderer, not only by the settings
 * document: hidden media keeps its count and offers a per-floor reveal, and pangu
 * reaches the body through the same composition local.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPostReadingPreferencesTest {

    private val imagePost = previewPosts().first()
    private val videoPost = imagePost.copy(
        images = emptyList(),
        media = listOf(
            MediaRef(
                url = "https://example.test/clip.mp4",
                kind = MediaKind.Video,
                label = "视频",
            ),
        ),
    )

    @Test
    fun hiddenImagesKeepTheCountAndRevealPerFloor() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplay provides BodyDisplay(showImages = false),
            ) {
                TestTheme {
                    ThreadPostItem(
                        post = imagePost,
                        state = threadState(posts = listOf(imagePost)),
                        onEvent = {},
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("thread-post-images-hidden-${imagePost.id}").assertExists()
        onNodeWithText("1 张图片已隐藏").assertExists()

        onNodeWithText("显示").performClick()
        waitForIdle()

        onNodeWithTag("thread-post-images-hidden-${imagePost.id}").assertDoesNotExist()
    }

    @Test
    fun hiddenVideoKeepsTheCountAndRevealPerFloor() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplay provides BodyDisplay(showVideo = false),
            ) {
                TestTheme {
                    ThreadPostItem(
                        post = videoPost,
                        state = threadState(posts = listOf(videoPost)),
                        onEvent = {},
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("thread-post-media-hidden-${videoPost.id}").assertExists()
        onNodeWithText("1 个视频/音频已隐藏").assertExists()

        onNodeWithText("显示").performClick()
        waitForIdle()

        onNodeWithTag("thread-post-media-hidden-${videoPost.id}").assertDoesNotExist()
    }

    @Test
    fun panguReachesTheFloorBody() = runComposeUiTest {
        val post = imagePost.copy(id = "pangu", body = "中文English中文", images = emptyList())
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplay provides BodyDisplay(panguSpacing = true),
            ) {
                TestTheme {
                    ThreadPostItem(
                        post = post,
                        state = threadState(posts = listOf(post)),
                        onEvent = {},
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithText("中文 English 中文").assertExists()
    }
}
