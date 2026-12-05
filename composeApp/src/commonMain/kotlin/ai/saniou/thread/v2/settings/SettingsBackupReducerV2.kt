package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.sync.WebDavConfig

/**
 * Reducer for the backup slice of Settings.
 *
 * Same contract as [SettingsNetworkReducerV2], on its own revision counter:
 * - the WebDAV form is a commit-on-demand form, not an optimistic control: the draft
 *   is edited freely and only [SettingsBackupEventV2.SaveConfigRequested] writes;
 * - [SettingsBackupV2.lastSavedConfig] is the rollback floor: a failed write restores
 *   the drafts to the value the repository last confirmed and says so inline;
 * - results for older revisions are dropped, so a slow write cannot overwrite a newer
 *   edit;
 * - one operation at a time: while [SettingsBackupV2.running] is set, new starts are
 *   ignored instead of queueing work the user cannot see;
 * - destructive actions (import, restore, clearing the stored config) need an explicit
 *   confirm, and the confirm is only offered after the payload passed the local check.
 */
internal object SettingsBackupReducerV2 {

    fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        when (event) {
            is SettingsBackupEventV2.CapabilitiesObserved -> withBackup(state) {
                it.copy(
                    canSaveFile = event.canSaveFile,
                    canCopyText = event.canCopyText,
                    canReadFile = event.canReadFile,
                )
            }

            is SettingsBackupEventV2.ConfigObserved -> onConfigObserved(state, event.config)
            is SettingsBackupEventV2.ConfigObserveFailed -> withBackup(state) {
                it.copy(feedback = BackupFeedbackV2(event.message, isError = true))
            }

            is SettingsBackupEventV2.EndpointChanged -> onDraftChanged(state) {
                it.copy(endpointDraft = event.value)
            }

            is SettingsBackupEventV2.UsernameChanged -> onDraftChanged(state) {
                it.copy(usernameDraft = event.value)
            }

            is SettingsBackupEventV2.PasswordChanged -> onDraftChanged(state) {
                it.copy(passwordDraft = event.value)
            }

            SettingsBackupEventV2.SaveConfigRequested -> onSaveConfigRequested(state)
            SettingsBackupEventV2.ClearConfigRequested -> withBackup(state) { it.copy(clearConfigConfirm = true) }
            SettingsBackupEventV2.CancelClearConfig -> withBackup(state) { it.copy(clearConfigConfirm = false) }

            SettingsBackupEventV2.ConfirmClearConfig -> onConfirmClearConfig(state)

            is SettingsBackupEventV2.ConfigSaveSucceeded -> onConfigSaveSucceeded(
                state = state,
                revision = event.revision,
                saved = event.saved,
            )

            is SettingsBackupEventV2.ConfigSaveFailed ->
                onConfigSaveFailed(state, event.revision, event.message)

            is SettingsBackupEventV2.ExportRequested -> onExportRequested(state, event.destination)
            is SettingsBackupEventV2.ExportSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastExport = event.summary,
                    lastExportDestination = event.destinationLabel,
                    feedback = BackupFeedbackV2("已导出 · ${event.destinationLabel}"),
                )
            }

            is SettingsBackupEventV2.ExportFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedbackV2(event.message ?: "导出失败", isError = true))
            }

            is SettingsBackupEventV2.ImportDraftChanged -> withBackup(state) {
                it.copy(
                    importDraft = event.value,
                    // The old verdict is about the old payload.
                    payloadCheck = BackupPayloadCheckV2.Empty,
                    importConfirm = null,
                )
            }

            SettingsBackupEventV2.ImportFileRequested -> onImportFileRequested(state)
            is SettingsBackupEventV2.ImportFileLoaded -> onImportFileLoaded(state, event.payload)
            is SettingsBackupEventV2.ImportFileFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedbackV2(it.fileErrorMessage(event.message), isError = true))
            }

            SettingsBackupEventV2.ImportChecked -> onImportChecked(state)
            SettingsBackupEventV2.ImportConfirmRequested -> onImportConfirmRequested(state)
            SettingsBackupEventV2.CancelImport -> withBackup(state) { it.copy(importConfirm = null) }
            SettingsBackupEventV2.ConfirmImport -> onConfirmImport(state)
            is SettingsBackupEventV2.ImportSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastImport = event.summary,
                    payloadCheck = BackupPayloadCheckV2.Empty,
                    importDraft = "",
                    feedback = BackupFeedbackV2("导入完成 · ${event.summary.line}"),
                )
            }

            is SettingsBackupEventV2.ImportFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedbackV2(event.message ?: "导入失败", isError = true))
            }

            SettingsBackupEventV2.BackupToWebDavRequested -> onBackupRequested(state)
            is SettingsBackupEventV2.BackupToWebDavSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastBackup = event.summary,
                    feedback = BackupFeedbackV2("已备份到 WebDAV · ${event.summary.line}"),
                )
            }

            is SettingsBackupEventV2.BackupToWebDavFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedbackV2(event.message ?: "备份失败", isError = true))
            }

            SettingsBackupEventV2.RestoreRequested -> onRestoreRequested(state)
            SettingsBackupEventV2.CancelRestore -> withBackup(state) { it.copy(restoreConfirm = false) }

            SettingsBackupEventV2.ConfirmRestore -> onConfirmRestore(state)
            is SettingsBackupEventV2.RestoreSucceeded -> withBackup(state) {
                it.copy(
                    running = null,
                    lastImport = event.summary,
                    feedback = BackupFeedbackV2("已从 WebDAV 恢复 · ${event.summary.line}"),
                )
            }

            is SettingsBackupEventV2.RestoreFailed -> withBackup(state) {
                it.copy(running = null, feedback = BackupFeedbackV2(event.message ?: "恢复失败", isError = true))
            }

            SettingsBackupEventV2.DismissBackupFeedback -> withBackup(state) { it.copy(feedback = null) }

            // Not a backup event; the caller only routes backup events here.
            else -> state.reduction()
        }

    private fun onConfigObserved(
        state: SettingsStateV2,
        config: WebDavConfig?,
    ): SettingsReductionV2 {
        val backup = state.backup
        // A write in flight already holds a newer value; the repository emission is
        // the previous one, so only the loaded flag may change.
        if (backup.savingConfig || backup.running == BackupOperationV2.SaveConfig) {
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
        state: SettingsStateV2,
        transform: (SettingsBackupV2) -> SettingsBackupV2,
    ): SettingsReductionV2 =
        withBackup(state) { transform(it).copy(configDirty = true, feedback = null) }

    private fun onSaveConfigRequested(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.configLoaded) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedbackV2("正在读取已保存的 WebDAV 配置", isError = true))
            }
        }
        backup.endpointError?.let { error ->
            return withBackup(state) { it.copy(feedback = BackupFeedbackV2(error, isError = true)) }
        }
        backup.usernameError?.let { error ->
            return withBackup(state) { it.copy(feedback = BackupFeedbackV2(error, isError = true)) }
        }
        val config = BackupValidationV2.toConfig(
            endpoint = backup.endpointDraft,
            username = backup.usernameDraft,
            password = backup.passwordDraft,
        )
        val revision = backup.configRevision + 1
        val next = state.copy(
            backup = backup.copy(
                savingConfig = true,
                running = BackupOperationV2.SaveConfig,
                configRevision = revision,
                configDirty = false,
                feedback = null,
            ),
        )
        return SettingsReductionV2(
            next,
            listOf(SettingsBackupEffectV2.SaveConfig(config, revision)),
        )
    }

    private fun onConfirmClearConfig(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (backup.lastSavedConfig == null) {
            return withBackup(state) {
                it.copy(
                    clearConfigConfirm = false,
                    feedback = BackupFeedbackV2("没有已保存的 WebDAV 配置", isError = true),
                )
            }
        }
        val revision = backup.configRevision + 1
        val next = state.copy(
            backup = backup.copy(
                clearConfigConfirm = false,
                savingConfig = true,
                running = BackupOperationV2.ClearConfig,
                configRevision = revision,
                feedback = null,
            ),
        )
        return SettingsReductionV2(
            next,
            listOf(SettingsBackupEffectV2.SaveConfig(config = null, revision = revision)),
        )
    }

    private fun onConfigSaveSucceeded(
        state: SettingsStateV2,
        revision: Long,
        saved: WebDavConfig?,
    ): SettingsReductionV2 {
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
                feedback = BackupFeedbackV2(
                    if (saved == null) "已清除 WebDAV 配置" else "WebDAV 配置已保存",
                ),
            )
        }
    }

    private fun onConfigSaveFailed(
        state: SettingsStateV2,
        revision: Long,
        message: String?,
    ): SettingsReductionV2 {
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
                feedback = BackupFeedbackV2(
                    message ?: "WebDAV 配置未保存，已恢复上一次的值",
                    isError = true,
                ),
            )
        }
    }

    private fun onExportRequested(
        state: SettingsStateV2,
        destination: BackupDestinationV2,
    ): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        val next = state.copy(
            backup = backup.copy(running = BackupOperationV2.Export, feedback = null),
        )
        return SettingsReductionV2(next, listOf(SettingsBackupEffectV2.Export(destination)))
    }

    private fun onImportFileRequested(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.canReadFile) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedbackV2("当前宿主没有选择文件的入口", isError = true))
            }
        }
        val next = state.copy(
            backup = backup.copy(running = BackupOperationV2.Import, feedback = null),
        )
        return SettingsReductionV2(next, listOf(SettingsBackupEffectV2.ReadImportFile))
    }

    private fun onImportFileLoaded(state: SettingsStateV2, payload: String): SettingsReductionV2 {
        val check = if (BackupValidationV2.tooLarge(payload)) {
            BackupPayloadCheckV2.Rejected("文件超过 8 MB，桌面导入对话框也会拒绝")
        } else {
            BackupValidationV2.inspect(payload)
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

    private fun SettingsBackupV2.fileErrorMessage(message: String?): String = message ?: "读取文件失败"

    private fun onImportChecked(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        val check = if (BackupValidationV2.tooLarge(backup.importDraft)) {
            BackupPayloadCheckV2.Rejected("文件超过 8 MB，桌面导入对话框也会拒绝")
        } else {
            BackupValidationV2.inspect(backup.importDraft)
        }
        return withBackup(state) { it.copy(payloadCheck = check, importConfirm = null) }
    }

    private fun onImportConfirmRequested(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        val check = backup.payloadCheck
        if (backup.running != null || check !is BackupPayloadCheckV2.Ready) {
            return state.reduction()
        }
        return withBackup(state) { it.copy(importConfirm = backup.importDraft) }
    }

    private fun onConfirmImport(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        val payload = backup.importConfirm ?: return state.reduction()
        if (backup.running != null) return state.reduction()
        val next = state.copy(
            backup = backup.copy(
                running = BackupOperationV2.Import,
                importConfirm = null,
                feedback = null,
            ),
        )
        return SettingsReductionV2(next, listOf(SettingsBackupEffectV2.Import(payload)))
    }

    private fun onBackupRequested(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.configLoaded) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedbackV2("正在读取已保存的 WebDAV 配置", isError = true))
            }
        }
        if (backup.lastSavedConfig == null) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedbackV2("请先保存 WebDAV 配置", isError = true))
            }
        }
        val next = state.copy(
            backup = backup.copy(running = BackupOperationV2.Backup, feedback = null),
        )
        return SettingsReductionV2(next, listOf(SettingsBackupEffectV2.BackupToWebDav))
    }

    private fun onRestoreRequested(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        if (!backup.configLoaded) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedbackV2("正在读取已保存的 WebDAV 配置", isError = true))
            }
        }
        if (backup.lastSavedConfig == null) {
            return withBackup(state) {
                it.copy(feedback = BackupFeedbackV2("请先保存 WebDAV 配置", isError = true))
            }
        }
        return withBackup(state) { it.copy(restoreConfirm = true) }
    }

    private fun onConfirmRestore(state: SettingsStateV2): SettingsReductionV2 {
        val backup = state.backup
        if (backup.running != null) return state.reduction()
        val next = state.copy(
            backup = backup.copy(
                restoreConfirm = false,
                running = BackupOperationV2.Restore,
                feedback = null,
            ),
        )
        return SettingsReductionV2(next, listOf(SettingsBackupEffectV2.RestoreFromWebDav))
    }
}

internal fun withBackup(
    state: SettingsStateV2,
    vararg effects: SettingsEffectV2,
    transform: (SettingsBackupV2) -> SettingsBackupV2,
): SettingsReductionV2 = state.copy(backup = transform(state.backup)).reduction(*effects)
