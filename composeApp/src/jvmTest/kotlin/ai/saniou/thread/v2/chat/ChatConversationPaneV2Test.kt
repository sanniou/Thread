package ai.saniou.thread.v2.chat

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Page-level composer behaviour. The pane is stateless, so the host reduces each
 * event into its own state exactly like the store would.
 */
@OptIn(ExperimentalTestApi::class)
class ChatConversationPaneV2Test {

    @Composable
    private fun Host(initial: ChatConversationStateV2 = testChatConversationState()) {
        var state by remember { mutableStateOf(initial) }
        V2TestTheme(width = 1280.dp, height = 800.dp) {
            ChatConversationPaneV2(
                state = state,
                onEvent = { event ->
                    state = ChatConversationReducerV2.reduce(state, event).state
                },
                onBack = {},
            )
        }
    }

    @Test
    fun enterInsertsANewlineInsteadOfSending() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host() }
        waitForIdle()

        onNodeWithContentDescription("消息内容").performTextInput("hello")
        onNodeWithContentDescription("消息内容").performClick()
        onNodeWithContentDescription("消息内容").performKeyInput { pressKey(Key.Enter) }
        onNodeWithContentDescription("消息内容").performTextInput("world")
        waitForIdle()

        val text = onNodeWithContentDescription("消息内容")
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
            .text
        assertTrue(text.contains("\n"), "Enter should insert a newline, was: $text")
    }

    @Test
    fun ctrlEnterSendsTheMessage() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host() }
        waitForIdle()

        onNodeWithContentDescription("消息内容").performTextInput("hello")
        onNodeWithContentDescription("消息内容").performClick()
        onNodeWithContentDescription("消息内容").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Enter)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        onNodeWithTag(CHAT_CONVERSATION_PAGE_TAG).assertExists()
        // The reducer appended an optimistic row.
        onNodeWithTag("chat-message-local:1").assertExists()
    }

    @Test
    fun escapeCancelsEditModeBeforeNavigation() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent {
            Host(
                testChatConversationState(
                    composer = ChatComposerV2(
                        text = "收到",
                        editingId = "m3",
                        editBackup = "",
                    ),
                ),
            )
        }
        waitForIdle()
        onNodeWithContentDescription("取消编辑").assertExists()

        onNodeWithContentDescription("消息内容").performClick()
        onNodeWithContentDescription("消息内容").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()

        onNodeWithContentDescription("取消编辑").assertDoesNotExist()
    }

    @Test
    fun clickingSendAppendsAPendingRow() = runDesktopComposeUiTest(width = 1280, height = 800) {
        setContent { Host() }
        waitForIdle()

        onNodeWithContentDescription("消息内容").performTextInput("你好")
        onNodeWithTag(SEND_BUTTON_TAG).performClick()
        waitForIdle()

        onNodeWithTag("chat-message-local:1").assertExists()
    }

    @Test
    fun attachButtonIsHiddenForSourcesWithoutUploads() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        setContent { Host(testChatConversationState()) }
        waitForIdle()

        onNodeWithTag(ATTACH_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun attachPickerAndTypingLineFollowCapabilityAndServerData() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        val events = mutableListOf<ChatConversationEventV2>()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ChatConversationPaneV2(
                    state = testChatConversationState().copy(
                        attachmentsSupported = true,
                        typingPresenceSupported = true,
                        typingUsers = listOf("alice"),
                    ),
                    onEvent = { events += it },
                    onBack = {},
                )
            }
        }
        waitForIdle()

        onNodeWithTag(TYPING_LABEL_TAG).assertExists()
        onNodeWithTag(ATTACH_BUTTON_TAG).performClick()
        assertTrue(events.contains(ChatConversationEventV2.PickAttachment))
    }

    @Test
    fun uploadingAttachmentChipDisablesTheSendButton() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        setContent {
            Host(
                testChatConversationState(
                    composer = ChatComposerV2(
                        text = "看图",
                        attachments = listOf(
                            ChatPendingAttachmentV2(
                                localId = "a1",
                                fileName = "diagram.png",
                                uploading = true,
                                progressFraction = 0.4f,
                            ),
                        ),
                    ),
                ).copy(attachmentsSupported = true),
            )
        }
        waitForIdle()

        onNodeWithTag("chat-attachment-a1").assertExists()
        onNodeWithContentDescription("正在发送").assertDoesNotExist()
        onNodeWithTag(SEND_BUTTON_TAG).assertExists()
        // The send button is present but disabled while the bytes are in flight.
        onNodeWithTag(SEND_BUTTON_TAG).assertIsNotEnabled()
    }
}
