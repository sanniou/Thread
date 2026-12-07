package ai.saniou.thread.v2.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Executes [SettingsBackupEffectV2]s. Owned by [SettingsStoreV2], which keeps the
 * state; this class only runs the I/O and dispatches the completion event.
 *
 * Two properties matter:
 * - its own [Mutex], never the appearance or network one: a slow WebDAV PUT must not
 *   block a theme change, and vice versa;
 * - every failure is forwarded verbatim ([UserDataImportReport] errors, the
 *   transport's "WebDAV GET failed: …", the file dialog's "已取消"), so the section
 *   shows what actually happened instead of a generic message.
 */
internal class SettingsBackupRunnerV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEventV2) -> Unit,
) {
    private val mutex = Mutex()
    private var job: Job? = null
    private var stopped = false

    fun execute(effect: SettingsBackupEffectV2) {
        if (stopped) return
        job = scope.launch {
            mutex.withLock { run(effect) }
        }
    }

    fun stop() {
        stopped = true
        job?.cancel()
        job = null
    }

    private suspend fun run(effect: SettingsBackupEffectV2) {
        when (effect) {
            is SettingsBackupEffectV2.SaveConfig -> saveConfig(effect)
            is SettingsBackupEffectV2.Export -> export(effect.destination)
            is SettingsBackupEffectV2.Import -> import(effect.payload)
            SettingsBackupEffectV2.ReadImportFile -> readImportFile()
            SettingsBackupEffectV2.BackupToWebDav -> backupToWebDav()
            SettingsBackupEffectV2.RestoreFromWebDav -> restoreFromWebDav()
        }
    }

    private suspend fun saveConfig(effect: SettingsBackupEffectV2.SaveConfig) {
        val result = guarded { dependencies.saveWebDavConfig(effect.config) }
        result.fold(
            onSuccess = {
                dispatch(SettingsBackupEventV2.ConfigSaveSucceeded(effect.revision, effect.config))
            },
            onFailure = { error ->
                dispatch(
                    SettingsBackupEventV2.ConfigSaveFailed(effect.revision, error.message),
                )
            },
        )
    }

    /**
     * Export always produces the payload first; only then does it write a file or the
     * clipboard. A host without a save dialog falls back to the clipboard, and a host
     * without either reports that instead of claiming a file was written.
     */
    private suspend fun export(destination: BackupDestinationV2) {
        val export = guarded { dependencies.exportUserData() }.getOrElse { error ->
            dispatch(SettingsBackupEventV2.ExportFailed(error.message))
            return
        }
        val summary = BackupSummaryV2.from(export.summary)
        val fileName = "thread-user-data-${export.exportedAtEpochMillis}.json"

        if (destination == BackupDestinationV2.File && dependencies.canSaveExportFile) {
            dependencies.saveExportFile(fileName, export.payload).fold(
                onSuccess = { path ->
                    dispatch(
                        SettingsBackupEventV2.ExportSucceeded(summary, destinationLabel = path),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        SettingsBackupEventV2.ExportFailed(
                            "导出未写入文件：${error.message ?: "未知错误"}（可改用「复制 JSON」）",
                        ),
                    )
                },
            )
            return
        }

        if (destination == BackupDestinationV2.Clipboard || dependencies.canCopyText) {
            if (!dependencies.canCopyText) {
                dispatch(
                    SettingsBackupEventV2.ExportFailed(
                        "当前宿主没有保存文件或剪贴板入口，导出未完成",
                    ),
                )
                return
            }
            // The capability flag is not a guarantee: the clipboard can still refuse the
            // text, and a failed write must never be reported as a saved backup.
            dependencies.copyText(export.payload).fold(
                onSuccess = {
                    dispatch(
                        SettingsBackupEventV2.ExportSucceeded(
                            summary,
                            destinationLabel = "已复制 JSON",
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        SettingsBackupEventV2.ExportFailed(
                            "导出未写入剪贴板：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
            return
        }

        dispatch(
            SettingsBackupEventV2.ExportFailed(
                "当前宿主没有保存文件的入口，可改用「复制 JSON」",
            ),
        )
    }

    private suspend fun readImportFile() {
        guarded { dependencies.readImportFile() }.fold(
            onSuccess = { dispatch(SettingsBackupEventV2.ImportFileLoaded(it)) },
            onFailure = { error ->
                dispatch(SettingsBackupEventV2.ImportFileFailed(error.message))
            },
        )
    }

    private suspend fun import(payload: String) {
        guarded { dependencies.importUserData(payload) }.fold(
            onSuccess = { report ->
                dispatch(SettingsBackupEventV2.ImportSucceeded(BackupSummaryV2.from(report.summary)))
            },
            onFailure = { error ->
                // Verbatim: duplicate ids, unknown source types and "Unsupported user
                // data format" are the importer's own words and the user needs them.
                dispatch(SettingsBackupEventV2.ImportFailed(error.message))
            },
        )
    }

    private suspend fun backupToWebDav() {
        guarded { dependencies.backupToWebDav() }.fold(
            onSuccess = { export ->
                dispatch(
                    SettingsBackupEventV2.BackupToWebDavSucceeded(
                        BackupSummaryV2.from(export.summary),
                    ),
                )
            },
            onFailure = { error ->
                dispatch(SettingsBackupEventV2.BackupToWebDavFailed(error.message))
            },
        )
    }

    private suspend fun restoreFromWebDav() {
        guarded { dependencies.restoreFromWebDav() }.fold(
            onSuccess = { report ->
                dispatch(
                    SettingsBackupEventV2.RestoreSucceeded(BackupSummaryV2.from(report.summary)),
                )
            },
            onFailure = { error ->
                dispatch(SettingsBackupEventV2.RestoreFailed(error.message))
            },
        )
    }

    private suspend fun <T> guarded(block: suspend () -> Result<T>): Result<T> = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
