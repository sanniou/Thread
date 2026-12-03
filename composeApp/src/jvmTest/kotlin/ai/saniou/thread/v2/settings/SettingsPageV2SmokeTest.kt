package ai.saniou.thread.v2.settings

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.domain.model.settings.ThemeMode
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Render smoke for the real Settings page with the fake port. Both requested
 * widths are exercised; assertions are about controls being present and wired,
 * not pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsPageV2SmokeTest {

    @Composable
    private fun Host(
        width: Dp,
        height: Dp,
        dependencies: SettingsDependenciesV2,
    ) {
        V2TestTheme(width = width, height = height) {
            SettingsScreenV2(dependencies = dependencies)
        }
    }

    @Test
    fun desktopRendersEverySectionAndTheThemeSegments() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithText("外观").assertExists()
        onNodeWithText("主题").assertExists()
        onNodeWithText("Paper").assertExists()
        onNodeWithText("Graphite").assertExists()
        onNodeWithText("AMOLED").assertExists()
        onNodeWithText("密度").assertExists()
        onNodeWithText("舒适").assertExists()
        onNodeWithText("字号").assertExists()
        onNodeWithTag("settings-motion").assertExists()
        onNodeWithText("阅读宽度").assertExists()
        onNodeWithText("760 dp").assertExists()
        onNodeWithText("行高").assertExists()
        onNodeWithText("1.65").assertExists()
        onNodeWithText("来源").assertExists()
        onNodeWithText("贴吧").assertExists()
        onNodeWithText("Linux.do").assertExists()
        onNodeWithText("关于").assertExists()
        onNodeWithText(ThreadBuildInfoV2.VERSION).assertExists()
        onNodeWithText(ThreadBuildInfoV2.BUILD).assertExists()
    }

    @Test
    fun phoneRendersTheSameSectionsAsOneScrollableColumn() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp, FakeSettingsDependenciesV2()) }
        waitForIdle()

        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithText("主题").assertExists()
        onNodeWithText("AMOLED").assertExists()
        onNodeWithText("阅读宽度").assertExists()
        onNodeWithText("行高").assertExists()
        onNodeWithText("来源").assertExists()
        onNodeWithText("A岛").assertExists()
        onNodeWithText("关于").assertExists()
    }

    @Test
    fun choosingAmoledPersistsAmoledAndKeepsTheSegmentSelected() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithText("AMOLED").performClick()
        waitForIdle()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        onNodeWithText("AMOLED").assertIsSelected()
        onNodeWithText("设置已保存").assertExists()
    }

    @Test
    fun resetAsksForConfirmationAndCallsThePort() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(initial = DarkPreferences)
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithTag("settings-reset").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("恢复默认外观？").assertExists()

        onNodeWithText("取消").performClick()
        waitForIdle()
        onNodeWithText("恢复默认外观？").assertDoesNotExist()

        onNodeWithTag("settings-reset").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-reset-confirm").performClick()
        waitForIdle()

        assertEquals(1, dependencies.resetCount)
        onNodeWithText("已恢复默认外观").assertExists()
    }
}
