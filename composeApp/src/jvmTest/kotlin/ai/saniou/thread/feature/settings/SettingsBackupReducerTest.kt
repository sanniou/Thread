package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.sync.WebDavConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reducer contract for Settings -> 备份与恢复.
 *
 * These are plain `kotlin.test` assertions on pure reductions: no coroutines, no
 * Compose. They pin the behaviours that would otherwise be easy to fake away:
 * the running flag, the confirm gates, the verbatim repository error, and the fact
 * that a blank password is written as blank instead of silently keeping the old one.
 */
class SettingsBackupReducerTest {

    private val stored = WebDavConfig(
        endpoint = "https://dav.example.com/thread/user-data.json",
        username = "reader",
        password = "secret",
    )

    @Test
    fun exportShowsProgressThenTheRealSummary() {
        val started = backupReduce(loadedBackupState(), SettingsBackupEvent.ExportRequested())
        assertEquals(BackupOperation.Export, started.state.backup.running)
        assertEquals(1, started.effects.size)
        assertIs<SettingsBackupEffect.Export>(started.effects.single())

        // A second start while one is in flight must not queue work.
        val again = backupReduce(started.state, SettingsBackupEvent.ExportRequested())
        assertTrue(again.effects.isEmpty())

        val done = backupReduce(
            started.state,
            SettingsBackupEvent.ExportSucceeded(testSummary, destinationLabel = "/tmp/thread.json"),
        )
        assertNull(done.state.backup.running)
        assertEquals(testSummary, done.state.backup.lastExport)
        assertEquals("/tmp/thread.json", done.state.backup.lastExportDestination)
        assertFalse(assertNotNull(done.state.backup.feedback).isError)
    }

    @Test
    fun exportFailureKeepsThePortMessage() {
        val running = backupReduce(loadedBackupState(), SettingsBackupEvent.ExportRequested()).state
        val failed = backupReduce(
            running,
            SettingsBackupEvent.ExportFailed("当前宿主没有保存文件的入口，可改用「复制 JSON」"),
        )
        assertNull(failed.state.backup.running)
        assertEquals(
            "当前宿主没有保存文件的入口，可改用「复制 JSON」",
            assertNotNull(failed.state.backup.feedback).message,
        )
        assertNull(failed.state.backup.lastExport)
    }

    @Test
    fun importRejectsAPayloadThatIsNotTheAppsExport() {
        val pasted = backupReduce(
            loadedBackupState(),
            SettingsBackupEvent.ImportDraftChanged("""{"items": [1, 2, 3]}"""),
        ).state
        val checked = backupReduce(pasted, SettingsBackupEvent.ImportChecked)
        val rejected = assertIs<BackupPayloadCheck.Rejected>(checked.state.backup.payloadCheck)

        // The check names the missing marker instead of pretending it is importable.
        assertTrue(rejected.message.contains("thread-user-data"), rejected.message)

        val attempted = backupReduce(checked.state, SettingsBackupEvent.ImportConfirmRequested)
        assertNull(attempted.state.backup.importConfirm)
        assertTrue(attempted.effects.isEmpty())
    }

    @Test
    fun importAppliesOnlyAfterCheckAndConfirm() {
        val pasted = backupReduce(
            loadedBackupState(),
            SettingsBackupEvent.ImportDraftChanged(TEST_USER_DATA_JSON),
        ).state
        val checked = backupReduce(pasted, SettingsBackupEvent.ImportChecked).state
        val ready = assertIs<BackupPayloadCheck.Ready>(checked.backup.payloadCheck)
        // Counted from the payload itself: 2 sources, 2 feeds, 3 bookmarks, 0 states,
        // 2 settings keys.
        assertEquals(BackupSummary(2, 2, 3, 0, 2), ready.declared)
        assertEquals(2, ready.version)

        val asked = backupReduce(checked, SettingsBackupEvent.ImportConfirmRequested)
        assertEquals(TEST_USER_DATA_JSON, asked.state.backup.importConfirm)
        assertTrue(asked.effects.isEmpty(), "opening the confirm sheet must not import")

        val confirmed = backupReduce(asked.state, SettingsBackupEvent.ConfirmImport)
        assertEquals(BackupOperation.Import, confirmed.state.backup.running)
        val effect = assertIs<SettingsBackupEffect.Import>(confirmed.effects.single())
        assertEquals(TEST_USER_DATA_JSON, effect.payload)

        val done = backupReduce(confirmed.state, SettingsBackupEvent.ImportSucceeded(testSummary))
        assertNull(done.state.backup.running)
        assertEquals(testSummary, done.state.backup.lastImport)
        assertEquals("", done.state.backup.importDraft)
    }

    @Test
    fun importFailureSurfacesTheRepositoryMessageVerbatim() {
        val running = loadedBackupState().let {
            backupReduce(
                backupReduce(
                    backupReduce(it, SettingsBackupEvent.ImportDraftChanged(TEST_USER_DATA_JSON)).state,
                    SettingsBackupEvent.ImportChecked,
                ).state,
                SettingsBackupEvent.ImportConfirmRequested,
            )
        }.let { backupReduce(it.state, SettingsBackupEvent.ConfirmImport).state }

        val failed = backupReduce(
            running,
            SettingsBackupEvent.ImportFailed("Unsupported user data format: other-tool"),
        )
        assertNull(failed.state.backup.running)
        assertEquals(
            "Unsupported user data format: other-tool",
            assertNotNull(failed.state.backup.feedback).message,
        )
        assertTrue(assertNotNull(failed.state.backup.feedback).isError)
    }

    @Test
    fun aRemoteUpdateOffersKeepLocalOrUseRemote() {
        val running = loadedBackupState(stored).let {
            backupReduce(it, SettingsBackupEvent.BackupToWebDavRequested)
        }
        assertIs<SettingsBackupEffect.BackupToWebDav>(running.effects.single())
        assertFalse(running.effects.single().let { (it as SettingsBackupEffect.BackupToWebDav).force })

        val conflict = backupReduce(running.state, SettingsBackupEvent.BackupToWebDavConflict)
        assertTrue(conflict.state.backup.webDavConflict)
        assertNull(conflict.state.backup.running)

        // 保留本机 is an explicit force backup, not a silent retry.
        val keep = backupReduce(conflict.state, SettingsBackupEvent.WebDavKeepLocal)
        assertFalse(keep.state.backup.webDavConflict)
        val force = assertIs<SettingsBackupEffect.BackupToWebDav>(keep.effects.single())
        assertTrue(force.force)

        // 使用远程 goes through the normal restore confirm.
        val useRemote = backupReduce(conflict.state, SettingsBackupEvent.WebDavUseRemote)
        assertTrue(useRemote.state.backup.restoreConfirm)
        assertTrue(useRemote.effects.isEmpty())

        val cancelled = backupReduce(conflict.state, SettingsBackupEvent.CancelWebDavConflict)
        assertFalse(cancelled.state.backup.webDavConflict)
        assertTrue(cancelled.effects.isEmpty())
    }

    @Test
    fun restoreRequiresASavedConfigAndAnExplicitConfirm() {
        val withoutConfig = backupReduce(loadedBackupState(config = null), SettingsBackupEvent.RestoreRequested)
        assertTrue(withoutConfig.effects.isEmpty())
        assertFalse(withoutConfig.state.backup.restoreConfirm)
        assertTrue(assertNotNull(withoutConfig.state.backup.feedback).isError)

        val withConfig = backupReduce(loadedBackupState(stored), SettingsBackupEvent.RestoreRequested)
        assertTrue(withConfig.state.backup.restoreConfirm)
        assertTrue(withConfig.effects.isEmpty(), "asking for confirmation must not restore")

        val cancelled = backupReduce(withConfig.state, SettingsBackupEvent.CancelRestore)
        assertFalse(cancelled.state.backup.restoreConfirm)
        assertTrue(cancelled.effects.isEmpty())

        val confirmed = backupReduce(withConfig.state, SettingsBackupEvent.ConfirmRestore)
        assertFalse(confirmed.state.backup.restoreConfirm)
        assertIs<SettingsBackupEffect.RestoreFromWebDav>(confirmed.effects.single())
    }

    @Test
    fun webDavDraftObservesTheStoredConfigIncludingItsPassword() {
        val observed = backupReduce(
            loadedBackupState(config = null).copy(backup = SettingsBackup()),
            SettingsBackupEvent.ConfigObserved(stored),
        ).state
        assertEquals(stored.endpoint, observed.backup.endpointDraft)
        assertEquals(stored.username, observed.backup.usernameDraft)
        // The repository returns the stored password, so the draft carries the real
        // value: saving an untouched form keeps it. Nothing claims a silent "keep".
        assertEquals(stored.password, observed.backup.passwordDraft)
        assertFalse(observed.backup.configDirty)
    }

    @Test
    fun blankPasswordIsWrittenAsBlankNotAsTheStoredOne() {
        val state = loadedBackupState(stored)
        val cleared = backupReduce(state, SettingsBackupEvent.PasswordChanged("")).state
        val saved = backupReduce(cleared, SettingsBackupEvent.SaveConfigRequested)
        val effect = assertIs<SettingsBackupEffect.SaveConfig>(saved.effects.single())
        assertEquals("", effect.config?.password)
        assertEquals(stored.endpoint, effect.config?.endpoint)
        assertEquals(BackupOperation.SaveConfig, saved.state.backup.running)
        assertTrue(saved.state.backup.savingConfig)
    }

    @Test
    fun saveRequiresAValidEndpointAndNeverBuildsABadConfig() {
        val state = backupReduce(loadedBackupState(), SettingsBackupEvent.EndpointChanged("dav.local/x"))
            .state
        val attempted = backupReduce(state, SettingsBackupEvent.SaveConfigRequested)
        assertTrue(attempted.effects.isEmpty())
        assertEquals(
            "地址必须以 http:// 或 https:// 开头",
            assertNotNull(attempted.state.backup.feedback).message,
        )
    }

    @Test
    fun failedSaveRestoresTheLastConfirmedConfig() {
        val started = backupReduce(loadedBackupState(stored), SettingsBackupEvent.SaveConfigRequested)
        val effect = assertIs<SettingsBackupEffect.SaveConfig>(started.effects.single())
        val edited = backupReduce(
            started.state,
            SettingsBackupEvent.UsernameChanged("someone-else"),
        ).state

        val failed = backupReduce(
            edited,
            SettingsBackupEvent.ConfigSaveFailed(effect.revision, "WebDAV PUT failed: 401"),
        )
        assertFalse(failed.state.backup.savingConfig)
        assertNull(failed.state.backup.running)
        assertEquals(stored.username, failed.state.backup.usernameDraft)
        assertEquals(
            "WebDAV PUT failed: 401",
            assertNotNull(failed.state.backup.feedback).message,
        )

        // A stale failure must not roll back a newer revision.
        val stale = backupReduce(
            started.state.copy(backup = started.state.backup.copy(configRevision = effect.revision + 1)),
            SettingsBackupEvent.ConfigSaveFailed(effect.revision, "late"),
        )
        assertEquals(stored.username, stale.state.backup.usernameDraft)
        assertNull(stale.state.backup.feedback)
    }

    @Test
    fun clearingTheStoredConfigNeedsConfirmAndWritesNull() {
        val asked = backupReduce(loadedBackupState(stored), SettingsBackupEvent.ClearConfigRequested)
        assertTrue(asked.state.backup.clearConfigConfirm)
        assertTrue(asked.effects.isEmpty())

        val confirmed = backupReduce(asked.state, SettingsBackupEvent.ConfirmClearConfig)
        assertFalse(confirmed.state.backup.clearConfigConfirm)
        val effect = assertIs<SettingsBackupEffect.SaveConfig>(confirmed.effects.single())
        assertNull(effect.config)
        assertEquals(BackupOperation.ClearConfig, confirmed.state.backup.running)

        val done = backupReduce(
            confirmed.state,
            SettingsBackupEvent.ConfigSaveSucceeded(effect.revision, saved = null),
        )
        assertNull(done.state.backup.lastSavedConfig)
        assertEquals("", done.state.backup.endpointDraft)
    }
}
