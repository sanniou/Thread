package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.content_block_title
import thread.composeapp.generated.resources.label_data_sync
import thread.composeapp.generated.resources.s_3930ecdc05
import thread.composeapp.generated.resources.s_4373b82f21
import thread.composeapp.generated.resources.s_5d95923b6f
import thread.composeapp.generated.resources.s_6525ca3010
import thread.composeapp.generated.resources.s_774fb84fcf
import thread.composeapp.generated.resources.s_817af1870c
import thread.composeapp.generated.resources.s_86cbda7968
import thread.composeapp.generated.resources.s_9ab6e56a49
import thread.composeapp.generated.resources.s_cf4b7d95a2

/** Page-level smoke coverage for [SyncSettingsPage] driven through the real DI graph. */
@OptIn(ExperimentalTestApi::class)
class SyncSettingsPageSmokeTest {

    private val savedEndpoint = "https://dav.example.com/thread.json"

    private fun settingsDi(syncRepository: FakeSyncRepository) = testAppDi {
        bindProvider<SyncRepository>(overrides = true) { syncRepository }
    }

    @Test
    fun rendersScaffoldAndEverySettingsSection() = runComposeUiTest {
        val di = settingsDi(FakeSyncRepository())
        var screenTitle = ""
        var eyebrow = ""
        var subtitle = ""
        var appearanceTitle = ""
        var collectionsTitle = ""
        var sourcesTitle = ""
        var blocksTitle = ""
        var transferTitle = ""
        var diagnosticsTitle = ""
        setContent {
            PageTestHost(di = di, page = SyncSettingsPage()) {
                screenTitle = stringResource(Res.string.label_data_sync)
                eyebrow = stringResource(Res.string.s_774fb84fcf)
                subtitle = stringResource(Res.string.s_3930ecdc05)
                appearanceTitle = stringResource(Res.string.s_4373b82f21)
                collectionsTitle = stringResource(Res.string.s_9ab6e56a49)
                sourcesTitle = stringResource(Res.string.s_6525ca3010)
                blocksTitle = stringResource(Res.string.content_block_title)
                transferTitle = stringResource(Res.string.s_cf4b7d95a2)
                diagnosticsTitle = stringResource(Res.string.s_5d95923b6f)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithText(eyebrow).assertIsDisplayed()
        onNodeWithText(subtitle).assertIsDisplayed()
        onNodeWithText(appearanceTitle).assertExists()
        onNodeWithText(collectionsTitle).assertExists()
        onNodeWithText(sourcesTitle).assertExists()
        onNodeWithText(blocksTitle).assertExists()
        onNodeWithText(transferTitle).assertExists()
        onNodeWithText("WebDAV").assertExists()
        onNodeWithText(diagnosticsTitle).assertExists()
    }

    @Test
    fun savingTheWebDavConfigWritesItThroughAndConfirmsIt() = runComposeUiTest {
        val repository = FakeSyncRepository().apply {
            webDavConfig.value = WebDavConfig(savedEndpoint, username = "ada", password = "secret")
        }
        val di = settingsDi(repository)
        var saveLabel = ""
        var savedMessage = ""
        setContent {
            PageTestHost(di = di, page = SyncSettingsPage()) {
                saveLabel = stringResource(Res.string.s_817af1870c)
                savedMessage = stringResource(Res.string.s_86cbda7968)
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText(saveLabel).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(saveLabel).performScrollTo().performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText(savedMessage).fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(
            listOf<WebDavConfig?>(WebDavConfig(savedEndpoint, username = "ada", password = "secret")),
            repository.savedConfigs,
        )
        onNodeWithText(savedMessage).assertExists()
    }

    @Test
    fun aFailedWebDavSaveSurfacesTheFailureInTheSnackbar() = runComposeUiTest {
        val repository = FakeSyncRepository().apply {
            webDavConfig.value = WebDavConfig(savedEndpoint)
            saveFailure = IllegalStateException("offline-webdav")
        }
        val di = settingsDi(repository)
        var saveLabel = ""
        setContent {
            PageTestHost(di = di, page = SyncSettingsPage()) {
                saveLabel = stringResource(Res.string.s_817af1870c)
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText(saveLabel).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(saveLabel).performScrollTo().performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("offline-webdav").fetchSemanticsNodes().isNotEmpty()
        }

        onNodeWithText("offline-webdav").assertExists()
        assertEquals(0, repository.savedConfigs.size)
    }
}
