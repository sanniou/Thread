package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.NotificationDelivery
import ai.saniou.thread.domain.model.settings.NotificationPreferenceCategory
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.NotificationPreferencesRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

@OptIn(ExperimentalTestApi::class)
class NotificationAndOfflineSettingsTest {

    @Test
    fun notificationTogglesAndDeliveryWriteTheDocument() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val preferences = FakeNotificationPreferences()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(preferences))
            }
        }
        waitForIdle()

        onNodeWithText("通知").performClick()
        waitForIdle()
        onNodeWithText("通知设置").assertExists()
        onNodeWithText("提及").performClick()
        waitForIdle()
        assertTrue(NotificationPreferenceCategory.MENTION in preferences.state.value.disabledCategories)

        onNodeWithText("关").performClick()
        waitForIdle()
        assertEquals(NotificationDelivery.OFF, preferences.state.value.delivery)
        onNodeWithText("系统通知已关闭；收件箱仍会同步新消息并显示未读数，只是不再弹出系统提醒。")
            .assertExists()
    }

    @Test
    fun offlinePanelShowsTheRealProbeStateAndRetries() = runDesktopComposeUiTest(width = 1440, height = 900) {
        var retries = 0
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(
                    dependencies = dependencies(FakeNotificationPreferences()),
                    connectivityState = ConnectivityState(
                        status = ConnectivityStatus.OFFLINE,
                        detail = "没有可用的网络接口",
                    ),
                    onRetryConnectivity = { retries += 1 },
                )
            }
        }
        waitForIdle()

        onNodeWithText("离线模式").performClick()
        waitForIdle()
        onNodeWithText("当前离线").assertExists()
        onNodeWithText("没有可用的网络接口").assertExists()
        onNodeWithTag(OfflineTestTags.Retry).performClick()
        waitForIdle()
        assertEquals(1, retries)
    }

    private fun dependencies(preferences: NotificationPreferencesRepository) = ThreadSettingsDependencies(
        appearanceRepository = FakeAppearance(),
        settingsRepository = NoopSettings(),
        accountRepository = NoopAccounts(),
        notificationPreferencesRepository = preferences,
    )

    private class FakeNotificationPreferences : NotificationPreferencesRepository {
        val state = MutableStateFlow(NotificationPreferences.Default)
        override fun observe(): Flow<NotificationPreferences> = state
        override suspend fun save(preferences: NotificationPreferences) {
            state.value = preferences
        }
    }

    private class FakeAppearance : AppearanceRepository {
        private val state = MutableStateFlow(AppearancePreferences())
        override fun observe(): Flow<AppearancePreferences> = state
        override suspend fun save(preferences: AppearancePreferences) {
            state.value = preferences
        }

        override suspend fun reset() {
            state.value = AppearancePreferences()
        }
    }

    private class NoopSettings : SettingsRepository {
        override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) = Unit
        override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? = null
        override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType): Flow<T?> = flowOf(null)
    }

    private class NoopAccounts : AccountRepository {
        override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(emptyList())
        override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(emptyList())
        override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(null)
        override suspend fun addAccount(account: Account) = Unit
        override suspend fun updateAccount(account: Account) = Unit
        override suspend fun deleteAccount(id: String) = Unit
        override suspend fun switchAccount(sourceId: String, id: String) = Unit
    }
}
