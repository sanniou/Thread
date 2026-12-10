package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.settings.NotificationDelivery
import ai.saniou.thread.domain.model.settings.NotificationPreferenceCategory
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.repository.NotificationPreferencesRepository
import ai.saniou.thread.ui.pages.account.ThreadLoginDependencies
import ai.saniou.thread.ui.pages.account.ThreadLoginPage
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import ai.saniou.thread.ui.pages.sources.ThreadSourcesDependencies
import ai.saniou.thread.ui.pages.sources.ThreadSourcesPage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * E11, panel group 1: the four account/source surfaces plus the two settings sections that
 * only have an honest limited state.
 *
 * Each panel mounts the production page. 通知设置 and 扩展与插件 are photographed exactly as
 * they ship — one says there is no per-category switch on this device, the other lists the
 * capabilities each registered connector really declares — so the board cannot show a toggle
 * the app does not have.
 */
@OptIn(ExperimentalTestApi::class)
class E11AccountSourceScreenshotTest {

    @Test
    fun loginPage() {
        val (panel, gutter) = shoot("e11-login-root", width = 1280, height = 760) {
            ThreadLoginPage(
                dependencies = ThreadLoginDependencies(
                    loginRepository = E11LoginRepository(),
                    accountRepository = E11AccountRepository(),
                    connectorRegistry = e11Registry(),
                    sourceRepository = E11SourceRepository(),
                    preferredSourceId = "discourse",
                ),
            )
        }
        // The form is data-driven: two required fields from the strategy, plus the remember row.
        val board = stitchPanels(panel, gutterColor = gutter)
        writeE11Board(board, "design-login.png")
    }

    /**
     * 扫码登录 and the three third-party marks have no endpoint in this build. Both answer
     * "尚未接入" instead of opening a fake flow, which is the honest limited state the board's
     * panel cannot show but the app must keep.
     */
    @Test
    fun loginScanTabAndProvidersAreHonestAboutBeingUnwired() {
        runDesktopComposeUiTest(width = 1280, height = 760) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(Modifier.fillMaxSize().background(ThreadTheme.colors.canvas)) {
                        ThreadLoginPage(
                            dependencies = ThreadLoginDependencies(
                                loginRepository = E11LoginRepository(),
                                accountRepository = E11AccountRepository(),
                                connectorRegistry = e11Registry(),
                                sourceRepository = E11SourceRepository(),
                                preferredSourceId = "discourse",
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText("扫码登录").performClick()
            waitForIdle()
            onNodeWithText(
                "扫码登录尚未接入：桌面端还没有二维码通道，请使用账号登录。",
            ).assertExists()

            // A provider click reports the gap; it never opens an OAuth flow.
            onNodeWithText("账号登录").performClick()
            waitForIdle()
            onNodeWithContentDescription("GitHub 登录（尚未接入）").performClick()
            waitForIdle()
            onNodeWithText("GitHub 登录尚未接入：当前只能使用站点自己的凭据登录。").assertExists()
        }
    }

    @Test
    fun sourcesConnectionManagement() {
        val (panel, gutter) = shoot("e11-sources-root", width = 1180, height = 720) {
            ThreadSourcesPage(
                dependencies = ThreadSourcesDependencies(
                    sourceRepository = E11SourceRepository(),
                    accountRepository = E11AccountRepository(),
                    connectorRegistry = e11Registry(),
                    onManageSource = {},
                    onOpenLogin = {},
                ),
            )
        }
        val board = stitchPanels(panel, gutterColor = gutter)
        writeE11Board(board, "design-sources.png")
    }

    @Test
    fun accountSecurity() {
        val (panel, gutter) = shoot("e11-account-root", width = 1180, height = 900, section = "账号") {
            ThreadSettingsPage(
                dependencies = ThreadSettingsDependencies(
                    appearanceRepository = WorkspaceAppearanceRepository(),
                    settingsRepository = WorkspaceSettingsRepository(),
                    accountRepository = E11AccountRepository(),
                    sources = E11Catalog,
                    onOpenLogin = {},
                    onOpenSources = {},
                    onOpenSearch = {},
                    onOpenProfile = {},
                    // A browser-backed opener: the security rows exist only because the
                    // discourse source declares a public root, and only for that account.
                    onOpenAccountSecurity = {},
                ),
            )
        }
        val board = stitchPanels(panel, gutterColor = gutter)
        writeE11Board(board, "design-account-security.png")
    }

    @Test
    fun notificationSettingsHonestLimitedState() {
        val (panel, gutter) = shoot("e11-notice-root", width = 1180, height = 620, section = "通知") {
            ThreadSettingsPage(
                dependencies = ThreadSettingsDependencies(
                    appearanceRepository = WorkspaceAppearanceRepository(),
                    settingsRepository = WorkspaceSettingsRepository(),
                    accountRepository = E11AccountRepository(accounts = emptyList()),
                ),
            )
        }
        val board = stitchPanels(panel, gutterColor = gutter)
        writeE11Board(board, "design-settings-notifications.png")
    }

    @Test
    fun extensionsAndPlugins() {
        val (panel, gutter) = shoot("e11-extensions-root", width = 1180, height = 900, section = "扩展") {
            ThreadSettingsPage(
                dependencies = ThreadSettingsDependencies(
                    appearanceRepository = WorkspaceAppearanceRepository(),
                    settingsRepository = WorkspaceSettingsRepository(),
                    accountRepository = E11AccountRepository(accounts = emptyList()),
                    sources = E11Catalog,
                ),
            )
        }
        val board = stitchPanels(panel, gutterColor = gutter)
        writeE11Board(board, "design-extensions.png")
        // Not a plugin store: there is no install entry and no per-connector switch, because
        // the app has no installable plugin directory to back them.
        runDesktopComposeUiTest(width = 1180, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(Modifier.fillMaxSize().background(ThreadTheme.colors.canvas)) {
                        ThreadSettingsPage(
                            dependencies = ThreadSettingsDependencies(
                                appearanceRepository = WorkspaceAppearanceRepository(),
                                settingsRepository = WorkspaceSettingsRepository(),
                                accountRepository = E11AccountRepository(accounts = emptyList()),
                                sources = E11Catalog,
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onAllNodesWithText("扩展").onFirst().performClick()
            waitForIdle()
            onNodeWithText("扩展与插件").assertExists()
            onNodeWithText("discourse · 15 项能力").assertExists()
            listOf("安装", "插件市场", "已安装").forEach { absent ->
                assertTrue(
                    onAllNodesWithText(absent).fetchSemanticsNodes().isEmpty(),
                    "扩展与插件 must not advertise $absent: there is no plugin registry",
                )
            }
        }
    }

    /**
     * The panel now has two honest states and this tests both halves of the contract:
     *
     * - **with a preferences store** the six category switches and the
     *   系统通知/应用内/关 radio group are real: every one of them writes the persisted
     *   document the notification dispatcher reads;
     * - **without one** the panel keeps the honest empty hint instead of painting
     *   write-only toggles.
     */
    @Test
    fun notificationSettingsWithPreferencesStoreShowsRealTogglesAndRadios() {
        val preferences = E11NotificationPreferences()
        runDesktopComposeUiTest(width = 1180, height = 620) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(Modifier.fillMaxSize().background(ThreadTheme.colors.canvas)) {
                        ThreadSettingsPage(
                            dependencies = ThreadSettingsDependencies(
                                appearanceRepository = WorkspaceAppearanceRepository(),
                                settingsRepository = WorkspaceSettingsRepository(),
                                accountRepository = E11AccountRepository(accounts = emptyList()),
                                notificationPreferencesRepository = preferences,
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onAllNodesWithText("通知").onFirst().performClick()
            waitForIdle()

            onNodeWithText("通知设置").assertExists()
            // The six reader-facing categories and the three delivery choices are painted.
            listOf("回复", "提及", "点赞", "关注", "私信", "系统").forEach { label ->
                onNodeWithText(label).assertExists()
            }
            listOf("应用内", "系统通知", "关").forEach { label ->
                onNodeWithText(label).assertExists()
            }
            // A switch writes the document the dispatcher reads ...
            onNodeWithText("提及").performScrollTo().performClick()
            waitForIdle()
            assertTrue(
                NotificationPreferenceCategory.MENTION in preferences.state.value.disabledCategories,
                "a category switch must write the stored deny-list",
            )
            // ... and so does the delivery radio.
            onNodeWithText("关").performScrollTo().performClick()
            waitForIdle()
            assertEquals(NotificationDelivery.OFF, preferences.state.value.delivery)
            // The empty hint belongs to the no-store state only.
            assertTrue(
                onAllNodesWithText("当前宿主没有接入通知偏好存储").fetchSemanticsNodes().isEmpty(),
                "a panel with a real store must not claim there is none",
            )
        }
    }

    /**
     * Without a preferences store the panel must stay honest: no category row and no
     * delivery radio, because there is nothing that would read them. This keeps the
     * no-invented-toggles coverage the board-side screenshot relies on.
     */
    @Test
    fun notificationSettingsWithoutPreferencesStoreKeepsTheHonestEmptyState() {
        runDesktopComposeUiTest(width = 1180, height = 620) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(Modifier.fillMaxSize().background(ThreadTheme.colors.canvas)) {
                        ThreadSettingsPage(
                            dependencies = ThreadSettingsDependencies(
                                appearanceRepository = WorkspaceAppearanceRepository(),
                                settingsRepository = WorkspaceSettingsRepository(),
                                accountRepository = E11AccountRepository(accounts = emptyList()),
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onAllNodesWithText("通知").onFirst().performClick()
            waitForIdle()

            onNodeWithText("通知设置").assertExists()
            onNodeWithText("当前宿主没有接入通知偏好存储").assertExists()
            // No category row and no delivery choice of any kind: without a reader they
            // would be write-only switches, which is exactly what this guards.
            listOf("回复", "提及", "点赞", "关注", "私信", "系统", "应用内", "系统通知", "关")
                .forEach { label ->
                    assertTrue(
                        onAllNodesWithText(label).fetchSemanticsNodes().isEmpty(),
                        "通知设置 must not paint $label without a preferences store",
                    )
                }
        }
    }

    /**
     * 离线模式 and 冲突处理 exist only on the board. The sources page deliberately omits the
     * board's left rail (同步设置 / 离线缓存 / 冲突处理) because none of those screens exist, and
     * a nav row that opens nothing is worse than a missing row. This test pins that absence so
     * a later slice cannot half-add the rail without its screen.
     */
    @Test
    fun sourcesPageDoesNotInventOfflineOrConflictSurfaces() {
        runDesktopComposeUiTest(width = 1180, height = 720) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(Modifier.fillMaxSize().background(ThreadTheme.colors.canvas)) {
                        ThreadSourcesPage(
                            dependencies = ThreadSourcesDependencies(
                                sourceRepository = E11SourceRepository(),
                                accountRepository = E11AccountRepository(),
                                connectorRegistry = e11Registry(),
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithText("数据源").assertExists()
            listOf("同步设置", "离线缓存", "冲突处理", "离线模式").forEach { absent ->
                assertTrue(
                    onAllNodesWithText(absent).fetchSemanticsNodes().isEmpty(),
                    "the sources page must not advertise a $absent screen it does not own",
                )
            }
        }
    }

    /**
     * Mounts [content] on an opaque theme canvas, drives it with [drive], and captures it.
     *
     * The canvas matters: a page that does not paint its own root would otherwise capture as
     * transparent rows, which is exactly the gutter defect the boards shipped before.
     */
    private fun shoot(
        tag: String,
        width: Int,
        height: Int,
        section: String? = null,
        drive: ComposeUiTest.() -> Unit = {},
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = width, height = height) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag(tag),
                    ) {
                        content()
                    }
                }
            }
            waitForIdle()
            section?.let { label ->
                // The settings rail row is the only exact match; panel titles carry a suffix.
                onAllNodesWithText(label).onFirst().performClick()
                waitForIdle()
            }
            drive()
            waitForIdle()
            settleImages()
            waitForIdle()
            image = onNodeWithTag(tag).captureToImage().toAwtImage()
        }
        return image to gutter
    }
}

/** In-memory notification document: the panel reads [observe] and writes [save]. */
private class E11NotificationPreferences : NotificationPreferencesRepository {
    val state = MutableStateFlow(NotificationPreferences.Default)

    override fun observe(): Flow<NotificationPreferences> = state

    override suspend fun save(preferences: NotificationPreferences) {
        state.value = preferences
    }
}
