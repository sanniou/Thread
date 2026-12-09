package ai.saniou.thread.feature.settings

import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A clipboard is a capability flag *and* a write that can fail.
 *
 * `canCopyText` only says the host wired a clipboard; the write itself still owns the
 * verdict. Both directions are pinned through the real runners: a landed write reports
 * success with the existing text, and a throwing/failed write reports the platform's own
 * message instead of claiming a copy or a saved backup.
 */
class SettingsClipboardVerdictTest {

    private fun backupRunner(
        dependencies: FakeMaintenanceDependencies,
        events: MutableList<SettingsEvent>,
        scope: kotlinx.coroutines.CoroutineScope,
    ): SettingsBackupRunner = SettingsBackupRunner(dependencies, scope) { events += it }

    @Test
    fun aLandedClipboardWriteReportsACopiedExport() = runTest {
        val dependencies = FakeMaintenanceDependencies()
        val events = mutableListOf<SettingsEvent>()
        backupRunner(dependencies, events, backgroundScope)
            .execute(SettingsBackupEffect.Export(BackupDestination.Clipboard))
        runCurrent()

        assertEquals(1, dependencies.copiedTexts.size)
        val success = events.filterIsInstance<SettingsBackupEvent.ExportSucceeded>().single()
        assertEquals("已复制 JSON", success.destinationLabel)
        assertTrue(events.none { it is SettingsBackupEvent.ExportFailed })
    }

    @Test
    fun aFailedClipboardWriteIsNotReportedAsASavedBackup() = runTest {
        val dependencies = FakeMaintenanceDependencies().also {
            it.copyResult = Result.failure(IllegalStateException("剪贴板被占用"))
        }
        val events = mutableListOf<SettingsEvent>()
        backupRunner(dependencies, events, backgroundScope)
            .execute(SettingsBackupEffect.Export(BackupDestination.Clipboard))
        runCurrent()

        assertTrue(
            events.none { it is SettingsBackupEvent.ExportSucceeded },
            "a refused clipboard write must never look like a completed export",
        )
        val failure = events.filterIsInstance<SettingsBackupEvent.ExportFailed>().single()
        assertFalse(failure.message.orEmpty().contains("已复制 JSON"))
        assertTrue(failure.message.orEmpty().contains("剪贴板被占用"), failure.message.orEmpty())
    }

    private fun diagnosticsRunner(
        dependencies: SettingsDependencies,
        events: MutableList<SettingsEvent>,
        scope: kotlinx.coroutines.CoroutineScope,
    ): SettingsNetworkRunner = SettingsNetworkRunner(dependencies, scope) { events += it }

    @Test
    fun aLandedDiagnosticsCopySaysItWasCopied() = runTest {
        val dependencies = FakeSettingsDependencies().also {
            it.copyEnabled = true
            it.copyResult = Result.success(Unit)
        }
        val events = mutableListOf<SettingsEvent>()
        diagnosticsRunner(dependencies, events, backgroundScope)
            .execute(SettingsEffect.CopyText("GET /latest.json 200"))
        runCurrent()

        assertEquals(listOf("GET /latest.json 200"), dependencies.copiedTexts)
        val notice = events.filterIsInstance<DiagnosticsEvent.DiagnosticsNotice>().single()
        assertEquals("已复制到剪贴板", notice.message)
    }

    @Test
    fun aFailedDiagnosticsCopyReportsThePlatformMessage() = runTest {
        val dependencies = FakeSettingsDependencies().also {
            it.copyEnabled = true
            it.copyResult = Result.failure(IllegalStateException("剪贴板被占用"))
        }
        val events = mutableListOf<SettingsEvent>()
        diagnosticsRunner(dependencies, events, backgroundScope)
            .execute(SettingsEffect.CopyText("GET /latest.json 200"))
        runCurrent()

        val notice = events.filterIsInstance<DiagnosticsEvent.DiagnosticsNotice>().single()
        assertEquals("剪贴板被占用", notice.message)
        assertFalse(notice.message.orEmpty().contains("已复制到剪贴板"))
    }
}
