package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.sync.WebDavRemoteChangedException

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Executes [SettingsBackupEffect]s. Owned by [SettingsStore], which keeps the
 * state; this class only runs the I/O and dispatches the completion event.
 *
 * Two properties matter:
 * - its own [Mutex], never the appearance or network one: a slow WebDAV PUT must not
 *   block a theme change, and vice versa;
 * - every failure is forwarded verbatim ([UserDataImportReport] errors, the
 *   transport's "WebDAV GET failed: …", the file dialog's "已取消"), so the section
 *   shows what actually happened instead of a generic message.
 */
internal class SettingsBackupRunner(
    private val dependencies: SettingsDependencies,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEvent) -> Unit,
) {
    private val mutex = Mutex()
    private var job: Job? = null
    private var stopped = false

    fun execute(effect: SettingsBackupEffect) {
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

    private suspend fun run(effect: SettingsBackupEffect) {
        when (effect) {
            is SettingsBackupEffect.SaveConfig -> saveConfig(effect)
            is SettingsBackupEffect.Export -> export(effect.destination)
            is SettingsBackupEffect.Import -> import(effect.payload)
            SettingsBackupEffect.ReadImportFile -> readImportFile()
            is SettingsBackupEffect.BackupToWebDav -> backupToWebDav(effect.force)
            SettingsBackupEffect.RestoreFromWebDav -> restoreFromWebDav()
        }
    }

    private suspend fun saveConfig(effect: SettingsBackupEffect.SaveConfig) {
        val result = guarded { dependencies.saveWebDavConfig(effect.config) }
        result.fold(
            onSuccess = {
                dispatch(SettingsBackupEvent.ConfigSaveSucceeded(effect.revision, effect.config))
            },
            onFailure = { error ->
                dispatch(
                    SettingsBackupEvent.ConfigSaveFailed(effect.revision, error.message),
                )
            },
        )
    }

    /**
     * Export always produces the payload first; only then does it write a file or the
     * clipboard. A host without a save dialog falls back to the clipboard, and a host
     * without either reports that instead of claiming a file was written.
     */
    private suspend fun export(destination: BackupDestination) {
        val export = guarded { dependencies.exportUserData() }.getOrElse { error ->
            dispatch(SettingsBackupEvent.ExportFailed(error.message))
            return
        }
        val summary = BackupSummary.from(export.summary)
        val fileName = "thread-user-data-${export.exportedAtEpochMillis}.json"

        if (destination == BackupDestination.File && dependencies.canSaveExportFile) {
            dependencies.saveExportFile(fileName, export.payload).fold(
                onSuccess = { path ->
                    dispatch(
                        SettingsBackupEvent.ExportSucceeded(summary, destinationLabel = path),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        SettingsBackupEvent.ExportFailed(
                            "导出未写入文件：${error.message ?: "未知错误"}（可改用「复制 JSON」）",
                        ),
                    )
                },
            )
            return
        }

        if (destination == BackupDestination.Clipboard || dependencies.canCopyText) {
            if (!dependencies.canCopyText) {
                dispatch(
                    SettingsBackupEvent.ExportFailed(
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
                        SettingsBackupEvent.ExportSucceeded(
                            summary,
                            destinationLabel = "已复制 JSON",
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        SettingsBackupEvent.ExportFailed(
                            "导出未写入剪贴板：${error.message ?: "未知错误"}",
                        ),
                    )
                },
            )
            return
        }

        dispatch(
            SettingsBackupEvent.ExportFailed(
                "当前宿主没有保存文件的入口，可改用「复制 JSON」",
            ),
        )
    }

    private suspend fun readImportFile() {
        guarded { dependencies.readImportFile() }.fold(
            onSuccess = { dispatch(SettingsBackupEvent.ImportFileLoaded(it)) },
            onFailure = { error ->
                dispatch(SettingsBackupEvent.ImportFileFailed(error.message))
            },
        )
    }

    private suspend fun import(payload: String) {
        guarded { dependencies.importUserData(payload) }.fold(
            onSuccess = { report ->
                dispatch(SettingsBackupEvent.ImportSucceeded(BackupSummary.from(report.summary)))
            },
            onFailure = { error ->
                // Verbatim: duplicate ids, unknown source types and "Unsupported user
                // data format" are the importer's own words and the user needs them.
                dispatch(SettingsBackupEvent.ImportFailed(error.message))
            },
        )
    }

    private suspend fun backupToWebDav(force: Boolean) {
        guarded { dependencies.backupToWebDav(force) }.fold(
            onSuccess = { export ->
                dispatch(
                    SettingsBackupEvent.BackupToWebDavSucceeded(
                        BackupSummary.from(export.summary),
                    ),
                )
            },
            onFailure = { error ->
                if (!force && error is WebDavRemoteChangedException) {
                    // Not a failure the reader can retry blindly: the remote has a version
                    // this device never saw, so both sides must be named before writing.
                    dispatch(SettingsBackupEvent.BackupToWebDavConflict)
                } else {
                    dispatch(SettingsBackupEvent.BackupToWebDavFailed(error.message))
                }
            },
        )
    }

    private suspend fun restoreFromWebDav() {
        guarded { dependencies.restoreFromWebDav() }.fold(
            onSuccess = { report ->
                dispatch(
                    SettingsBackupEvent.RestoreSucceeded(BackupSummary.from(report.summary)),
                )
            },
            onFailure = { error ->
                dispatch(SettingsBackupEvent.RestoreFailed(error.message))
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
