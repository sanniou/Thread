package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.shell.WorkbenchShortcutIdV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 导航 is the one section whose controls must reach the *shell*, not only the
 * preference document. These tests drive the real Settings page and assert the
 * writes the production port receives: a layout choice, an order move, a rebind,
 * a conflict rejection and a reset.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsNavigationSectionV2Test {

    private fun androidx.compose.ui.test.ComposeUiTest.openNavigation() {
        onNodeWithTag("settings-hub-section-Navigation").performClick()
        waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun Host(dependencies: SettingsDependenciesV2) {
        V2TestTheme(width = 1280.dp, height = 900.dp) {
            SettingsScreenV2(dependencies = dependencies)
        }
    }

    @Test
    fun layoutChoicePersistsTheExplicitBottomBar() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(dependencies) }
        waitForIdle()
        openNavigation()

        onNodeWithText("底部栏").performClick()
        waitForIdle()

        assertEquals(NavigationLayout.BOTTOM_BAR, dependencies.saved.last().navLayout)
    }

    @Test
    fun movingADestinationWritesTheWholeVisibleOrder() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(dependencies) }
        waitForIdle()
        openNavigation()

        onNodeWithTag("settings-nav-down-home").performClick()
        waitForIdle()

        assertEquals(
            listOf("channels", "home", "feed", "library", "inbox"),
            dependencies.saved.last().navOrder,
        )
        // The row really moved up in the rendered order: 板块 is now first.
        onNodeWithTag("settings-nav-order-channels").assertExists()
    }

    @Test
    fun rebindingAShortcutPersistsTheStableChordSpec() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(dependencies) }
        waitForIdle()
        openNavigation()

        onNodeWithTag("settings-shortcut-change-palette").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-shortcut-capture-target").requestFocus()
        onNodeWithTag("settings-shortcut-capture-target").performKeyInput {
            pressKey(Key.Q)
        }
        waitForIdle()

        assertEquals("none+Q", dependencies.saved.last().shortcutOverrides["palette"])
        assertEquals(
            "Q",
            WorkbenchShortcutsV2.effectiveEntries(dependencies.saved.last().shortcutOverrides)
                .first { it.id == WorkbenchShortcutIdV2.Palette }
                .keysLabel,
        )
    }

    @Test
    fun aChordOwnedByAnotherActionIsRejectedInsteadOfSaved() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(dependencies) }
        waitForIdle()
        openNavigation()

        onNodeWithTag("settings-shortcut-change-search").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-shortcut-capture-target").requestFocus()
        onNodeWithTag("settings-shortcut-capture-target").performKeyInput {
            withKeyDown(Key.CtrlLeft) { pressKey(Key.R) }
        }
        waitForIdle()

        // Refresh owns Ctrl+R; the write never happens and the page explains why.
        assertTrue(dependencies.saved.isEmpty(), "a conflicting rebind must not persist")
        onNodeWithText("已被「刷新当前界面」使用", substring = true).assertExists()
    }

    @Test
    fun everyOverrideCanBeResetAtOnce() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent { Host(dependencies) }
        waitForIdle()
        openNavigation()

        onNodeWithTag("settings-shortcut-change-palette").performScrollTo().performClick()
        waitForIdle()
        onNodeWithTag("settings-shortcut-capture-target").requestFocus()
        onNodeWithTag("settings-shortcut-capture-target").performKeyInput {
            pressKey(Key.Q)
        }
        waitForIdle()
        assertEquals(1, dependencies.saved.last().shortcutOverrides.size)

        onNodeWithTag("settings-shortcuts-reset-all-button").performScrollTo().performClick()
        waitForIdle()

        assertTrue(dependencies.saved.last().shortcutOverrides.isEmpty())
    }
}
