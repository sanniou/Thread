package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PmParticipantsSheetV2SmokeTest {

    @Test
    fun sheetListsRealRecipientsAndAsksBeforeRemoving() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        val events = mutableListOf<PmParticipantsEventV2>()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                PmParticipantsSheetV2(
                    state = PmParticipantsStateV2(
                        topicId = "300",
                        open = true,
                        participants = listOf(
                            PmParticipantV2(userId = "2", username = "bob", name = "Bob"),
                        ),
                    ),
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(PM_PARTICIPANTS_SHEET_TAG).assertExists()
        onNodeWithText("Bob").assertExists()
        onNodeWithContentDescription("移除参与者 bob").performClick()
        waitForIdle()

        assertTrue(
            events.contains(PmParticipantsEventV2.RequestRemove("bob")),
            "removal must start with a confirmation request, was: $events",
        )
    }

    @Test
    fun confirmationShowsTheTargetAndItsDestructiveAction() = runDesktopComposeUiTest(
        width = 1280,
        height = 800,
    ) {
        val events = mutableListOf<PmParticipantsEventV2>()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                PmParticipantsSheetV2(
                    state = PmParticipantsStateV2(
                        topicId = "300",
                        open = true,
                        participants = listOf(
                            PmParticipantV2(userId = "2", username = "bob", name = "Bob"),
                        ),
                        confirmRemove = "bob",
                    ),
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithText("将 @bob 从这条私信移除？").assertExists()
        onNodeWithText("移除").performClick()
        waitForIdle()

        assertTrue(events.contains(PmParticipantsEventV2.ConfirmRemove))
    }
}
