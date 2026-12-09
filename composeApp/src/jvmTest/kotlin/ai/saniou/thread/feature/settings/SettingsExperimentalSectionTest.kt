package ai.saniou.thread.feature.settings

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The hidden 实验性 section and the two behaviours it gates.
 *
 * The unlock is proven end to end (seven taps on the real About section, the write
 * recorded by the fake port), and each flag is read by the Settings page anyway, so
 * the test asserts the observed side: the split appears at a phone width the design
 * would otherwise drill down from, and the banner carries the revision.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsExperimentalSectionTest {

    @Composable
    private fun Host(width: Dp, height: Dp, dependencies: SettingsDependencies) {
        TestTheme(width = width, height = height) {
            SettingsScreen(dependencies = dependencies)
        }
    }

    @Composable
    private fun Page(
        width: Dp,
        experimental: SettingsExperimental,
        feedback: SettingsFeedback? = null,
        section: SettingsSectionId? = SettingsSectionId.Appearance,
    ) {
        TestTheme(width = width, height = 844.dp) {
            SettingsPage(
                state = SettingsState(
                    loaded = true,
                    feedback = feedback,
                    hub = SettingsHub(selected = section),
                ),
                onEvent = {},
                experimental = experimental,
            )
        }
    }

    @Test
    fun sevenTapsOnTheVersionRowUnlockTheHiddenSectionAndPersistIt() = runComposeUiTest {
        val dependencies = FakeSettingsDependencies()
        setContent { Host(1280.dp, 800.dp, dependencies) }
        waitForIdle()

        onNodeWithTag("settings-hub-section-About").performClick()
        waitForIdle()
        onNodeWithTag("settings-experimental").assertDoesNotExist()

        repeat(SettingsExperimentalReducer.REQUIRED_TAPS) {
            onNodeWithTag("settings-version").performScrollTo().performClick()
            waitForIdle()
        }

        onNodeWithTag("settings-experimental").assertExists()
        onNodeWithTag("settings-experimental-split").assertExists()
        onNodeWithTag("settings-experimental-verbose").assertExists()
        assertTrue(
            dependencies.savedExperimental.any { it.unlocked },
            "the unlock must be written through the port, not kept as page state",
        )
    }

    @Test
    fun theHintCountsDownWhileLocked() = runComposeUiTest {
        setContent {
            Page(
                width = 1280.dp,
                experimental = SettingsExperimental(
                    loaded = true,
                    tapCount = 3,
                    unlocked = false,
                ),
                section = SettingsSectionId.About,
            )
        }
        waitForIdle()
        onNodeWithTag("settings-experimental-hint").assertExists()
        onNodeWithText("再点击 4 次打开实验性设置").assertExists()
    }

    @Test
    fun theHintDisappearsOnceUnlocked() = runComposeUiTest {
        setContent {
            Page(
                width = 1280.dp,
                experimental = SettingsExperimental(loaded = true, unlocked = true),
                section = SettingsSectionId.About,
            )
        }
        waitForIdle()
        onNodeWithTag("settings-experimental-hint").assertDoesNotExist()
    }

    @Test
    fun forceSplitKeepsTheIndexBesideTheDetailAtPhoneWidth() = runComposeUiTest {
        setContent {
            Page(
                width = 390.dp,
                experimental = SettingsExperimental(
                    unlocked = true,
                    loaded = true,
                    forceSplitIndex = true,
                ),
                section = null,
            )
        }
        waitForIdle()
        onNodeWithTag("settings-hub-index").assertExists()
        onNodeWithTag("settings-theme").assertExists()
    }

    @Test
    fun withoutTheFlagPhoneWidthStillDrillsDown() = runComposeUiTest {
        setContent {
            Page(
                width = 390.dp,
                experimental = SettingsExperimental(unlocked = true, loaded = true),
                section = null,
            )
        }
        waitForIdle()
        onNodeWithTag("settings-hub-index").assertExists()
        onNodeWithTag("settings-theme").assertDoesNotExist()
    }

    @Test
    fun verboseFeedbackAppendsTheConfirmedRevision() = runComposeUiTest {
        setContent {
            Page(
                width = 1280.dp,
                experimental = SettingsExperimental(
                    unlocked = true,
                    loaded = true,
                    verboseFeedback = true,
                ),
                feedback = SettingsFeedback.Saved,
            )
        }
        waitForIdle()
        onNodeWithText("设置已保存 · r0").assertExists()
    }

    @Test
    fun theDefaultBannerStaysUnchanged() = runComposeUiTest {
        setContent {
            Page(
                width = 1280.dp,
                experimental = SettingsExperimental(unlocked = true, loaded = true),
                feedback = SettingsFeedback.Saved,
            )
        }
        waitForIdle()
        onNodeWithText("设置已保存").assertExists()
    }
}
