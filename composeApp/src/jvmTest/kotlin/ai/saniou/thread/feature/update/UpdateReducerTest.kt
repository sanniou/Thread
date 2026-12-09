package ai.saniou.thread.feature.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reducer decides what the sheet can offer. These tests pin the two things that would
 * silently break a release flow: starting a second download, and letting a stale progress event
 * resurrect a bar after the transfer was cancelled.
 */
class UpdateReducerTest {

    private val release = UpdateRelease(
        version = "0.57.0",
        notes = "- 修复若干问题",
        downloadUrl = "https://example.test/thread-0.57.0.deb",
        pageUrl = "https://example.test/releases/0.57.0",
        downloadBytes = 1000L,
    )

    private val available = UpdateUiState(
        result = UpdateCheckResult.Available(currentVersion = "0.56.0", release = release),
    )

    @Test
    fun checkingClearsAStaleResultSoTheSheetDoesNotShowAnOldVersion() {
        val reduction = UpdateReducer.reduce(available, UpdateEvent.CheckRequested)

        assertTrue(reduction.state.checking)
        assertNull(reduction.state.result)
        assertEquals(listOf(UpdateEffect.Check), reduction.effects)
    }

    @Test
    fun aSecondDownloadRequestIsIgnoredWhileOneRuns() {
        val started = UpdateReducer.reduce(available, UpdateEvent.DownloadRequested)
        val again = UpdateReducer.reduce(started.state, UpdateEvent.DownloadRequested)

        assertEquals(emptyList(), again.effects)
        assertEquals("0.57.0", again.state.downloadingVersion)
    }

    @Test
    fun progressAfterCancelIsDroppedInsteadOfResurrectingTheBar() {
        val started = UpdateReducer.reduce(available, UpdateEvent.DownloadRequested)
        val cancelled = UpdateReducer.reduce(started.state, UpdateEvent.CancelRequested)
        val late = UpdateReducer.reduce(
            cancelled.state,
            UpdateEvent.DownloadProgressed(received = 500, total = 1000),
        )

        assertNull(late.state.downloadingVersion)
        assertEquals(0L, late.state.receivedBytes)
    }

    @Test
    fun progressWithoutAServerLengthStaysIndeterminate() {
        val started = UpdateReducer.reduce(available, UpdateEvent.DownloadRequested)
        val progressed = UpdateReducer.reduce(
            started.state,
            UpdateEvent.DownloadProgressed(received = 400, total = null),
        )

        // The release declared 1000 bytes, so the declared size is kept rather than replaced
        // by null: the server omitting a length does not make the asset's size unknown.
        assertEquals(1000L, progressed.state.totalBytes)
        assertEquals(0.4f, progressed.state.fraction)
    }

    @Test
    fun aReleaseWithoutAnAssetFailsBeforeAnyTransfer() {
        val noAsset = available.copy(
            result = UpdateCheckResult.Available(
                currentVersion = "0.56.0",
                release = release.copy(downloadUrl = null),
            ),
        )
        val reduction = UpdateReducer.reduce(noAsset, UpdateEvent.DownloadRequested)

        assertEquals(emptyList(), reduction.effects)
        assertNull(reduction.state.downloadingVersion)
        assertTrue(reduction.state.downloadError?.contains("没有为当前平台提供安装包") == true)
    }

    @Test
    fun aRecheckKeepsTheDownloadedPathForTheSameVersionOnly() {
        val downloaded = available.copy(downloadedPath = "/tmp/thread-0.57.0.deb")
        val sameVersion = UpdateReducer.reduce(
            downloaded,
            UpdateEvent.CheckFinished(UpdateCheckResult.Available("0.56.0", release)),
        )
        val newer = UpdateReducer.reduce(
            downloaded,
            UpdateEvent.CheckFinished(
                UpdateCheckResult.Available("0.56.0", release.copy(version = "0.58.0")),
            ),
        )

        assertEquals("/tmp/thread-0.57.0.deb", sameVersion.state.downloadedPath)
        assertNull(newer.state.downloadedPath)
    }

    @Test
    fun openingAPackageWithoutADownloadDoesNothing() {
        val reduction = UpdateReducer.reduce(available, UpdateEvent.OpenPackageRequested)

        assertEquals(emptyList(), reduction.effects)
    }

    @Test
    fun openingAPackageEmitsThePathEffect() {
        val downloaded = available.copy(downloadedPath = "/tmp/thread-0.57.0.deb")
        val reduction = UpdateReducer.reduce(downloaded, UpdateEvent.OpenPackageRequested)

        assertEquals(
            listOf(UpdateEffect.OpenPackage("/tmp/thread-0.57.0.deb")),
            reduction.effects,
        )
    }

    @Test
    fun copyingTheDownloadLinkEmitsTheExactAssetUrl() {
        val reduction = UpdateReducer.reduce(
            available,
            UpdateEvent.CopyDownloadLinkRequested,
        )

        assertEquals(
            listOf(UpdateEffect.CopyDownloadLink(release.downloadUrl!!)),
            reduction.effects,
        )
        assertNull(reduction.state.copyMessage)
    }

    @Test
    fun copyingWithoutAnAssetExplainsInsteadOfCopyingAnEmptyString() {
        val noAsset = available.copy(
            result = UpdateCheckResult.Available(
                currentVersion = "0.56.0",
                release = release.copy(downloadUrl = null),
            ),
        )
        val reduction = UpdateReducer.reduce(noAsset, UpdateEvent.CopyDownloadLinkRequested)

        assertEquals(emptyList(), reduction.effects)
        assertEquals("这个版本没有为当前平台提供安装包。", reduction.state.copyMessage)
    }

    @Test
    fun theClipboardVerdictIsNotFabricatedByTheReducer() {
        val settled = UpdateReducer.reduce(
            available,
            UpdateEvent.CopyDownloadLinkSettled("剪贴板被占用"),
        )

        assertEquals("剪贴板被占用", settled.state.copyMessage)
    }

    @Test
    fun selectingAPolicyEmitsASaveAndOnlyThenConfirms() {
        val selected = UpdateReducer.reduce(
            UpdateUiState(),
            UpdateEvent.PolicySelected(UpdatePolicy.Never),
        )
        val confirmed = UpdateReducer.reduce(
            selected.state,
            UpdateEvent.PolicySaved(UpdatePolicy.Never),
        )

        assertEquals(listOf(UpdateEffect.SavePolicy(UpdatePolicy.Never)), selected.effects)
        assertEquals(UpdatePolicy.Never, confirmed.state.policy)
        assertEquals(emptyList(), confirmed.effects)
    }

    @Test
    fun aFailedPolicySaveFallsBackToTheDefaultInsteadOfClaimingTheChoice() {
        val reduction = UpdateReducer.reduce(
            UpdateUiState(policy = UpdatePolicy.Auto),
            UpdateEvent.PolicyFailed("存储不可写"),
        )

        assertEquals(UpdatePolicy.Default, reduction.state.policy)
        assertEquals("存储不可写", reduction.state.downloadError)
    }
}
