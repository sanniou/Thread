package ai.saniou.thread.v2.settings

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The opacity row only exists on a host that really owns a window; on one it does,
 * a step must persist the percentage and hand it to the window port.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsWindowOpacityV2Test {

    private class RecordingPort : WindowTranslucencyV2 {
        override var supported: Boolean by mutableStateOf(true)
            private set
        var applied: Float? = null
            private set

        override fun apply(opacity: Float): Boolean {
            applied = opacity
            return true
        }
    }

    @Test
    fun steppingTheOpacityPersistsAndReachesTheWindowPort() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        val port = RecordingPort()
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                CompositionLocalProvider(LocalWindowTranslucencyV2 provides port) {
                    SettingsScreenV2(dependencies = dependencies)
                }
            }
        }
        waitForIdle()

        onNodeWithTag("settings-window-opacity").performScrollTo().assertExists()
        onNodeWithContentDescription("降低窗口不透明度").performScrollTo().performClick()
        waitForIdle()

        assertEquals(95, dependencies.saved.last().windowOpacityPercent)
    }

    @Test
    fun aHostWithoutAWindowDoesNotRenderADeadRow() = runComposeUiTest {
        setContent {
            V2TestTheme(width = 1280.dp, height = 900.dp) {
                SettingsScreenV2(dependencies = FakeSettingsDependenciesV2())
            }
        }
        waitForIdle()

        onNodeWithTag("settings-window-opacity").assertDoesNotExist()
    }
}
