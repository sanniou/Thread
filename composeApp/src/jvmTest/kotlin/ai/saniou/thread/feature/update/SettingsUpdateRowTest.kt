package ai.saniou.thread.feature.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.settings.FakeSettingsDependencies
import ai.saniou.thread.feature.settings.SettingsScreen
import ai.saniou.thread.feature.settings.SettingsSectionId
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The update surface has to be reachable, and only where it is real.
 *
 * Two facts are pinned here:
 * - a graph without an update port renders no 检查更新 row, so Settings never offers an action
 *   that cannot work;
 * - with a port, the row opens the sheet and the sheet's check button really calls the port.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsUpdateRowTest {

    private class FakeUpdateDependencies(
        private val result: UpdateCheckResult,
    ) : UpdateDependencies {
        val policy = MutableStateFlow(UpdatePolicy.Check)
        var checks = 0
        override fun observePolicy() = policy
        override suspend fun setPolicy(policy: UpdatePolicy): Result<Unit> {
            this.policy.value = policy
            return Result.success(Unit)
        }

        override suspend fun check(): UpdateCheckResult {
            checks++
            return result
        }

        override suspend fun download(
            release: UpdateRelease,
            onProgress: (Long, Long?) -> Unit,
        ): Result<String> = Result.failure(IllegalStateException("本测试不下载"))

        override fun cancelDownload() = Unit
    }

    private val release = UpdateRelease(
        version = "0.57.0",
        notes = "修复内容",
        downloadUrl = null,
        pageUrl = "https://example.test/releases",
    )

    @Test
    fun aGraphWithoutAnUpdatePortShowsNoUpdateRow() = runComposeUiTest {
        setContent {
            TestTheme(width = 1280.dp, height = 900.dp) {
                SettingsScreen(dependencies = FakeSettingsDependencies())
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-${SettingsSectionId.About.name}").performClick()
        waitForIdle()

        onNodeWithTag("settings-update-open").assertDoesNotExist()
        // The rest of the About section is still there, so this is not a blank page.
        onNodeWithTag("settings-releases-open").assertExists()
    }

    @Test
    fun theRowOpensTheSheetAndTheSheetChecksThroughThePort() = runComposeUiTest {
        val dependencies = FakeUpdateDependencies(
            UpdateCheckResult.Available("0.56.0", release),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 900.dp) {
                SettingsScreen(
                    dependencies = FakeSettingsDependencies(),
                    update = dependencies,
                )
            }
        }
        waitForIdle()
        onNodeWithTag("settings-hub-section-${SettingsSectionId.About.name}").performClick()
        waitForIdle()

        onNodeWithTag("settings-update-open").assertExists().performClick()
        waitForIdle()

        // The sheet opened on the policy rows; nothing was checked yet, because opening the
        // sheet must not spend a request the user did not ask for.
        onNodeWithText(UpdatePolicy.Check.label).assertExists()
        assertEquals(0, dependencies.checks)

        onNodeWithTag("update-recheck").performClick()
        waitForIdle()

        assertEquals(1, dependencies.checks)
        onNodeWithText("发现新版本 0.57.0").assertExists()
    }
}
