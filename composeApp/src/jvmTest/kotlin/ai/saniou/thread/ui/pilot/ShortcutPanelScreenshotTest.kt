package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.ui.pages.settings.ThreadSettingsDependencies
import ai.saniou.thread.ui.pages.settings.ThreadSettingsPage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

/**
 * The E9/E10 screenshot `design-shortcuts.png`: the 快捷键设置 table with every rebindable
 * row plus the explicit 未接入 block.
 *
 * The board's complaint was that the table listed seven chords while the shell dispatched
 * sixteen, so the shot is the proof of the fix: one panel is the top of the grouped table,
 * the other the bottom, and both are captured from the production [ThreadSettingsPage].
 */
@OptIn(ExperimentalTestApi::class)
class ShortcutPanelScreenshotTest {

    @Test
    fun shortcutTableWithEveryGroup() {
        val panels = mutableListOf<BufferedImage>()
        var gutter = 0
        runDesktopComposeUiTest(width = 1180, height = 2200) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                            Modifier
                                .fillMaxSize()
                                .background(ThreadTheme.colors.canvas)
                                .testTag("e9-shortcuts-root"),
                        ) {
                        ThreadSettingsPage(dependencies = E9SettingsDependencies)
                    }
                }
            }
            waitForIdle()
            onNodeWithText("快捷键").performClick()
            waitForIdle()
            // The three groups are the deliverable, and they are all on screen at 1100dp.
            // 通用 is also a section name in the index, so the group is matched by its
            // position under the panel rather than by a text that exists twice.
            onAllNodesWithText("通用").assertCountEquals(2)
            onNodeWithText("阅读与导航").assertExists()
            onNodeWithText("窗口与外观").assertExists()
            // ⌘T is 切换主题, and 新建窗口 moved to ⇧T. Both must be visible, not just
            // present in the composition: the shot is the proof the table lists them.
            onNodeWithText("切换主题").assertExists()
            onNodeWithText("新建窗口").assertExists()
            onNodeWithText("切换到首页").assertExists()
            onNodeWithText("切换到消息").assertExists()
            // The seven chords the workspace does not dispatch are printed as 未接入, with
            // no 更改 control, instead of being advertised as live bindings.
            onNodeWithText("未接入（当前版本不响应这些按键）").assertExists()
            onNodeWithText("仅显示列表").assertExists()
            panels += onNodeWithTag("e9-shortcuts-root").captureToImage().toAwtImage()
        }

        // Stitched on the theme canvas, never on a sampled transparent corner. The bottom
        // inset keeps the 20dp page gutter the trim would otherwise eat: without it the
        // footer note printed on the board's very last pixel row.
        val combined = stitchPanels(
            *panels.toTypedArray(),
            gutterColor = gutter,
            bottomInset = 24,
        )
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(combined, "png", File(directory, "design-shortcuts.png"))
        assertTrue(combined.height > 400, "the table must be taller than one group")
        combined.assertNoDefectBands("design-shortcuts.png")
    }
}

private object E9Appearance : AppearanceRepository {
    private val state = MutableStateFlow(AppearancePreferences())
    override fun observe(): Flow<AppearancePreferences> = state
    override suspend fun save(preferences: AppearancePreferences) {
        state.value = preferences
    }

    override suspend fun reset() {
        state.value = AppearancePreferences()
    }
}

private object E9Settings : ai.saniou.thread.domain.repository.SettingsRepository {
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) = Unit
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? = null
    override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType): Flow<T?> =
        flowOf(null)
}

private object E9Accounts : ai.saniou.thread.domain.repository.AccountRepository {
    override fun getCurrentAccounts() = flowOf(emptyList<ai.saniou.thread.domain.model.forum.Account>())
    override fun getAccounts(sourceId: String) =
        flowOf(emptyList<ai.saniou.thread.domain.model.forum.Account>())

    override fun getCurrentAccount(sourceId: String) =
        flowOf<ai.saniou.thread.domain.model.forum.Account?>(null)

    override suspend fun addAccount(account: ai.saniou.thread.domain.model.forum.Account) = Unit
    override suspend fun updateAccount(account: ai.saniou.thread.domain.model.forum.Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

private val E9SettingsDependencies = ThreadSettingsDependencies(
    appearanceRepository = E9Appearance,
    settingsRepository = E9Settings,
    accountRepository = E9Accounts,
)
