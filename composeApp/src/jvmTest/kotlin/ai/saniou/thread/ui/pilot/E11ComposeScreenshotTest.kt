package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.ui.pages.compose.ComposeDraftState
import ai.saniou.thread.ui.pages.compose.ThreadComposeDependencies
import ai.saniou.thread.ui.pages.compose.ThreadComposePage
import ai.saniou.thread.ui.pages.compose.ThreadComposeTestTags
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * E11: 富文本发帖 with the three insertions the board shows at once — 表情 strip open,
 * 添加标签 chips restored from a draft, and the poll builder filled in.
 *
 * Every value is real state: the draft is seeded through `initialDraft`, the emoji strip is
 * opened by clicking the toolbar's own 插入表情 key, and the poll is a valid
 * `PostPollDraft`. Nothing is painted that the page could not publish.
 */
@OptIn(ExperimentalTestApi::class)
class E11ComposeScreenshotTest {

    @Test
    fun richComposerWithPollTagsAndEmoji() {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 1350) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e11-compose-root"),
                    ) {
                        ThreadComposePage(
                            dependencies = ThreadComposeDependencies(
                                sourceId = "discourse",
                                channelId = "ch1",
                                channelName = "技术交流",
                                supportsPoll = true,
                                supportsTags = true,
                                onSubmit = { Result.success(Unit) },
                                onSaveDraft = {},
                                onDiscardDraft = {},
                                onCancel = {},
                                pickAttachment = { null },
                                maxAttachments = 3,
                                initialDraft = ComposeDraftState(
                                    sourceId = "discourse",
                                    channelId = "ch1",
                                    channelName = "技术交流",
                                    title = "分享一个超棒的开源项目",
                                    body = "最近在用这个项目整理论坛内容，标签让同类主题终于能聚在一起。" +
                                        "顺手做了个投票，想看看大家平时都用什么工具 👍",
                                    tags = listOf("Kotlin", "Android", "中文标签"),
                                    attachments = listOf(
                                        PostAttachment(
                                            fileName = "screenshot.png",
                                            bytes = ByteArray(184_320),
                                            contentType = "image/png",
                                        ),
                                    ),
                                    poll = PostPollDraft(
                                        question = "你更喜欢哪款邮件工具？",
                                        options = listOf("Thunderbird", "Evolution", "其他"),
                                        multiple = false,
                                    ),
                                ),
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.Tags).assertExists()
            onNodeWithTag(ThreadComposeTestTags.tag(2)).assertExists()
            onNodeWithTag(ThreadComposeTestTags.Poll).assertExists()
            onNodeWithTag(ThreadComposeTestTags.PollQuestion).assertExists()
            // The emoji strip is opened through the toolbar's own key, so the panel shows the
            // twelve real Unicode choices the page inserts, not a painted mock.
            onNodeWithContentDescription("插入表情").performClick()
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.Emoji).assertExists()
            onNodeWithContentDescription("插入表情 🎉").assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag(ThreadComposeTestTags.Page).captureToImage().toAwtImage()
        }
        assertEquals(1180, image.width, "the composer must be captured at its real width")
        writeE11Board(image, "design-compose-rich.png")
    }
}
