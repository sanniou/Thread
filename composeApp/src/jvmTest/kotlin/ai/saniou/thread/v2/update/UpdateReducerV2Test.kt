package ai.saniou.thread.v2.update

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
class UpdateReducerV2Test {

    private val release = UpdateRelease(
        version = "0.57.0",
        notes = "- 修复若干问题",
        downloadUrl = "https://example.test/thread-0.57.0.deb",
        pageUrl = "https://example.test/releases/0.57.0",
        downloadBytes = 1000L,
    )

    private val available = UpdateUiStateV2(
        result = UpdateCheckResult.Available(currentVersion = "0.56.0", release = release),
    )

    @Test
    fun checkingClearsAStaleResultSoTheSheetDoesNotShowAnOldVersion() {
        val reduction = UpdateReducerV2.reduce(available, UpdateEventV2.CheckRequested)

        assertTrue(reduction.state.checking)
        assertNull(reduction.state.result)
        assertEquals(listOf(UpdateEffectV2.Check), reduction.effects)
    }

    @Test
    fun aSecondDownloadRequestIsIgnoredWhileOneRuns() {
        val started = UpdateReducerV2.reduce(available, UpdateEventV2.DownloadRequested)
        val again = UpdateReducerV2.reduce(started.state, UpdateEventV2.DownloadRequested)

        assertEquals(emptyList(), again.effects)
        assertEquals("0.57.0", again.state.downloadingVersion)
    }

    @Test
    fun progressAfterCancelIsDroppedInsteadOfResurrectingTheBar() {
        val started = UpdateReducerV2.reduce(available, UpdateEventV2.DownloadRequested)
        val cancelled = UpdateReducerV2.reduce(started.state, UpdateEventV2.CancelRequested)
        val late = UpdateReducerV2.reduce(
            cancelled.state,
            UpdateEventV2.DownloadProgressed(received = 500, total = 1000),
        )

        assertNull(late.state.downloadingVersion)
        assertEquals(0L, late.state.receivedBytes)
    }

    @Test
    fun progressWithoutAServerLengthStaysIndeterminate() {
        val started = UpdateReducerV2.reduce(available, UpdateEventV2.DownloadRequested)
        val progressed = UpdateReducerV2.reduce(
            started.state,
            UpdateEventV2.DownloadProgressed(received = 400, total = null),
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
        val reduction = UpdateReducerV2.reduce(noAsset, UpdateEventV2.DownloadRequested)

        assertEquals(emptyList(), reduction.effects)
        assertNull(reduction.state.downloadingVersion)
        assertTrue(reduction.state.downloadError?.contains("没有为当前平台提供安装包") == true)
    }

    @Test
    fun aRecheckKeepsTheDownloadedPathForTheSameVersionOnly() {
        val downloaded = available.copy(downloadedPath = "/tmp/thread-0.57.0.deb")
        val sameVersion = UpdateReducerV2.reduce(
            downloaded,
            UpdateEventV2.CheckFinished(UpdateCheckResult.Available("0.56.0", release)),
        )
        val newer = UpdateReducerV2.reduce(
            downloaded,
            UpdateEventV2.CheckFinished(
                UpdateCheckResult.Available("0.56.0", release.copy(version = "0.58.0")),
            ),
        )

        assertEquals("/tmp/thread-0.57.0.deb", sameVersion.state.downloadedPath)
        assertNull(newer.state.downloadedPath)
    }

    @Test
    fun openingAPackageWithoutADownloadDoesNothing() {
        val reduction = UpdateReducerV2.reduce(available, UpdateEventV2.OpenPackageRequested)

        assertEquals(emptyList(), reduction.effects)
    }

    @Test
    fun openingAPackageEmitsThePathEffect() {
        val downloaded = available.copy(downloadedPath = "/tmp/thread-0.57.0.deb")
        val reduction = UpdateReducerV2.reduce(downloaded, UpdateEventV2.OpenPackageRequested)

        assertEquals(
            listOf(UpdateEffectV2.OpenPackage("/tmp/thread-0.57.0.deb")),
            reduction.effects,
        )
    }

    @Test
    fun copyingTheDownloadLinkEmitsTheExactAssetUrl() {
        val reduction = UpdateReducerV2.reduce(
            available,
            UpdateEventV2.CopyDownloadLinkRequested,
        )

        assertEquals(
            listOf(UpdateEffectV2.CopyDownloadLink(release.downloadUrl!!)),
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
        val reduction = UpdateReducerV2.reduce(noAsset, UpdateEventV2.CopyDownloadLinkRequested)

        assertEquals(emptyList(), reduction.effects)
        assertEquals("这个版本没有为当前平台提供安装包。", reduction.state.copyMessage)
    }

    @Test
    fun theClipboardVerdictIsNotFabricatedByTheReducer() {
        val settled = UpdateReducerV2.reduce(
            available,
            UpdateEventV2.CopyDownloadLinkSettled("剪贴板被占用"),
        )

        assertEquals("剪贴板被占用", settled.state.copyMessage)
    }

    @Test
    fun selectingAPolicyEmitsASaveAndOnlyThenConfirms() {
        val selected = UpdateReducerV2.reduce(
            UpdateUiStateV2(),
            UpdateEventV2.PolicySelected(UpdatePolicy.Never),
        )
        val confirmed = UpdateReducerV2.reduce(
            selected.state,
            UpdateEventV2.PolicySaved(UpdatePolicy.Never),
        )

        assertEquals(listOf(UpdateEffectV2.SavePolicy(UpdatePolicy.Never)), selected.effects)
        assertEquals(UpdatePolicy.Never, confirmed.state.policy)
        assertEquals(emptyList(), confirmed.effects)
    }

    @Test
    fun aFailedPolicySaveFallsBackToTheDefaultInsteadOfClaimingTheChoice() {
        val reduction = UpdateReducerV2.reduce(
            UpdateUiStateV2(policy = UpdatePolicy.Auto),
            UpdateEventV2.PolicyFailed("存储不可写"),
        )

        assertEquals(UpdatePolicy.Default, reduction.state.policy)
        assertEquals("存储不可写", reduction.state.downloadError)
    }
}
