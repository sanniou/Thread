package ai.saniou.coreui.components.content

import ai.saniou.coreui.components.ThreadTestTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reading -> 正文 preferences are consumed by the one shared body renderer, so a
 * change here is visible on the thread floor, the tree, search hits and the
 * composer preview at once. These tests pin the three rendered effects.
 */
@OptIn(ExperimentalTestApi::class)
class BodyDisplayTest {

    @Test
    fun panguSpacingIsAppliedToTheRenderedBody() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplay provides BodyDisplay(panguSpacing = true),
            ) {
                ThreadTestTheme {
                    ThreadRichBody(source = "中文English中文")
                }
            }
        }
        onNodeWithText("中文 English 中文").assertExists()
    }

    @Test
    fun linkPreviewOffKeepsTheLinkAndDropsTheCard() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplay provides BodyDisplay(showLinkPreviews = false),
            ) {
                ThreadTestTheme {
                    ThreadRichBody(source = ONEOBOX)
                }
            }
        }
        onNodeWithText("示例标题").assertExists()
        onNodeWithText("example.com").assertExists()
        // The card-only description is gone; the URL itself was never dropped.
        onNodeWithText("卡片描述").assertDoesNotExist()
    }

    @Test
    fun linkPreviewOnRendersTheCard() = runComposeUiTest {
        setContent {
            ThreadTestTheme {
                ThreadRichBody(source = ONEOBOX)
            }
        }
        onNodeWithText("示例标题").assertExists()
        onNodeWithText("卡片描述").assertExists()
    }

    @Test
    fun everyEmojiSizeMapsToItsRealPlaceholder() {
        assertEquals(14.sp, inlineEmojiPlaceholder(BodyEmojiSize.Small).width)
        assertEquals(18.sp, inlineEmojiPlaceholder(BodyEmojiSize.Normal).width)
        assertEquals(24.sp, inlineEmojiPlaceholder(BodyEmojiSize.Large).width)
        // The height follows the width, so an emoji is a square inline box.
        assertEquals(
            inlineEmojiPlaceholder(BodyEmojiSize.Large).width,
            inlineEmojiPlaceholder(BodyEmojiSize.Large).height,
        )
    }

    private companion object {
        const val ONEOBOX =
            "<aside class=\"onebox\"><h3>示例标题</h3><p>卡片描述</p>" +
                "<a href=\"https://example.com/x\">x</a></aside>"
    }
}
