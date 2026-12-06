package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.block.BlockHideMode
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 屏蔽规则 section must be usable, not just present: a persisted rule has to render with
 * its scope, and every affordance (add keyword, block user, remove, hide mode) has to reach the
 * port with the values the reader chose. Before this family was completed there was no section
 * at all, so these assertions would have failed outright.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsBlockSectionV2SmokeTest {

    private fun persistedRule() = ContentBlock(
        id = 7L,
        type = ContentBlockType.USER,
        userName = "alice",
        scope = ContentBlockScope.channel("discourse", "12"),
    )

    @Test
    fun aPersistedRuleRendersWithItsScopeAndCanBeRemoved() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialBlocks = BlockRulesV2(listOf(persistedRule()), BlockHideMode.TIP),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 1400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-Blocks").performClick()
        waitForIdle()

        onNodeWithTag(SETTINGS_BLOCK_SECTION_TAG).performScrollTo().assertExists()
        onNodeWithText("屏蔽规则").assertExists()
        onNodeWithText("alice").assertExists()
        onNodeWithText("discourse · 版块 12", substring = true).assertExists()

        onNodeWithTag("settings-block-remove-7").performScrollTo().performClick()
        waitForIdle()

        assertEquals(listOf(7L), dependencies.removedBlocks)
    }

    @Test
    fun addingAKeywordSendsTheSplitListThroughTheGlobalScope() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            V2TestTheme(width = 1280.dp, height = 1400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-Blocks").performClick()
        waitForIdle()

        onNodeWithTag(SETTINGS_BLOCK_KEYWORD_FIELD_TAG).performScrollTo().performTextInput("剧透，结局")
        onNodeWithTag(SETTINGS_BLOCK_ADD_KEYWORD_TAG).performScrollTo().assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(
            listOf(listOf("剧透", "结局") to ContentBlockScope.Global),
            dependencies.addedKeywords,
        )
        // The new rule is rendered from the answer the port returned.
        onNodeWithText("剧透 结局").assertExists()
    }

    @Test
    fun blockingAUserFromSettingsSendsTheName() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            V2TestTheme(width = 1280.dp, height = 1400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-Blocks").performClick()
        waitForIdle()

        onNodeWithTag(SETTINGS_BLOCK_USER_FIELD_TAG).performScrollTo().performTextInput("bob")
        onNodeWithTag(SETTINGS_BLOCK_ADD_USER_TAG).performScrollTo().performClick()
        waitForIdle()

        assertEquals(listOf("bob" to ContentBlockScope.Global), dependencies.addedUsers)
    }

    @Test
    fun theHideModeChipsPersistWhicheverModeIsChosen() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2()
        setContent {
            V2TestTheme(width = 1280.dp, height = 1400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-Blocks").performClick()
        waitForIdle()

        onNodeWithTag(SETTINGS_BLOCK_HIDE_MODE_TAG).performScrollTo().assertExists()
        onNodeWithText("完全隐藏被屏蔽的行").performScrollTo().performClick()
        waitForIdle()

        assertEquals(listOf(BlockHideMode.HIDDEN), dependencies.savedHideModes)
        // Both modes are real choices, and the copy explains the difference.
        onNodeWithText("显示「已屏蔽」提示条").assertExists()
    }

    @Test
    fun aFailedWriteIsReportedInsteadOfPretendingTheRuleSaved() = runComposeUiTest {
        val dependencies = FakeSettingsDependenciesV2(
            blockWriteResult = Result.failure(IllegalStateException("数据库写入失败")),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 1400.dp) {
                SettingsScreenV2(dependencies = dependencies)
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-Blocks").performClick()
        waitForIdle()

        onNodeWithTag(SETTINGS_BLOCK_KEYWORD_FIELD_TAG).performScrollTo().performTextInput("剧透")
        onNodeWithTag(SETTINGS_BLOCK_ADD_KEYWORD_TAG).performScrollTo().performClick()
        waitForIdle()

        assertTrue(dependencies.addedKeywords.isNotEmpty(), "the write was attempted")
        onNodeWithText("数据库写入失败", substring = true).assertExists()
    }
}
