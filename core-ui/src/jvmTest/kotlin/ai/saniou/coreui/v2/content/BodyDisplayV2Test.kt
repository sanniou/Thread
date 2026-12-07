package ai.saniou.coreui.v2.content

import ai.saniou.coreui.v2.ThreadV2TestTheme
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
class BodyDisplayV2Test {

    @Test
    fun panguSpacingIsAppliedToTheRenderedBody() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplayV2 provides BodyDisplayV2(panguSpacing = true),
            ) {
                ThreadV2TestTheme {
                    ThreadRichBodyV2(source = "中文English中文")
                }
            }
        }
        onNodeWithText("中文 English 中文").assertExists()
    }

    @Test
    fun linkPreviewOffKeepsTheLinkAndDropsTheCard() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(
                LocalBodyDisplayV2 provides BodyDisplayV2(showLinkPreviews = false),
            ) {
                ThreadV2TestTheme {
                    ThreadRichBodyV2(source = ONEOBOX)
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
            ThreadV2TestTheme {
                ThreadRichBodyV2(source = ONEOBOX)
            }
        }
        onNodeWithText("示例标题").assertExists()
        onNodeWithText("卡片描述").assertExists()
    }

    @Test
    fun everyEmojiSizeMapsToItsRealPlaceholder() {
        assertEquals(14.sp, inlineEmojiPlaceholderV2(BodyEmojiSizeV2.Small).width)
        assertEquals(18.sp, inlineEmojiPlaceholderV2(BodyEmojiSizeV2.Normal).width)
        assertEquals(24.sp, inlineEmojiPlaceholderV2(BodyEmojiSizeV2.Large).width)
        // The height follows the width, so an emoji is a square inline box.
        assertEquals(
            inlineEmojiPlaceholderV2(BodyEmojiSizeV2.Large).width,
            inlineEmojiPlaceholderV2(BodyEmojiSizeV2.Large).height,
        )
    }

    private companion object {
        const val ONEOBOX =
            "<aside class=\"onebox\"><h3>示例标题</h3><p>卡片描述</p>" +
                "<a href=\"https://example.com/x\">x</a></aside>"
    }
}
