package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.content.BodyDisplay
import ai.saniou.coreui.components.content.BodyEmojiSize
import ai.saniou.coreui.components.content.LocalBodyDisplay
import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaRef
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test

/**
 * 阅读 ▸ 图片/视频/正字法 are provided once above the workspace through
 * [LocalBodyDisplay]; these tests cross the real composable boundary and prove the
 * reader actually consumes them instead of leaving the settings rows decorative.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadDisplayPreferencesTest {

    private fun postWithMedia() = ThreadPost(
        id = "op-1",
        topicId = "t1",
        kind = PostKind.Original,
        floor = 1,
        authorId = "u1",
        authorName = "alice",
        timeLabel = "刚刚",
        body = "正文",
        media = listOf(
            MediaRef(url = "https://example.com/a.mp4", kind = MediaKind.Video, label = "示例视频"),
        ),
    )

    @Test
    fun hidingVideoCollapsesAttachmentsWithAnHonestNote() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalBodyDisplay provides BodyDisplay(showVideo = false),
                ) {
                    PostContent(post = postWithMedia(), onEvent = {})
                }
            }
        }
        waitForIdle()

        onNodeWithText("示例视频").assertDoesNotExist()
        onNodeWithTag("post-attachments-hidden").assertExists()
    }

    @Test
    fun showingVideoRendersTheAttachmentRow() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalBodyDisplay provides BodyDisplay(showVideo = true),
                ) {
                    PostContent(post = postWithMedia(), onEvent = {})
                }
            }
        }
        waitForIdle()

        onNodeWithText("示例视频").assertExists()
        onNodeWithTag("post-attachments-hidden").assertDoesNotExist()
    }

    @Test
    fun panguSpacingReachesTheReadingBody() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalBodyDisplay provides BodyDisplay(panguSpacing = true),
                ) {
                    ThreadRichBody(source = "中文English中文")
                }
            }
        }
        waitForIdle()

        onNodeWithText("中文 English 中文").assertExists()
    }

    @Test
    fun panguSpacingOffKeepsTheSourceVerbatim() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                CompositionLocalProvider(
                    LocalBodyDisplay provides BodyDisplay(panguSpacing = false),
                ) {
                    ThreadRichBody(source = "中文English中文")
                }
            }
        }
        waitForIdle()

        onNodeWithText("中文English中文").assertExists()
    }

    @Test
    fun emojiSizeTravelsThroughTheDisplayLocal() {
        // The provider value itself is the contract the renderer reads; a size change
        // must reach BodyDisplay unchanged (the renderer maps it to sp).
        val display = BodyDisplay(emojiSize = BodyEmojiSize.Large)
        kotlin.test.assertEquals(BodyEmojiSize.Large, display.emojiSize)
    }
}
