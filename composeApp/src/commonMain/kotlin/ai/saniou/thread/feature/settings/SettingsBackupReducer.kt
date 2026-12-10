package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.sync.WebDavConfig

/**
 * Reducer for the backup slice of Settings.
 *
 * Same contract as [SettingsNetworkReducer], on its own revision counter:
 * - the WebDAV form is a commit-on-demand form, not an optimistic control: the draft
 *   is edited freely and only [SettingsBackupEvent.SaveConfigRequested] writes;
 * - [SettingsBackup.lastSavedConfig] is the rollback floor: a failed write restores
 *   the drafts to the value the repository last confirmed and says so inline;
 * - results for older revisions are dropped, so a slow write cannot overwrite a newer
 *   edit;
 * - one operation at a time: while [SettingsBackup.running] is set, new starts are
 *   ignored instead of queueing work the user cannot see;
 * - destructive actions (import, restore, clearing the stored config) need an explicit
 *   confirm, and the confirm is only offered after the payload passed the local check.
 */
internal object SettingsBackupReducer {

    fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        when (event) {
            is SettingsBackupEvent.CapabilitiesObserved -> withBackup(state) {
                it.copy(
                    canSaveFile = event.canSaveFile,
                    canCopyText = event.canCopyText,
                    canReadFile = event.canReadFile,
                )
            }

            is SettingsBackupEvent.ConfigObserved -> onConfigObserved(state, event.config)
            is SettingsBackupEvent.ConfigObserveFailed -> withBackup(state) {
                it.copy(feedback = BackupFeedback(event.message, isError = true))
            }

            is SettingsBackupEvent.EndpointChanged -> onDraftChanged(state) {
                it.copy(endpointDraft = event.value)
            }

            is SettingsBackupEvent.UsernameChanged -> onDraftChanged(state) {
                it.copy(usernameDraft = event.value)
            }

            is SettingsBackupEvent.PasswordChanged -> onDraftChanged(state) {
                it.copy(passwordDraft = event.value)
            }

            SettingsBackupEvent.SaveConfigRequested -> onSaveConfigRequested(state)
            SettingsBackupEvent.ClearConfigRequested -> withBackup(state) { it.copy(clearConfigConfirm = true) }
            SettingsBackupEvent.CancelClearConfig -> withBackup(state) { it.copy(clearConfigConfirm = false) }

            SettingsBackupEvent.ConfirmClearConfig -> onConfirmClearConfig(state)

            is SettingsBackupEvent.ConfigSaveSucceeded -> onConfigSaveSucceeded(
                state = state,
                revision = event.revision,
                saved = event.saved,
            )

            is SettingsBackupEvent.ConfigSaveFailed ->
                onConfigSaveFailed(state, event.revision, event.message)

            is SettingsBackupEvent.ExportRequested -> onExportRequested(state, event.destination)
            is SettingsBackupEvent.ExportSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastExport = event.summary,
                    lastExportDestination = event.destinationLabel,
                    feedback = BackupFeedback("已导出 · ${event.destinationLabel}"),
                )
            }

            is SettingsBackupEvent.ExportFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedback(event.message ?: "导出失败", isError = true))
            }

            is SettingsBackupEvent.ImportDraftChanged -> withBackup(state) {
                it.copy(
                    importDraft = event.value,
                    // The old verdict is about the old payload.
                    payloadCheck = BackupPayloadCheck.Empty,
                    importConfirm = null,
                )
            }

            SettingsBackupEvent.ImportFileRequested -> onImportFileRequested(state)
            is SettingsBackupEvent.ImportFileLoaded -> onImportFileLoaded(state, event.payload)
            is SettingsBackupEvent.ImportFileFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedback(it.fileErrorMessage(event.message), isError = true))
            }

            SettingsBackupEvent.ImportChecked -> onImportChecked(state)
            SettingsBackupEvent.ImportConfirmRequested -> onImportConfirmRequested(state)
            SettingsBackupEvent.CancelImport -> withBackup(state) { it.copy(importConfirm = null) }
            SettingsBackupEvent.ConfirmImport -> onConfirmImport(state)
            is SettingsBackupEvent.ImportSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastImport = event.summary,
                    payloadCheck = BackupPayloadCheck.Empty,
                    importDraft = "",
                    feedback = BackupFeedback("导入完成 · ${event.summary.line}"),
                )
            }

            is SettingsBackupEvent.ImportFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedback(event.message ?: "导入失败", isError = true))
            }

            SettingsBackupEvent.BackupToWebDavRequested -> onBackupRequested(state)
            is SettingsBackupEvent.BackupToWebDavSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastBackup = event.summary,
                    feedback = BackupFeedback("已备份到 WebDAV · ${event.summary.line}"),
                )
            }

            is SettingsBackupEvent.BackupToWebDavFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedback(event.message ?: "备份失败", isError = true))
            }

            SettingsBackupEvent.BackupToWebDavConflict -> withBackup(state) {
                it.copy(
                    running = null,
                    webDavConflict = true,
                    feedback = BackupFeedback("远程备份已更新，请选择保留本机或使用远程版本"),
                )
            }

            SettingsBackupEvent.CancelWebDavConflict -> withBackup(state) {
                it.copy(webDavConflict = false)
            }

            SettingsBackupEvent.WebDavKeepLocal -> onWebDavKeepLocal(state)
            SettingsBackupEvent.WebDavUseRemote -> onWebDavUseRemote(state)

            SettingsBackupEvent.RestoreRequested -> onRestoreRequested(state)
            SettingsBackupEvent.CancelRestore -> withBackup(state) { it.copy(restoreConfirm = false) }

            SettingsBackupEvent.ConfirmRestore -> onConfirmRestore(state)
            is SettingsBackupEvent.RestoreSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastImport = event.summary,
                    feedback = BackupFeedback("已从 WebDAV 恢复 · ${event.summary.line}"),
                )
            }

            is SettingsBackupEvent.RestoreFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedback(event.message ?: "恢复失败", isError = true))
            }

            SettingsBackupEvent.DismissBackupFeedback -> withBackup(state) { it.copy(feedback = null) }

            // Not a backup event; the caller only routes backup events here.
            else -> state.reduction()
        }

    private fun onConfigObserved(
        state: SettingsState,
        config: WebDavConfig?,
    ): SettingsReduction {
        val backup = state.backup
        // A write in flight already holds a newer value; the repository emission is
        // the previous one, so only the loaded flag may change.
        if (backup.savingConfig || backup.running == BackupOperation.SaveConfig) {
            return withBackup(state) { it.copy(configLoaded = true) }
        }
        val firstLoad = !backup.configLoaded
        return withBackup(state) {
            it.copy(
                config = config,
                lastSavedConfig = config,
                configLoaded = true,
                endpointDraft = if (firstLoad || !it.configDirty) {
                    config?.endpoint.orEmpty()
                } else {
                    it.endpointDraft
                },
                usernameDraft = if (firstLoad || !it.configDirty) {
                    config?.username.orEmpty()
                } else {
                    it.usernameDraft
                },
                // The repository hands the stored password back, so the draft carries
                // the real value: saving an untouched form keeps it, and a blank field
                // is the user clearing it.
                passwordDraft = if (firstLoad || !it.configDirty) {
                    config?.password.orEmpty()
                } else {
                    it.passwordDraft
                },
                configDirty = if (firstLoad) false else it.configDirty,
                feedback = null,
            )
        }
    }

    private fun onDraftChanged(
        state: SettingsState,
        transform: (SettingsBackup) -> SettingsBackup,
    ): SettingsReduction =
        withBackup(state) { transform(it).copy(configDirty = true, feedback = null) }

    private fun onSaveConfigRequested(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.configLoaded) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedback("正在读取已保存的 WebDAV 配置", isError = true))
            }
        }
        backup.endpointError?.let { error ->
            return withBackup(state) { it.copy(feedback = BackupFeedback(error, isError = true)) }
        }
        backup.usernameError?.let { error ->
            return withBackup(state) { it.copy(feedback = BackupFeedback(error, isError = true)) }
        }
        val config = BackupValidation.toConfig(
            endpoint = backup.endpointDraft,
            username = backup.usernameDraft,
            password = backup.passwordDraft,
        )
        val revision = backup.configRevision + 1
        val next = state.copy(
            backup = backup.copy(
                savingConfig = true,
                running = BackupOperation.SaveConfig,
                configRevision = revision,
                configDirty = false,
                feedback = null,
            ),
        )
        return SettingsReduction(
            next,
            listOf(SettingsBackupEffect.SaveConfig(config, revision)),
        )
    }

    private fun onConfirmClearConfig(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (backup.lastSavedConfig == null) {
            return withBackup(state) {
                it.copy(
                    clearConfigConfirm = false,
                    feedback = BackupFeedback("没有已保存的 WebDAV 配置", isError = true),
                )
            }
        }
        val revision = backup.configRevision + 1
        val next = state.copy(
            backup = backup.copy(
                clearConfigConfirm = false,
                savingConfig = true,
                running = BackupOperation.ClearConfig,
                configRevision = revision,
                feedback = null,
            ),
        )
        return SettingsReduction(
            next,
            listOf(SettingsBackupEffect.SaveConfig(config = null, revision = revision)),
        )
    }

    private fun onConfigSaveSucceeded(
        state: SettingsState,
        revision: Long,
        saved: WebDavConfig?,
    ): SettingsReduction {
        val backup = state.backup
        if (revision != backup.configRevision) return state.reduction()
        return withBackup(state) {
            it.copy(
                config = saved,
                // Even a clear persisted something (the deletion); it is the new floor.
                lastSavedConfig = saved,
                endpointDraft = saved?.endpoint.orEmpty(),
                usernameDraft = saved?.username.orEmpty(),
                passwordDraft = saved?.password.orEmpty(),
                configDirty = false,
                savingConfig = false,
                running = null,
                feedback = BackupFeedback(
                    if (saved == null) "已清除 WebDAV 配置" else "WebDAV 配置已保存",
                ),
            )
        }
    }

    private fun onConfigSaveFailed(
        state: SettingsState,
        revision: Long,
        message: String?,
    ): SettingsReduction {
        val backup = state.backup
        if (revision != backup.configRevision) return state.reduction()
        val floor = backup.lastSavedConfig
        return withBackup(state) {
            it.copy(
                config = floor,
                endpointDraft = floor?.endpoint.orEmpty(),
                usernameDraft = floor?.username.orEmpty(),
                passwordDraft = floor?.password.orEmpty(),
                configDirty = false,
                savingConfig = false,
                running = null,
                feedback = BackupFeedback(
                    message ?: "WebDAV 配置未保存，已恢复上一次的值",
                    isError = true,
                ),
            )
        }
    }

    private fun onExportRequested(
        state: SettingsState,
        destination: BackupDestination,
    ): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        val next = state.copy(
            backup = backup.copy(running = BackupOperation.Export, feedback = null),
        )
        return SettingsReduction(next, listOf(SettingsBackupEffect.Export(destination)))
    }

    private fun onImportFileRequested(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.canReadFile) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedback("当前宿主没有选择文件的入口", isError = true))
            }
        }
        val next = state.copy(
            backup = backup.copy(running = BackupOperation.Import, feedback = null),
        )
        return SettingsReduction(next, listOf(SettingsBackupEffect.ReadImportFile))
    }

    private fun onImportFileLoaded(state: SettingsState, payload: String): SettingsReduction {
        val check = if (BackupValidation.tooLarge(payload)) {
            BackupPayloadCheck.Rejected("文件超过 8 MB，桌面导入对话框也会拒绝")
        } else {
            BackupValidation.inspect(payload)
        }
        return withBackup(state) {
            it.copy(
                running = null,
                importDraft = payload,
                payloadCheck = check,
                importConfirm = null,
            )
        }
    }

    private fun SettingsBackup.fileErrorMessage(message: String?): String = message ?: "读取文件失败"

    private fun onImportChecked(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        val check = if (BackupValidation.tooLarge(backup.importDraft)) {
            BackupPayloadCheck.Rejected("文件超过 8 MB，桌面导入对话框也会拒绝")
        } else {
            BackupValidation.inspect(backup.importDraft)
        }
        return withBackup(state) { it.copy(payloadCheck = check, importConfirm = null) }
    }

    private fun onImportConfirmRequested(state: SettingsState): SettingsReduction {
        val backup = state.backup
        val check = backup.payloadCheck
        if (backup.running != null || check !is BackupPayloadCheck.Ready) {
            return state.reduction()
        }
        return withBackup(state) { it.copy(importConfirm = backup.importDraft) }
    }

    private fun onConfirmImport(state: SettingsState): SettingsReduction {
        val backup = state.backup
        val payload = backup.importConfirm ?: return state.reduction()
        if (backup.running != null) return state.reduction()
        val next = state.copy(
            backup = backup.copy(
                running = BackupOperation.Import,
                importConfirm = null,
                feedback = null,
            ),
        )
        return SettingsReduction(next, listOf(SettingsBackupEffect.Import(payload)))
    }

    private fun onBackupRequested(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.configLoaded) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedback("正在读取已保存的 WebDAV 配置", isError = true))
            }
        }
        if (backup.lastSavedConfig == null) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedback("请先保存 WebDAV 配置", isError = true))
            }
        }
        val next = state.copy(
            backup = backup.copy(running = BackupOperation.Backup, feedback = null),
        )
        return SettingsReduction(next, listOf(SettingsBackupEffect.BackupToWebDav()))
    }

    /** 保留本机: explicit force backup, the only path that overwrites without If-Match. */
    private fun onWebDavKeepLocal(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null || !backup.webDavConflict) return state.reduction()
        val next = state.copy(
            backup = backup.copy(
                webDavConflict = false,
                running = BackupOperation.Backup,
                feedback = null,
            ),
        )
        return SettingsReduction(next, listOf(SettingsBackupEffect.BackupToWebDav(force = true)))
    }

    /** 使用远程: the normal restore confirm path, so the overwrite stays explicit. */
    private fun onWebDavUseRemote(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null || !backup.webDavConflict) return state.reduction()
        return withBackup(state) {
            it.copy(webDavConflict = false, restoreConfirm = true)
        }
    }

    private fun onRestoreRequested(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.configLoaded) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedback("正在读取已保存的 WebDAV 配置", isError = true))
            }
        }
        if (backup.lastSavedConfig == null) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedback("请先保存 WebDAV 配置", isError = true))
            }
        }
        return withBackup(state) { it.copy(restoreConfirm = true) }
    }

    private fun onConfirmRestore(state: SettingsState): SettingsReduction {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        val next = state.copy(
            backup = backup.copy(
                restoreConfirm = false,
                running = BackupOperation.Restore,
                feedback = null,
            ),
        )
        return SettingsReduction(next, listOf(SettingsBackupEffect.RestoreFromWebDav))
    }
}

internal fun withBackup(
    state: SettingsState,
    vararg effects: SettingsEffect,
    transform: (SettingsBackup) -> SettingsBackup,
): SettingsReduction = state.copy(backup = transform(state.backup)).reduction(*effects)
