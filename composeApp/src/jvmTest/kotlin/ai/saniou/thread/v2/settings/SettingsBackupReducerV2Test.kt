package ai.saniou.thread.v2.settings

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
class SettingsBackupReducerV2Test {

    private val stored = WebDavConfig(
        endpoint = "https://dav.example.com/thread/user-data.json",
        username = "reader",
        password = "secret",
    )

    @Test
    fun exportShowsProgressThenTheRealSummary() {
        val started = backupReduce(loadedBackupState(), SettingsBackupEventV2.ExportRequested())
        assertEquals(BackupOperationV2.Export, started.state.backup.running)
        assertEquals(1, started.effects.size)
        assertIs<SettingsBackupEffectV2.Export>(started.effects.single())

        // A second start while one is in flight must not queue work.
        val again = backupReduce(started.state, SettingsBackupEventV2.ExportRequested())
        assertTrue(again.effects.isEmpty())

        val done = backupReduce(
            started.state,
            SettingsBackupEventV2.ExportSucceeded(testSummary, destinationLabel = "/tmp/thread.json"),
        )
        assertNull(done.state.backup.running)
        assertEquals(testSummary, done.state.backup.lastExport)
        assertEquals("/tmp/thread.json", done.state.backup.lastExportDestination)
        assertFalse(assertNotNull(done.state.backup.feedback).isError)
    }

    @Test
    fun exportFailureKeepsThePortMessage() {
        val running = backupReduce(loadedBackupState(), SettingsBackupEventV2.ExportRequested()).state
        val failed = backupReduce(
            running,
            SettingsBackupEventV2.ExportFailed("当前宿主没有保存文件的入口，可改用「复制 JSON」"),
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
            SettingsBackupEventV2.ImportDraftChanged("""{"items": [1, 2, 3]}"""),
        ).state
        val checked = backupReduce(pasted, SettingsBackupEventV2.ImportChecked)
        val rejected = assertIs<BackupPayloadCheckV2.Rejected>(checked.state.backup.payloadCheck)

        // The check names the missing marker instead of pretending it is importable.
        assertTrue(rejected.message.contains("thread-user-data"), rejected.message)

        val attempted = backupReduce(checked.state, SettingsBackupEventV2.ImportConfirmRequested)
        assertNull(attempted.state.backup.importConfirm)
        assertTrue(attempted.effects.isEmpty())
    }

    @Test
    fun importAppliesOnlyAfterCheckAndConfirm() {
        val pasted = backupReduce(
            loadedBackupState(),
            SettingsBackupEventV2.ImportDraftChanged(TEST_USER_DATA_JSON),
        ).state
        val checked = backupReduce(pasted, SettingsBackupEventV2.ImportChecked).state
        val ready = assertIs<BackupPayloadCheckV2.Ready>(checked.backup.payloadCheck)
        // Counted from the payload itself: 2 sources, 2 feeds, 3 bookmarks, 0 states,
        // 2 settings keys.
        assertEquals(BackupSummaryV2(2, 2, 3, 0, 2), ready.declared)
        assertEquals(2, ready.version)

        val asked = backupReduce(checked, SettingsBackupEventV2.ImportConfirmRequested)
        assertEquals(TEST_USER_DATA_JSON, asked.state.backup.importConfirm)
        assertTrue(asked.effects.isEmpty(), "opening the confirm sheet must not import")

        val confirmed = backupReduce(asked.state, SettingsBackupEventV2.ConfirmImport)
        assertEquals(BackupOperationV2.Import, confirmed.state.backup.running)
        val effect = assertIs<SettingsBackupEffectV2.Import>(confirmed.effects.single())
        assertEquals(TEST_USER_DATA_JSON, effect.payload)

        val done = backupReduce(confirmed.state, SettingsBackupEventV2.ImportSucceeded(testSummary))
        assertNull(done.state.backup.running)
        assertEquals(testSummary, done.state.backup.lastImport)
        assertEquals("", done.state.backup.importDraft)
    }

    @Test
    fun importFailureSurfacesTheRepositoryMessageVerbatim() {
        val running = loadedBackupState().let {
            backupReduce(
                backupReduce(
                    backupReduce(it, SettingsBackupEventV2.ImportDraftChanged(TEST_USER_DATA_JSON)).state,
                    SettingsBackupEventV2.ImportChecked,
                ).state,
                SettingsBackupEventV2.ImportConfirmRequested,
            )
        }.let { backupReduce(it.state, SettingsBackupEventV2.ConfirmImport).state }

        val failed = backupReduce(
            running,
            SettingsBackupEventV2.ImportFailed("Unsupported user data format: other-tool"),
        )
        assertNull(failed.state.backup.running)
        assertEquals(
            "Unsupported user data format: other-tool",
            assertNotNull(failed.state.backup.feedback).message,
        )
        assertTrue(assertNotNull(failed.state.backup.feedback).isError)
    }

    @Test
    fun restoreRequiresASavedConfigAndAnExplicitConfirm() {
        val withoutConfig = backupReduce(loadedBackupState(config = null), SettingsBackupEventV2.RestoreRequested)
        assertTrue(withoutConfig.effects.isEmpty())
        assertFalse(withoutConfig.state.backup.restoreConfirm)
        assertTrue(assertNotNull(withoutConfig.state.backup.feedback).isError)

        val withConfig = backupReduce(loadedBackupState(stored), SettingsBackupEventV2.RestoreRequested)
        assertTrue(withConfig.state.backup.restoreConfirm)
        assertTrue(withConfig.effects.isEmpty(), "asking for confirmation must not restore")

        val cancelled = backupReduce(withConfig.state, SettingsBackupEventV2.CancelRestore)
        assertFalse(cancelled.state.backup.restoreConfirm)
        assertTrue(cancelled.effects.isEmpty())

        val confirmed = backupReduce(withConfig.state, SettingsBackupEventV2.ConfirmRestore)
        assertFalse(confirmed.state.backup.restoreConfirm)
        assertIs<SettingsBackupEffectV2.RestoreFromWebDav>(confirmed.effects.single())
    }

    @Test
    fun webDavDraftObservesTheStoredConfigIncludingItsPassword() {
        val observed = backupReduce(
            loadedBackupState(config = null).copy(backup = SettingsBackupV2()),
            SettingsBackupEventV2.ConfigObserved(stored),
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
        val cleared = backupReduce(state, SettingsBackupEventV2.PasswordChanged("")).state
        val saved = backupReduce(cleared, SettingsBackupEventV2.SaveConfigRequested)
        val effect = assertIs<SettingsBackupEffectV2.SaveConfig>(saved.effects.single())
        assertEquals("", effect.config?.password)
        assertEquals(stored.endpoint, effect.config?.endpoint)
        assertEquals(BackupOperationV2.SaveConfig, saved.state.backup.running)
        assertTrue(saved.state.backup.savingConfig)
    }

    @Test
    fun saveRequiresAValidEndpointAndNeverBuildsABadConfig() {
        val state = backupReduce(loadedBackupState(), SettingsBackupEventV2.EndpointChanged("dav.local/x"))
            .state
        val attempted = backupReduce(state, SettingsBackupEventV2.SaveConfigRequested)
        assertTrue(attempted.effects.isEmpty())
        assertEquals(
            "地址必须以 http:// 或 https:// 开头",
            assertNotNull(attempted.state.backup.feedback).message,
        )
    }

    @Test
    fun failedSaveRestoresTheLastConfirmedConfig() {
        val started = backupReduce(loadedBackupState(stored), SettingsBackupEventV2.SaveConfigRequested)
        val effect = assertIs<SettingsBackupEffectV2.SaveConfig>(started.effects.single())
        val edited = backupReduce(
            started.state,
            SettingsBackupEventV2.UsernameChanged("someone-else"),
        ).state

        val failed = backupReduce(
            edited,
            SettingsBackupEventV2.ConfigSaveFailed(effect.revision, "WebDAV PUT failed: 401"),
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
            SettingsBackupEventV2.ConfigSaveFailed(effect.revision, "late"),
        )
        assertEquals(stored.username, stale.state.backup.usernameDraft)
        assertNull(stale.state.backup.feedback)
    }

    @Test
    fun clearingTheStoredConfigNeedsConfirmAndWritesNull() {
        val asked = backupReduce(loadedBackupState(stored), SettingsBackupEventV2.ClearConfigRequested)
        assertTrue(asked.state.backup.clearConfigConfirm)
        assertTrue(asked.effects.isEmpty())

        val confirmed = backupReduce(asked.state, SettingsBackupEventV2.ConfirmClearConfig)
        assertFalse(confirmed.state.backup.clearConfigConfirm)
        val effect = assertIs<SettingsBackupEffectV2.SaveConfig>(confirmed.effects.single())
        assertNull(effect.config)
        assertEquals(BackupOperationV2.ClearConfig, confirmed.state.backup.running)

        val done = backupReduce(
            confirmed.state,
            SettingsBackupEventV2.ConfigSaveSucceeded(effect.revision, saved = null),
        )
        assertNull(done.state.backup.lastSavedConfig)
        assertEquals("", done.state.backup.endpointDraft)
    }
}
