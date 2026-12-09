package ai.saniou.thread.feature.chat

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * Affordance gating in the member sheet, rendered from real state objects.
 *
 * Two rules are load-bearing here. Removal appears only when the channel payload carried
 * `meta.can_remove_members == true` — a `null` flag (payload reported nothing) must hide it rather
 * than guess. Rename appears only for a group DM, matching the reference client.
 */
@OptIn(ExperimentalTestApi::class)
class ChatMembersSheetTest {

    @Composable
    private fun Host(initial: ChatConversationState) {
        var state by remember { mutableStateOf(initial) }
        TestTheme(width = 1280.dp, height = 800.dp) {
            ChatMembersSheet(
                state = state,
                onEvent = { event ->
                    state = ChatConversationReducer.reduce(state, event).state
                },
            )
        }
    }

    private fun membersState(
        canRemoveMembers: Boolean?,
        isGroupDm: Boolean = false,
    ): ChatConversationState = testChatConversationState().copy(
        membersOpen = true,
        channel = testChatChannelHeader(isGroupDm = isGroupDm)
            .copy(canRemoveMembers = canRemoveMembers),
        members = listOf(
            ChatMemberV2(userId = "u2", username = "bob", name = "Bob"),
        ),
    )

    @Test
    fun removalIsOfferedOnlyWhenTheChannelReportsThePermission() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(membersState(canRemoveMembers = true)) }
            waitForIdle()

            onNodeWithText("移除").assertExists()
        }

    @Test
    fun anAbsentPermissionFlagHidesRemovalInsteadOfGuessing() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(membersState(canRemoveMembers = null)) }
            waitForIdle()

            onNodeWithText("移除").assertDoesNotExist()
        }

    @Test
    fun removalOpensAConfirmationInsteadOfFiringImmediately() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(membersState(canRemoveMembers = true)) }
            waitForIdle()

            onNodeWithText("移除").performClick()
            waitForIdle()

            onNodeWithText("移除成员？").assertExists()
            onNodeWithText("该成员会被移出频道；历史消息仍留在服务器上。").assertExists()
        }

    @Test
    fun renameIsOfferedForAGroupDmAndOpensTheNameForm() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(membersState(canRemoveMembers = null, isGroupDm = true)) }
            waitForIdle()

            onNodeWithTag(CHAT_RENAME_CHANNEL_FORM_TAG).assertDoesNotExist()
            onNodeWithText("改名").performClick()
            waitForIdle()

            onNodeWithTag(CHAT_RENAME_CHANNEL_FORM_TAG).assertExists()
        }

    @Test
    fun aPublicChannelNeverOffersRename() =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            setContent { Host(membersState(canRemoveMembers = true, isGroupDm = false)) }
            waitForIdle()

            onNodeWithText("改名").assertDoesNotExist()
        }
}
