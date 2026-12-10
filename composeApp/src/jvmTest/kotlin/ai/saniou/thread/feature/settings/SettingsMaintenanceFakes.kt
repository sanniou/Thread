package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.platform.ThreadStorageSnapshot
import ai.saniou.thread.domain.model.sync.SyncContentSummary
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Fake for the backup/storage members of the Settings port.
 *
 * It delegates everything the page already had to [FakeSettingsDependencies], so the
 * appearance/network behaviour other tests rely on stays identical, and records the
 * real calls the new slices make. [exportGate] lets a test hold an operation in flight
 * deterministically instead of racing a timer.
 */
class FakeMaintenanceDependencies(
    private val base: FakeSettingsDependencies = FakeSettingsDependencies(),
) : SettingsDependencies by base {

    private val webDav = MutableStateFlow<WebDavConfig?>(null)

    var exportResult: Result<UserDataExport> = Result.success(testExport)
    var importResult: Result<UserDataImportReport> = Result.success(testImportReport)
    var backupResult: Result<UserDataExport> = Result.success(testExport)
    var restoreResult: Result<UserDataImportReport> = Result.success(testImportReport)
    var configSaveResult: Result<Unit> = Result.success(Unit)

    /** Sizes handed out in order; the last one repeats. */
    var storageSizes: List<ThreadStorageSnapshot> = listOf(testStorageSnapshot)
    var clearFreedBytes: Result<Long> = Result.success(600L)
    var clearHistoryResult: Result<Unit> = Result.success(Unit)
    var clearDraftsResult: Result<Int> = Result.success(3)
    var storageReadError: Throwable? = null

    val savedConfigs: MutableList<WebDavConfig?> = mutableListOf()
    val exports: MutableList<BackupDestination> = mutableListOf()
    val imports: MutableList<String> = mutableListOf()
    var backupCalls: Int = 0
        private set
    val backupForces: MutableList<Boolean> = mutableListOf()
    var restoreCalls: Int = 0
        private set
    var clearImageCacheCalls: Int = 0
        private set
    var clearHistoryCalls: Int = 0
        private set
    var clearDraftsCalls: Int = 0
        private set
    var storageReads: Int = 0
        private set
    val copiedTexts: MutableList<String> = mutableListOf()
    val savedFiles: MutableList<Pair<String, String>> = mutableListOf()

    /** A clipboard that fails must turn an export into a failure, not a saved backup. */
    var copyResult: Result<Unit> = Result.success(Unit)

    var canSaveFileFake: Boolean = true

    /** Holds [exportUserData] (and therefore the running state) until completed. */
    var exportGate: CompletableDeferred<Unit>? = null

    var savedFileResult: Result<String> = Result.success("/tmp/thread-user-data.json")
    var readImportFileResult: Result<String> = Result.success("")

    override suspend fun exportUserData(): Result<UserDataExport> {
        exportGate?.await()
        return exportResult
    }

    override suspend fun importUserData(payload: String): Result<UserDataImportReport> {
        imports += payload
        return importResult
    }

    override fun observeWebDavConfig(): Flow<WebDavConfig?> = webDav

    override suspend fun saveWebDavConfig(config: WebDavConfig?): Result<Unit> {
        savedConfigs += config
        return configSaveResult.onSuccess { webDav.value = config }
    }

    override suspend fun backupToWebDav(force: Boolean): Result<UserDataExport> {
        backupCalls += 1
        backupForces += force
        return backupResult
    }

    override suspend fun restoreFromWebDav(): Result<UserDataImportReport> {
        restoreCalls += 1
        return restoreResult
    }

    override val canSaveExportFile: Boolean get() = canSaveFileFake

    override suspend fun saveExportFile(fileName: String, payload: String): Result<String> {
        savedFiles += fileName to payload
        return savedFileResult
    }

    override val canReadImportFile: Boolean get() = true

    override suspend fun readImportFile(): Result<String> = readImportFileResult

    override fun copyText(text: String): Result<Unit> {
        copiedTexts += text
        return copyResult
    }

    override val canCopyText: Boolean get() = true

    override suspend fun storageSnapshot(): Result<ThreadStorageSnapshot> {
        storageReads += 1
        storageReadError?.let { return Result.failure(it) }
        val index = (storageReads - 1).coerceAtMost(storageSizes.lastIndex)
        return Result.success(storageSizes[index])
    }

    override suspend fun clearImageCache(): Result<Long> {
        clearImageCacheCalls += 1
        return clearFreedBytes
    }

    override suspend fun clearHistory(): Result<Unit> {
        clearHistoryCalls += 1
        return clearHistoryResult
    }

    override suspend fun clearDrafts(): Result<Int> {
        clearDraftsCalls += 1
        return clearDraftsResult
    }

    fun emitConfig(config: WebDavConfig?) {
        webDav.value = config
    }
}

val testSummary: BackupSummary = BackupSummary(
    sourceCount = 2,
    feedSourceCount = 5,
    bookmarkCount = 7,
    articleStateCount = 11,
    settingCount = 3,
)

val testExport: UserDataExport = UserDataExport(
    payload = TEST_USER_DATA_JSON,
    exportedAtEpochMillis = 1_700_000_000_000,
    summary = SyncContentSummary(
        sourceCount = 2,
        feedSourceCount = 5,
        bookmarkCount = 7,
        articleStateCount = 11,
        settingCount = 3,
    ),
)

val testImportReport: UserDataImportReport = UserDataImportReport(
    importedAtEpochMillis = 1_700_000_001_000,
    summary = SyncContentSummary(
        sourceCount = 1,
        feedSourceCount = 2,
        bookmarkCount = 3,
        articleStateCount = 4,
        settingCount = 5,
    ),
    sourceIds = setOf("tieba"),
    feedSourceIds = setOf("hn"),
)

val testStorageSnapshot: ThreadStorageSnapshot = ThreadStorageSnapshot(
    databaseBytes = 1000,
    imageCacheBytes = 2_000_000,
    databasePath = "/home/user/.thread",
    imageCachePath = "/home/user/.cache/SketchImageLoader",
)

/** After a clear: a *new* measurement, not the pre-clear one. */
val testStorageAfterClear: ThreadStorageSnapshot = testStorageSnapshot.copy(
    databaseBytes = 400,
    imageCacheBytes = 1_400_000,
)

/** A payload with the app's own envelope markers and counted arrays. */
const val TEST_USER_DATA_JSON: String = """
{
  "format": "thread-user-data",
  "version": 2,
  "exportedAtEpochMillis": 1700000000000,
  "sources": [{"id": "tieba"}, {"id": "nmb"}],
  "feedSources": [{"id": "hn"}, {"id": "lobsters"}],
  "bookmarks": [{"id": "b1"}, {"id": "b2"}, {"id": "b3"}],
  "articleStates": [],
  "settings": {"themeMode": "PAPER", "fontScale": "1.0"}
}
"""

/** Backup state that already observed the stored config. */
fun loadedBackupState(config: WebDavConfig? = null): SettingsState = loadedSettingsState().copy(
    backup = SettingsBackup(
        config = config,
        lastSavedConfig = config,
        configLoaded = true,
        endpointDraft = config?.endpoint.orEmpty(),
        usernameDraft = config?.username.orEmpty(),
        passwordDraft = config?.password.orEmpty(),
        canSaveFile = true,
        canCopyText = true,
        canReadFile = true,
    ),
    storage = SettingsStorage(snapshot = testStorageSnapshot, loaded = true),
)

fun backupReduce(state: SettingsState, event: SettingsBackupEvent): SettingsReduction =
    SettingsReducer.reduce(state, event)

fun storageReduce(state: SettingsState, event: SettingsStorageEvent): SettingsReduction =
    SettingsReducer.reduce(state, event)
