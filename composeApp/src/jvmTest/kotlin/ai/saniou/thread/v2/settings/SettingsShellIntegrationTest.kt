package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.app.ThreadV2ShellHost
import ai.saniou.thread.v2.shell.WorkbenchNavState
import ai.saniou.thread.v2.testHomeState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * End-to-end shell integration for Settings:
 * - the rail route opens the real page in the reading pane;
 * - picking AMOLED repaints the whole shell (sampled pixels go dark);
 * - on phone geometry the detail route covers the list pane.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsShellIntegrationTest {

    @Composable
    private fun LiveHost(
        width: Dp,
        height: Dp,
        dependencies: FakeSettingsDependenciesV2,
        initialNavState: WorkbenchNavState,
    ) {
        val scope = rememberCoroutineScope()
        val store = remember(dependencies, scope) {
            SettingsStoreV2(dependencies, scope)
        }
        LaunchedEffect(store) { store.start() }
        val state by store.state.collectAsState()
        V2TestTheme(width = width, height = height) {
            ThreadV2ShellHost(
                homeState = testHomeState(),
                sources = settingsShellSources,
                feedDependencies = SettingsShellFeedDependencies,
                threadDependencies = SettingsShellThreadDependencies,
                libraryDependencies = SettingsShellLibraryDependencies,
                inboxDependencies = SettingsShellInboxDependencies,
                initialNavState = initialNavState,
                // Mirrors the app root: the shell reads the same store the page writes.
                appearance = state.appearance,
                settingsDependencies = dependencies,
                settingsStore = store,
            )
        }
    }

    @Test
    fun settingsRailRouteRepaintsTheWholeShellWhenAmoledIsChosen() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            LiveHost(
                width = 1280.dp,
                height = 800.dp,
                dependencies = dependencies,
                initialNavState = WorkbenchNavState(),
            )
        }
        waitForIdle()

        onNodeWithTag("rail-settings").performClick()
        waitForIdle()
        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithTag("settings-hub-section-Appearance").performClick()
        waitForIdle()

        val before = onNodeWithTag("workbench-shell").captureToImage().averageLuminance()

        onNodeWithText("AMOLED").performClick()
        waitForIdle()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        onNodeWithText("AMOLED").assertIsSelected()
        onNodeWithText("AMOLED").assertExists()

        val after = onNodeWithTag("workbench-shell").captureToImage().averageLuminance()
        assertTrue(
            after < before - 0.25f,
            "AMOLED did not repaint the shell: luminance $before -> $after",
        )
    }

    @Test
    fun fontScaleStepRepaintsTheShellTextAtTheLargerSize() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            LiveHost(
                width = 1280.dp,
                height = 800.dp,
                dependencies = dependencies,
                initialNavState = WorkbenchNavState(),
            )
        }
        waitForIdle()

        onNodeWithTag("rail-settings").performClick()
        waitForIdle()
        onNodeWithTag("settings-hub-section-Appearance").performClick()
        waitForIdle()

        val before = onNodeWithText("100%").fetchSemanticsNode().size.height

        // One step is 5%: too small to survive pixel rounding, so step to 115%.
        repeat(3) {
            onNodeWithContentDescription("增大字号").performClick()
            waitForIdle()
        }

        assertEquals(1.15f, dependencies.saved.last().fontScale, 0.0001f)
        val after = onNodeWithText("115%").fetchSemanticsNode().size.height
        assertTrue(
            after > before,
            "font scale did not reach the shell theme: text height $before -> $after",
        )
    }

    @Test
    fun phoneSettingsRouteCoversTheListPane() = runComposeUiTest {
        setContent {
            LiveHost(
                width = 390.dp,
                height = 844.dp,
                dependencies = FakeSettingsDependenciesV2(),
                initialNavState = settingsShellNavState(),
            )
        }
        waitForIdle()

        onNodeWithTag("workbench-reading-pane").assertExists()
        onNodeWithTag("workbench-list-pane").assertDoesNotExist()
        onNodeWithTag("v2-settings-page").assertExists()
        onNodeWithContentDescription("返回").assertExists()
        // Phone opens on the searchable index; the appearance rows are one drill-down in.
        onNodeWithTag("settings-hub-search").assertExists()
        onNodeWithText("外观").assertExists()
    }

    /** Average luminance of a 32x32 background patch in the bottom-right corner. */
    private fun ImageBitmap.averageLuminance(): Float {
        val pixels = toPixelMap()
        var sum = 0f
        var count = 0
        for (y in height - 40 until height - 8) {
            for (x in width - 40 until width - 8) {
                val color = pixels[x, y]
                sum += 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
                count += 1
            }
        }
        return if (count == 0) 0f else sum / count
    }
}
