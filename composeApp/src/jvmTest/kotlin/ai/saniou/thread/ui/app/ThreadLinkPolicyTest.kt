package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.links.LinkOpenChoice
import ai.saniou.thread.feature.links.LinkOpenPreference
import ai.saniou.thread.feature.links.LinkPolicyController
import ai.saniou.thread.feature.links.LinkPolicySettingsKeys
import ai.saniou.thread.feature.links.LinkRules
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * The link policy over the real [LinkPolicyController] + `LinkPolicyStore` and an in-memory
 * settings document: the confirm sheet, the blocked variant, and the persisted preference
 * all go through the real reducer/effect path rather than a fake sheet callback.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadLinkPolicyTest {

    @Test
    fun aNormalLinkUnderAskRaisesTheSheetAndInAppOpensTheBrowserRoute() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val settings = RecordingSettings()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val openedExternal = mutableListOf<String>()
            val controller = LinkPolicyController(
                settings = settings,
                scope = scope,
                openExternal = { openedExternal += it },
            )
            controller.start()
            val openedInApp = mutableListOf<String>()

            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    PolicyHost(controller = controller, onInApp = { openedInApp += it })
                }
            }
            waitForIdle()

            controller.request("https://other.test/t/1")
            waitForIdle()

            onNodeWithTag(LINK_CONFIRM_SHEET_TAG).assertExists()
            onNodeWithText("打开外部链接？").assertExists()
            onNodeWithTag(LINK_CONFIRM_OPEN_IN_APP_TAG).performClick()
            waitForIdle()

            assertEquals(listOf("https://other.test/t/1"), openedInApp)
            assertTrue(openedExternal.isEmpty(), "in-app must not hand the link to the OS handler")
            onNodeWithTag(LINK_CONFIRM_SHEET_TAG).assertDoesNotExist()
            scope.cancel()
        }

    @Test
    fun aBlockedRuleShowsOnlyCancelAndOpensNothing() = runDesktopComposeUiTest(width = 1000, height = 800) {
        val settings = RecordingSettings(
            mutableMapOf(LinkPolicySettingsKeys.Rules to LinkRules(blocked = listOf("evil.test"))),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val openedExternal = mutableListOf<String>()
        val controller = LinkPolicyController(
            settings = settings,
            scope = scope,
            openExternal = { openedExternal += it },
        )
        controller.start()
        val openedInApp = mutableListOf<String>()

        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PolicyHost(controller = controller, onInApp = { openedInApp += it })
            }
        }
        waitForIdle()

        controller.request("https://evil.test/phish")
        waitForIdle()

        onNodeWithTag(LINK_BLOCKED_SHEET_TAG).assertExists()
        onNodeWithText("已阻止此链接").assertExists()
        onNodeWithTag(LINK_CONFIRM_OPEN_IN_APP_TAG).assertDoesNotExist()
        onNodeWithTag(LINK_CONFIRM_OPEN_SYSTEM_TAG).assertDoesNotExist()
        onNodeWithTag(LINK_CONFIRM_REMEMBER_TAG).assertDoesNotExist()

        onNodeWithText("取消").performClick()
        waitForIdle()

        onNodeWithTag(LINK_BLOCKED_SHEET_TAG).assertDoesNotExist()
        assertTrue(openedExternal.isEmpty(), "a blocked link must never open externally")
        assertTrue(openedInApp.isEmpty(), "a blocked link must never open in-app")
        scope.cancel()
    }

    @Test
    fun rememberingInAppPersistsThePreferenceAndOpensThePendingLink() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val settings = RecordingSettings()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val controller = LinkPolicyController(
                settings = settings,
                scope = scope,
                openExternal = {},
            )
            controller.start()
            val openedInApp = mutableListOf<String>()

            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    PolicyHost(controller = controller, onInApp = { openedInApp += it })
                }
            }
            waitForIdle()

            controller.request("https://other.test/t/1")
            waitForIdle()
            onNodeWithTag(LINK_CONFIRM_REMEMBER_TAG).performClick()
            waitForIdle()

            assertEquals(
                LinkOpenPreference.InApp,
                settings.values[LinkPolicySettingsKeys.Preference],
            )
            assertEquals(LinkOpenPreference.InApp, controller.state.value.preference)
            assertEquals(listOf("https://other.test/t/1"), openedInApp)
            scope.cancel()
        }

    @Test
    fun aRememberedPreferenceOpensASecondLinkWithoutAsking() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val settings = RecordingSettings(
                mutableMapOf(LinkPolicySettingsKeys.Preference to LinkOpenPreference.InApp),
            )
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val controller = LinkPolicyController(settings = settings, scope = scope, openExternal = {})
            controller.start()
            val openedInApp = mutableListOf<String>()

            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    PolicyHost(controller = controller, onInApp = { openedInApp += it })
                }
            }
            waitForIdle()

            controller.request("https://other.test/t/2")
            waitForIdle()

            onNodeWithTag(LINK_CONFIRM_SHEET_TAG).assertDoesNotExist()
            assertEquals(listOf("https://other.test/t/2"), openedInApp)
            scope.cancel()
        }
}

/**
 * Wires the host the way the workspace does: the controller's `inAppRequest` is collected
 * and consumed by the shell (there it sets the browser surface; here it records the URL).
 */
@Composable
private fun PolicyHost(controller: LinkPolicyController, onInApp: (String) -> Unit) {
    val request by controller.inAppRequest.collectAsState()
    LaunchedEffect(request) {
        val url = request ?: return@LaunchedEffect
        onInApp(url)
        controller.consumeInAppRequest()
    }
    ThreadLinkPolicyHost(controller = controller)
}

/** Minimal in-memory [SettingsRepository]; only the link keys are ever touched. */
private class RecordingSettings(
    val values: MutableMap<String, Any> = mutableMapOf(),
) : SettingsRepository {
    private val revision = MutableStateFlow(0)

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        if (value == null) values.remove(key) else values[key] = value
        revision.value += 1
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        revision.map { values[key] as T? }
}
