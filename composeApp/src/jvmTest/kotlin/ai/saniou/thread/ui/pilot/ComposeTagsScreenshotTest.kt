package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.pages.compose.ComposeDraftState
import ai.saniou.thread.ui.pages.compose.ThreadComposeDependencies
import ai.saniou.thread.ui.pages.compose.ThreadComposePage
import ai.saniou.thread.ui.pages.compose.ThreadComposeTestTags
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * E8c screenshot `design-compose-tags.png`: the real composer with a restored draft that
 * carries three tags, the 添加标签 count and the 添加投票 entry on a source that declares both
 * capabilities. PNGs land in `build/reports/workspace/`.
 */
@OptIn(ExperimentalTestApi::class)
class ComposeTagsScreenshotTest {

    @Test
    fun composeTagRowOnASupportedSource() {
        lateinit var image: java.awt.image.BufferedImage
        runDesktopComposeUiTest(width = 1180, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadComposePage(
                        dependencies = ThreadComposeDependencies(
                            sourceId = "forum",
                            channelId = "5",
                            channelName = "综合版",
                            supportsPoll = true,
                            supportsTags = true,
                            onSubmit = { Result.success(Unit) },
                            onSaveDraft = {},
                            onDiscardDraft = {},
                            onCancel = {},
                            initialDraft = ComposeDraftState(
                                sourceId = "forum",
                                channelId = "5",
                                channelName = "综合版",
                                title = "分享一个超棒的开源项目",
                                body = "最近在用这个项目整理论坛内容，标签让同类主题终于能聚在一起。",
                                tags = listOf("Kotlin", "Android", "中文标签"),
                            ),
                        ),
                    )
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadComposeTestTags.Tags).assertExists()
            onNodeWithTag(ThreadComposeTestTags.tag(2)).assertExists()
            onNodeWithText("添加投票").assertExists()
            image = onNodeWithTag(ThreadComposeTestTags.Page).captureToImage().toAwtImage()
        }
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(image, "png", File(directory, "design-compose-tags.png"))
        assertTrue(image.width > 0 && image.height > 0, "the composer must render a real bitmap")
    }
}