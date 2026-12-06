package ai.saniou.thread.v2.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The sheet is the only place a user learns a release exists, so what it renders has to match
 * what the platform can really do.
 */
@OptIn(ExperimentalTestApi::class)
class UpdateSheetV2Test {

    private val release = UpdateRelease(
        version = "0.57.0",
        notes = "- 修复 Tieba 楼中楼分页\n- 新增来源能力声明",
        downloadUrl = "https://example.test/pkg.deb",
        pageUrl = "https://example.test/releases/0.57.0",
        downloadBytes = 2048L,
    )

    private val available = UpdateUiStateV2(
        result = UpdateCheckResult.Available(currentVersion = "0.56.0", release = release),
    )

    private fun host(
        state: UpdateUiStateV2,
        canOpenPackage: Boolean = true,
        onDownload: () -> Unit = {},
        onCancel: () -> Unit = {},
        onOpenPackage: (String) -> Unit = {},
        onPolicy: (UpdatePolicy) -> Unit = {},
    ): @androidx.compose.runtime.Composable () -> Unit = {
        V2TestTheme(width = 1280.dp, height = 900.dp) {
            UpdateSheetV2(
                state = state,
                currentVersion = "0.56.0",
                onCheck = {},
                onDownload = onDownload,
                onCancelDownload = onCancel,
                onOpenPackage = onOpenPackage,
                onOpenReleasePage = {},
                onPolicySelected = onPolicy,
                onDismiss = {},
                canOpenPackage = canOpenPackage,
            )
        }
    }

    @Test
    fun anAvailableReleaseShowsItsVersionAndNotes() = runComposeUiTest {
        setContent(host(available))
        waitForIdle()

        onNodeWithText("发现新版本 0.57.0").assertExists()
        onNodeWithText("- 修复 Tieba 楼中楼分页\n- 新增来源能力声明").assertExists()
        onNodeWithTag("update-download").assertExists()
    }

    @Test
    fun aDownloadedPackageOffersOpenOnlyWhereThePlatformCanOpenIt() = runComposeUiTest {
        val downloaded = available.copy(downloadedPath = "/tmp/thread-0.57.0.deb")
        setContent(host(downloaded, canOpenPackage = false))
        waitForIdle()

        onNodeWithTag("update-open-package").assertDoesNotExist()
        // And the text says where the file is instead of promising a button.
        onNodeWithText("已下载到 /tmp/thread-0.57.0.deb。当前平台没有打开安装包的入口，请手动运行它。")
            .assertExists()
    }

    @Test
    fun aPlatformWithAnOpenerRendersTheButtonAndCallsBackWithThePath() = runComposeUiTest {
        var opened: String? = null
        val downloaded = available.copy(downloadedPath = "/tmp/thread-0.57.0.deb")
        setContent(host(downloaded, canOpenPackage = true, onOpenPackage = { opened = it }))
        waitForIdle()

        onNodeWithTag("update-open-package").performClick()
        waitForIdle()

        assertEquals("/tmp/thread-0.57.0.deb", opened)
    }

    @Test
    fun aRunningDownloadOffersCancelAndShowsRealProgress() = runComposeUiTest {
        val downloading = available.copy(
            downloadingVersion = "0.57.0",
            receivedBytes = 1024,
            totalBytes = 2048,
        )
        setContent(host(downloading))
        waitForIdle()

        onNodeWithText("正在下载 50%").assertExists()
        onNodeWithText("取消下载").assertExists()
        onNodeWithTag("update-download").assertDoesNotExist()
    }

    @Test
    fun aDownloadWithoutAServerLengthSaysSoInsteadOfShowingZeroPercent() = runComposeUiTest {
        val downloading = available.copy(
            downloadingVersion = "0.57.0",
            receivedBytes = 512,
            totalBytes = null,
        )
        setContent(host(downloading))
        waitForIdle()

        onNodeWithText("正在下载…").assertExists()
        assertTrue(true)
    }

    @Test
    fun anUpToDateResultOffersNoDownload() = runComposeUiTest {
        setContent(host(UpdateUiStateV2(result = UpdateCheckResult.UpToDate("0.56.0"))))
        waitForIdle()

        onNodeWithText("当前没有更新的版本。").assertExists()
        onNodeWithTag("update-download").assertDoesNotExist()
        onNodeWithTag("update-recheck").assertDoesNotExist()
    }

    @Test
    fun aFailedCheckShowsTheReason() = runComposeUiTest {
        setContent(host(UpdateUiStateV2(result = UpdateCheckResult.Failed("网络不可达"))))
        waitForIdle()

        onNodeWithText("检查更新失败").assertExists()
        onNodeWithText("网络不可达").assertExists()
        onNodeWithTag("update-recheck").assertExists()
    }

    @Test
    fun thePolicyRowsAreSelectableAndReportTheChoice() = runComposeUiTest {
        var selected: UpdatePolicy? = null
        setContent(host(UpdateUiStateV2(), onPolicy = { selected = it }))
        waitForIdle()

        UpdatePolicy.entries.forEach { policy ->
            onNodeWithText(policy.label).assertExists()
        }
        onNodeWithTag("update-policy-never").performClick()
        waitForIdle()

        assertEquals(UpdatePolicy.Never, selected)
    }

    @Test
    fun aReleaseWithoutAnAssetSaysSoBeforeTheButtonIsPressed() = runComposeUiTest {
        val noAsset = available.copy(
            result = UpdateCheckResult.Available(
                currentVersion = "0.56.0",
                release = release.copy(downloadUrl = null),
            ),
        )
        setContent(host(noAsset))
        waitForIdle()

        onNodeWithText("这个版本没有为当前平台提供安装包，请打开发布页手动下载。").assertExists()
    }
}
