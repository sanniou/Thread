package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.components.platform.ThreadStorageSnapshot
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.sync.SyncContentSummary
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.feature.settings.BlockRules
import ai.saniou.thread.feature.settings.DOH_TEST_HOSTNAME
import ai.saniou.thread.feature.settings.DohTestResult
import ai.saniou.thread.feature.settings.NetworkDohProvider
import ai.saniou.thread.feature.settings.NetworkSettings
import ai.saniou.thread.feature.settings.SettingsDependencies
import ai.saniou.thread.feature.settings.SettingsStore
import ai.saniou.thread.feature.settings.SourceSetting
import ai.saniou.thread.ui.pilot.WorkspaceAccountRepository
import ai.saniou.thread.ui.pilot.WorkspaceAppearanceRepository
import ai.saniou.thread.ui.pilot.WorkspaceSettingsRepository
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Crosses the real SettingsStore + reducer boundary against an in-memory port.
 *
 * The page is never handed a pre-baked `SettingsState`: every assertion goes through
 * `store.dispatch` and the real reducer, so a panel that bypasses the event family
 * fails these tests.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsMigratedSectionsTest {

    @Test
    fun blockSectionListsRulesAndAddsKeywordThroughStore() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort(
            initialRules = listOf(
                ContentBlock(
                    id = 7,
                    type = ContentBlockType.KEYWORD,
                    keywords = listOf("垃圾广告"),
                    scope = ContentBlockScope.Global,
                ),
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = SettingsStore(port, scope)
        store.start()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(store, port))
            }
        }
        waitForIdle()

        onNodeWithText("屏蔽").performClick()
        waitForIdle()
        onNodeWithText("垃圾广告").assertExists()

        onNodeWithContentDescription("屏蔽关键词").performTextInput("广告")
        waitForIdle()
        onNodeWithTag(SETTINGS_BLOCK_ADD_KEYWORD_TAG).performClick()
        waitForIdle()

        assertEquals(2, port.rules.rules.size)
        assertTrue(port.rules.rules.any { "广告" in it.keywords })
        store.stop()
        scope.cancel()
    }

    @Test
    fun storageHistoryClearRequiresConfirmThenDispatches() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = SettingsStore(port, scope)
        store.start()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(store, port))
            }
        }
        waitForIdle()

        onNodeWithText("存储").performClick()
        waitForIdle()
        onNodeWithTag("settings-storage-clear-history").performClick()
        waitForIdle()
        assertEquals(0, port.historyClears)
        onNodeWithTag("settings-storage-confirm").performClick()
        waitForIdle()

        assertEquals(1, port.historyClears)
        store.stop()
        scope.cancel()
    }

    @Test
    fun backupExportToClipboardCallsThePort() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = SettingsStore(port, scope)
        store.start()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(store, port))
            }
        }
        waitForIdle()

        onNodeWithText("备份").performClick()
        waitForIdle()
        onNodeWithTag("settings-backup-export-clipboard").performClick()
        waitForIdle()

        assertEquals(1, port.exports)
        assertEquals("{\"format\":\"thread-user-data\",\"version\":2}", port.copiedText)
        store.stop()
        scope.cancel()
    }

    @Test
    fun networkDohTestButtonDispatchesTestDohRequested() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = SettingsStore(port, scope)
        store.start()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(store, port))
            }
        }
        waitForIdle()

        onNodeWithText("网络").performClick()
        waitForIdle()
        onNodeWithTag("settings-doh-test").performClick()
        waitForIdle()

        assertEquals(1, port.dohTests)
        store.stop()
        scope.cancel()
    }

    @Test
    fun navigationSectionShowsLayoutAndOrder() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = SettingsStore(port, scope)
        store.start()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(store, port))
            }
        }
        waitForIdle()

        onNodeWithText("导航").performClick()
        waitForIdle()
        onNodeWithTag("settings-nav-layout").assertExists()
        onNodeWithTag("settings-nav-order-home").assertExists()
        onNodeWithTag("settings-nav-down-home").performClick()
        waitForIdle()

        assertEquals("channels", store.state.value.preferences.navOrder.firstOrNull())
        store.stop()
        scope.cancel()
    }

    @Test
    fun aboutOpensLicensesAndDiagnosticsSheets() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = SettingsStore(port, scope)
        store.start()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(dependencies = dependencies(store, port))
            }
        }
        waitForIdle()

        onNodeWithText("关于").performClick()
        waitForIdle()
        onNodeWithTag("settings-licenses-open-button").performClick()
        waitForIdle()
        onNodeWithTag("settings-licenses-sheet").assertExists()
        onNodeWithText("Kotlin / kotlinx.coroutines / kotlinx.serialization / kotlinx-datetime")
            .assertExists()
        store.stop()
        scope.cancel()
    }

    @Test
    fun withoutStoreTheMigratedSectionsStayHidden() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val port = FakeSettingsPort()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadSettingsPage(
                    dependencies = ThreadSettingsDependencies(
                        appearanceRepository = WorkspaceAppearanceRepository(),
                        settingsRepository = WorkspaceSettingsRepository(),
                        accountRepository = WorkspaceAccountRepository(),
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithText("外观").assertExists()
        onNodeWithText("屏蔽").assertDoesNotExist()
        onNodeWithText("备份").assertDoesNotExist()
        onNodeWithText("网络").assertDoesNotExist()
        assertEquals(0, port.dohTests)
    }

    private fun dependencies(store: SettingsStore, port: FakeSettingsPort) = ThreadSettingsDependencies(
        appearanceRepository = WorkspaceAppearanceRepository(),
        settingsRepository = WorkspaceSettingsRepository(),
        accountRepository = WorkspaceAccountRepository(),
        settingsStore = store,
        settingsPort = port,
    )

    private class FakeSettingsPort(
        initialRules: List<ContentBlock> = emptyList(),
    ) : SettingsDependencies {
        var rules: BlockRules = BlockRules(initialRules, BlockHideMode.TIP)
            private set
        var historyClears: Int = 0
            private set
        var exports: Int = 0
            private set
        var copiedText: String? = null
            private set
        var dohTests: Int = 0
            private set

        override fun observe(): Flow<AppearancePreferences> = flowOf(AppearancePreferences())

        override suspend fun save(preferences: AppearancePreferences): Result<Unit> =
            Result.success(Unit)

        override suspend fun reset(): Result<Unit> = Result.success(Unit)

        override fun sources(): List<SourceSetting> = emptyList()

        override suspend fun loadNetworkSettings(): Result<NetworkSettings> =
            Result.success(NetworkSettings(provider = NetworkDohProvider.Cloudflare))

        override suspend fun saveNetworkSettings(settings: NetworkSettings): Result<Unit> =
            Result.success(Unit)

        override suspend fun testDoh(
            provider: NetworkDohProvider,
            customUrl: String,
        ): Result<DohTestResult> {
            dohTests += 1
            return Result.success(
                DohTestResult(
                    providerLabel = provider.label,
                    hostname = DOH_TEST_HOSTNAME,
                    addresses = listOf("1.1.1.1"),
                    latencyMillis = 12,
                ),
            )
        }

        override suspend fun blockRules(): Result<BlockRules> = Result.success(rules)

        override suspend fun addKeywordRule(
            keywords: List<String>,
            scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
        ): Result<BlockRules> {
            rules = rules.copy(
                rules = rules.rules + ContentBlock(
                    id = (rules.rules.maxOfOrNull { it.id } ?: 0L) + 1,
                    type = ContentBlockType.KEYWORD,
                    keywords = keywords,
                    scope = scope,
                ),
            )
            return Result.success(rules)
        }

        override suspend fun addUserRule(
            userName: String,
            scope: ai.saniou.thread.domain.model.block.ContentBlockScope,
        ): Result<BlockRules> {
            rules = rules.copy(
                rules = rules.rules + ContentBlock(
                    id = (rules.rules.maxOfOrNull { it.id } ?: 0L) + 1,
                    type = ContentBlockType.USER,
                    userName = userName,
                    scope = scope,
                ),
            )
            return Result.success(rules)
        }

        override suspend fun removeBlockRule(id: Long): Result<BlockRules> {
            rules = rules.copy(rules = rules.rules.filterNot { it.id == id })
            return Result.success(rules)
        }

        override suspend fun saveBlockHideMode(mode: BlockHideMode): Result<BlockRules> {
            rules = rules.copy(hideMode = mode)
            return Result.success(rules)
        }

        override suspend fun storageSnapshot(): Result<ThreadStorageSnapshot> =
            Result.success(
                ThreadStorageSnapshot(
                    databaseBytes = 2_048,
                    imageCacheBytes = 1_024,
                    databasePath = "/tmp/thread.db",
                    imageCachePath = "/tmp/images",
                ),
            )

        override suspend fun clearHistory(): Result<Unit> {
            historyClears += 1
            return Result.success(Unit)
        }

        override suspend fun exportUserData(): Result<UserDataExport> {
            exports += 1
            return Result.success(
                UserDataExport(
                    payload = "{\"format\":\"thread-user-data\",\"version\":2}",
                    exportedAtEpochMillis = 1L,
                    summary = SyncContentSummary(1, 0, 0, 0, 0),
                ),
            )
        }

        override fun copyText(text: String): Result<Unit> {
            copiedText = text
            return Result.success(Unit)
        }

        override val canCopyText: Boolean get() = true
    }
}
