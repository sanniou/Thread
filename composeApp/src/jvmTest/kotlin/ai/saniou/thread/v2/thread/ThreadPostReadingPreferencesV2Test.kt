package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.BodyDisplayV2
import ai.saniou.coreui.v2.content.LocalBodyDisplayV2
import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.previewPosts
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
class ThreadPostReadingPreferencesV2Test {

    private val imagePost = previewPosts().first()
    private val videoPost = imagePost.copy(
        images = emptyList(),
        media = listOf(
            MediaRefV2(
                url = "https://example.test/clip.mp4",
                kind = MediaKindV2.Video,
                label = "视频",
            ),
        ),
    )

    @Test
    fun hiddenImagesKeepTheCountAndRevealPerFloor() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplayV2 provides BodyDisplayV2(showImages = false),
            ) {
                V2TestTheme {
                    ThreadPostItemV2(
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
                LocalBodyDisplayV2 provides BodyDisplayV2(showVideo = false),
            ) {
                V2TestTheme {
                    ThreadPostItemV2(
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
                LocalBodyDisplayV2 provides BodyDisplayV2(panguSpacing = true),
            ) {
                V2TestTheme {
                    ThreadPostItemV2(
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
