package ai.saniou.thread.v2.chat

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Render proof for the Chat list and conversation at desktop and phone sizes.
 * PNGs land in `build/reports/v2-screenshots/`; assertions only require a
 * non-empty, multi-colour bitmap and never compare pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class ChatScreenshotTest {

    @Composable
    private fun ListHost(width: Int, height: Int) {
        V2TestTheme(width = width.dp, height = height.dp) {
            ChatChannelsPaneV2(
                state = testChatListState(),
                onEvent = {},
            )
        }
    }

    @Composable
    private fun ConversationHost(width: Int, height: Int) {
        V2TestTheme(width = width.dp, height = height.dp) {
            ChatConversationPaneV2(
                state = testChatConversationState(
                    composer = ChatComposerV2(text = "我来跟进发布清单"),
                ),
                onEvent = {},
                onBack = {},
            )
        }
    }

    @Test
    fun listRendersAtDesktopSize() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { ListHost(1280, 800) }
        waitForIdle()
        onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).assertExists()
        onNodeWithText("综合频道").assertExists()
        onNodeWithText("私信", substring = true).assertExists()
        onNodeWithText("站内信", substring = true).assertExists()
        writePng(
            onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).captureToImage(),
            "chat-list-desktop.png",
        )
    }

    @Test
    fun listRendersAtPhoneSize() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { ListHost(390, 844) }
        waitForIdle()
        onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).assertExists()
        onNodeWithText("综合频道").assertExists()
        writePng(
            onNodeWithTag(CHAT_CHANNELS_PAGE_TAG).captureToImage(),
            "chat-list-phone.png",
        )
    }

    @Test
    fun conversationDesktopScreenshot() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { ConversationHost(1280, 800) }
        waitForIdle()
        onNodeWithTag(CHAT_CONVERSATION_PAGE_TAG).assertExists()
        onNodeWithTag(MESSAGE_LIST_TAG).assertExists()
        onNodeWithText("上次阅读到这里").assertExists()
        val image = onNodeWithTag(CHAT_CONVERSATION_PAGE_TAG).captureToImage()
        writePng(image, "chat-desktop.png")
    }

    @Test
    fun conversationPhoneScreenshot() = runDesktopComposeUiTest(width = 390, height = 844) {
        setContent { ConversationHost(390, 844) }
        waitForIdle()
        onNodeWithTag(CHAT_CONVERSATION_PAGE_TAG).assertExists()
        onNodeWithText("上次阅读到这里").assertExists()
        val image = onNodeWithTag(CHAT_CONVERSATION_PAGE_TAG).captureToImage()
        writePng(image, "chat-phone.png")
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        var opaque = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                colors += argb
                if (argb ushr 24 != 0) opaque++
            }
        }
        assertTrue(opaque > 0, "$name is fully transparent")
        assertTrue(colors.size > 1, "$name is a flat fill; the page did not render")

        val directory = File("build/reports/v2-screenshots")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
