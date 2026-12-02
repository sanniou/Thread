package ai.saniou.thread.domain.usecase.sync

import ai.saniou.thread.domain.model.sync.SyncContentSummary
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.usecase.support.FakeSyncRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SyncUseCasesTest {
    private val summary = SyncContentSummary(
        sourceCount = 1,
        feedSourceCount = 2,
        bookmarkCount = 3,
        articleStateCount = 4,
        settingCount = 5,
    )
    private val export = UserDataExport(
        payload = "{\"version\":1}",
        exportedAtEpochMillis = 100,
        summary = summary,
    )

    @Test
    fun exportReturnsRepositoryPayload() = runTest {
        val repository = FakeSyncRepository().apply { exportResult = Result.success(export) }

        val result = ExportUserDataUseCase(repository)()

        assertEquals(export, result.getOrThrow())
        assertEquals(1, repository.exportCount)
    }

    @Test
    fun exportPropagatesFailure() = runTest {
        val repository = FakeSyncRepository().apply {
            exportResult = Result.failure(IllegalStateException("storage unavailable"))
        }

        val result = ExportUserDataUseCase(repository)()

        assertEquals("storage unavailable", result.exceptionOrNull()?.message)
    }

    @Test
    fun importForwardsPayload() = runTest {
        val report = UserDataImportReport(
            importedAtEpochMillis = 200,
            summary = summary,
            sourceIds = setOf("nmb"),
            feedSourceIds = setOf("f1"),
        )
        val repository = FakeSyncRepository().apply { importResult = Result.success(report) }

        val result = ImportUserDataUseCase(repository)("{\"version\":1}")

        assertEquals(report, result.getOrThrow())
        assertEquals(listOf("{\"version\":1}"), repository.importedPayloads)
    }

    @Test
    fun observeConfigReturnsRepositoryFlow() = runTest {
        val config = WebDavConfig(endpoint = "https://dav.example.com")
        val repository = FakeSyncRepository().apply { configFlow = flowOf(config) }

        val result = ObserveWebDavConfigUseCase(repository)().toList()

        assertEquals(listOf(config), result)
    }

    @Test
    fun saveConfigForwardsValue() = runTest {
        val repository = FakeSyncRepository()
        val config = WebDavConfig(endpoint = "https://dav.example.com", username = "u")

        SaveWebDavConfigUseCase(repository)(config)

        assertEquals(listOf<WebDavConfig?>(config), repository.savedConfigs)
    }

    @Test
    fun saveConfigAllowsClearing() = runTest {
        val repository = FakeSyncRepository()

        SaveWebDavConfigUseCase(repository)(null)

        assertEquals(listOf<WebDavConfig?>(null), repository.savedConfigs)
    }

    @Test
    fun backupReturnsExportResult() = runTest {
        val repository = FakeSyncRepository().apply { backupResult = Result.success(export) }

        val result = BackupToWebDavUseCase(repository)()

        assertSame(export, result.getOrThrow())
        assertEquals(1, repository.backupCount)
    }

    @Test
    fun restoreReturnsImportResult() = runTest {
        val report = UserDataImportReport(
            importedAtEpochMillis = 300,
            summary = summary,
            sourceIds = emptySet(),
            feedSourceIds = emptySet(),
        )
        val repository = FakeSyncRepository().apply { restoreResult = Result.success(report) }

        val result = RestoreFromWebDavUseCase(repository)()

        assertEquals(report, result.getOrThrow())
        assertEquals(1, repository.restoreCount)
    }

    @Test
    fun backupFailureIsPropagated() = runTest {
        val repository = FakeSyncRepository().apply {
            backupResult = Result.failure(IllegalStateException("webdav unauthorized"))
        }

        val result = BackupToWebDavUseCase(repository)()

        assertTrue(result.isFailure)
        assertEquals("webdav unauthorized", result.exceptionOrNull()?.message)
    }

    @Test
    fun restoreFailureIsPropagated() = runTest {
        val repository = FakeSyncRepository().apply {
            restoreResult = Result.failure(IllegalArgumentException("bad snapshot"))
        }

        val result = RestoreFromWebDavUseCase(repository)()

        assertEquals("bad snapshot", result.exceptionOrNull()?.message)
    }
}
