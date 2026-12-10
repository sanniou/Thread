package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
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
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
     * The board draws 通知设置 with five category switches and a 系统通知/应用内横幅/邮件通知 radio
     * group. This build has none of them: the desktop's only system notification is one tray
     * balloon when the inbox unread total grows, and its dispatch reads no local preference.
     * The panel says so instead of rendering write-only toggles, and this test fails if a
     * switch ever appears without a reader for it.
     */
    @Test
    fun notificationSettingsHasNoInventedToggles() {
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
            // The honest sentence, and the board's fake categories that must not exist.
            onNodeWithText(
                "本机没有按类型筛选的通知开关：桌面端唯一的系统提醒是收件箱出现新的未读时的托盘气泡。" +
                    "回复、提及、赞与收藏等提醒是否产生、以什么方式送达，都由来源站点自己的通知设置决定。",
            ).assertExists()
            // No category row of any kind: the board's five switches are the exact strings
            // below, and the panel must not paint one of them.
            listOf("回复我的帖子", "@ 提及我", "收到赞与收藏", "系统通知", "活动与提醒", "邮件通知")
                .forEach { boardLabel ->
                    assertTrue(
                        onAllNodesWithText(boardLabel).fetchSemanticsNodes().isEmpty(),
                        "通知设置 must not paint $boardLabel: the dispatcher reads no such setting",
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
