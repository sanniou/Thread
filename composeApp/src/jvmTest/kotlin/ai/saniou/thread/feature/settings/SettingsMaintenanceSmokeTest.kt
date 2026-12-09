package ai.saniou.thread.feature.settings

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test

/**
 * Compose smoke for the real Settings page with a fake backup/storage port:
 *
 * - both new sections render;
 * - a held export disables the button while it runs and re-enables it afterwards;
 * - a failing export shows the port's message verbatim in the inline banner.
 *
 * The export is held by a [CompletableDeferred] instead of a timer so the "running"
 * state is deterministic rather than a race with the test clock.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsMaintenanceSmokeTest {

    @Test
    fun backupSectionRendersAndBlocksExportWhileRunning() = runComposeUiTest {
        val gate = CompletableDeferred<Unit>()
        val fake = FakeMaintenanceDependencies().also { it.exportGate = gate }

        setContent {
            val scope = rememberCoroutineScope()
            val store = remember(fake, scope) { SettingsStore(fake, scope) }
            LaunchedEffect(store) { store.start() }
            TestTheme(width = 1280.dp, height = 800.dp) {
                SettingsScreen(dependencies = fake, store = store)
            }
        }
        waitForIdle()

        // Each slice is reached through the hub and mounted with its own tag.
        onNodeWithTag("settings-hub-section-Storage").performClick()
        waitForIdle()
        onNodeWithTag("settings-storage").performScrollTo().assertExists()

        onNodeWithTag("settings-hub-section-Backup").performClick()
        waitForIdle()
        onNodeWithTag("settings-backup").performScrollTo().assertExists()
        onNodeWithTag("settings-backup-webdav").assertExists()

        onNodeWithTag("settings-backup-export-file").performScrollTo().assertIsEnabled()
        onNodeWithTag("settings-backup-export-file").performClick()
        waitForIdle()
        onNodeWithTag("settings-backup-export-file").assertIsNotEnabled()

        gate.complete(Unit)
        waitForIdle()
        onNodeWithTag("settings-backup-export-file").assertIsEnabled()
        onNodeWithText("已导出 · /tmp/thread-user-data.json").assertExists()

        // A real port failure message must be visible as-is, not summarised away.
        fake.exportResult = Result.failure(IllegalStateException("WebDAV PUT failed: 401 Unauthorized"))
        onNodeWithTag("settings-backup-export-clipboard").performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("WebDAV PUT failed: 401 Unauthorized").assertExists()
    }
}
