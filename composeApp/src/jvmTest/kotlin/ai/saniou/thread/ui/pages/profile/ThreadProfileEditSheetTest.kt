package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 编辑资料 sheet edits nickname/signature/avatar, but the source's write is a whole
 * profile document. The loaded sex/birthday the sheet does not render must ride through the
 * submitted values; sending `0` for them wipes what the legacy profile page set.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadProfileEditSheetTest {

    @Test
    fun savingANicknameCarriesTheLoadedSexAndBirthday() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            var submitted: ThreadProfileEditValues? = null
            val support = ThreadProfileEditSupport(
                nickname = "旧昵称",
                signature = "旧签名",
                sex = 2,
                birthdayTimeSec = 1_700_000_000L,
                save = { values ->
                    submitted = values
                    Result.success("资料已更新")
                },
            )
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    ThreadProfileEditSheet(
                        support = support,
                        onDismiss = {},
                        onSaved = {},
                    )
                }
            }
            waitForIdle()

            onNodeWithTag(ThreadProfileEditTestTags.Save).performClick()
            waitForIdle()

            assertEquals("旧昵称", submitted?.nickname)
            assertEquals(2, submitted?.sex)
            assertEquals(1_700_000_000L, submitted?.birthdayTimeSec)
        }
}
