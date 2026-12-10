package ai.saniou.thread.ui.pages.account

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.ui.pilot.E11AccountRepository
import ai.saniou.thread.ui.pilot.E11SourceRepository
import ai.saniou.thread.ui.pilot.e11Account
import ai.saniou.thread.ui.pilot.e11Registry
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The login form must mask its credential end-to-end: bullets on screen and in the
 * accessibility tree, but the untouched password at the repository boundary.
 *
 * The regression was visual only: `LoginField` carried no secret flag, so 密码 rendered
 * its text verbatim in the UI and in the shipped board screenshot.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadLoginSecretFieldTest {

    private class RecordingLoginRepository : LoginRepository {
        var received: Map<String, String>? = null

        override suspend fun login(sourceId: String, inputs: Map<String, String>): Account {
            received = inputs
            return e11Account(sourceId, inputs["username"].orEmpty(), "42")
        }
    }

    @Test
    fun passwordIsMaskedYetSubmittedVerbatim() {
        val repository = RecordingLoginRepository()
        runDesktopComposeUiTest(width = 1280, height = 760) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(Modifier.fillMaxSize().background(ThreadTheme.colors.canvas)) {
                        ThreadLoginPage(loginDependencies(repository))
                    }
                }
            }
            waitForIdle()

            typeInto(this, "用户名", "alice")
            typeInto(this, "密码", "s3cret")

            // Bullets are the painted content, and the node is flagged as a password.
            onNodeWithContentDescription("密码")
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
                .assertTextEquals("••••••")

            onNodeWithText("登录").performClick()
            waitForIdle()

            assertEquals("alice", repository.received?.get("username"))
            assertEquals(
                "s3cret",
                repository.received?.get("password"),
                "masking is presentation only; the real password must reach the repository",
            )
        }
    }

    private fun loginDependencies(repository: LoginRepository) = ThreadLoginDependencies(
        loginRepository = repository,
        accountRepository = E11AccountRepository(),
        connectorRegistry = e11Registry(),
        sourceRepository = E11SourceRepository(),
        preferredSourceId = "discourse",
    )

    private fun typeInto(test: ComposeUiTest, label: String, text: String) {
        test.onNodeWithContentDescription(label).performTextInput(text)
        test.waitForIdle()
    }
}
