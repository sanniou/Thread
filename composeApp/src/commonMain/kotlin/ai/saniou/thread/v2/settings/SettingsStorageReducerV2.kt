package ai.saniou.thread.v2.settings

/**
 * Reducer for the storage slice of Settings.
 *
 * Deliberately small: every number is measured by the port, so the reducer only
 * tracks "which measurement/clear is in flight" and renders the result. Two rules
 * are load-bearing:
 * - a destructive clear (history, drafts) is only started after an explicit confirm,
 *   and the confirm sheet is closed by the same event that starts the work;
 * - the snapshot is replaced only with a snapshot that was measured *after* the
 *   clear, so the section can never show a stale size next to a "freed X" banner.
 */
internal object SettingsStorageReducerV2 {

    fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        when (event) {
            SettingsStorageEventV2.StorageRequested -> onRequested(state)
            is SettingsStorageEventV2.StorageLoaded -> onLoaded(state, event)
            is SettingsStorageEventV2.StorageLoadFailed -> onLoadFailed(state, event.message)
            is SettingsStorageEventV2.ClearRequested -> onClearRequested(state, event.action)
            SettingsStorageEventV2.CancelClear -> withStorage(state) { it.copy(pending = null) }
            SettingsStorageEventV2.ConfirmClear -> onConfirmClear(state)
            is SettingsStorageEventV2.ClearSucceeded -> onClearSucceeded(state, event)
            is SettingsStorageEventV2.ClearFailed -> onClearFailed(state, event)
            SettingsStorageEventV2.DismissStorageFeedback -> withStorage(state) {
                it.copy(feedback = null)
            }

            SettingsStorageEventV2.PreferencesRequested -> onPreferencesRequested(state)
            is SettingsStorageEventV2.PreferencesLoaded -> withStorage(state) {
                it.copy(
                    prefs = event.prefs,
                    prefsSaved = event.prefs,
                    prefsLoading = false,
                    prefsLoaded = true,
                    prefError = null,
                )
            }

            is SettingsStorageEventV2.PreferencesFailed -> withStorage(state) {
                it.copy(
                    prefsLoading = false,
                    prefError = event.message,
                )
            }

            is SettingsStorageEventV2.ClearOnExitToggled -> onClearOnExitToggled(state, event.enabled)
            is SettingsStorageEventV2.PreferencesSaved -> withStorage(state) {
                it.copy(
                    prefs = event.prefs,
                    prefsSaved = event.prefs,
                    prefsSaving = false,
                    prefError = null,
                    feedback = StorageFeedbackV2(
                        if (event.prefs.clearImageCacheOnExit) {
                            "退出时将清空图片缓存"
                        } else {
                            "已关闭退出清理"
                        },
                    ),
                )
            }

            is SettingsStorageEventV2.PreferencesSaveFailed -> withStorage(state) {
                it.copy(
                    prefs = it.prefsSaved,
                    prefsSaving = false,
                    prefError = event.message ?: "存储偏好未保存",
                )
            }

            // Not a storage event; the caller only routes storage events here.
            else -> state.reduction()
        }

    private fun onRequested(state: SettingsStateV2): SettingsReductionV2 {
        val storage = state.storage
        if (storage.loading || storage.busy) return state.reduction()
        return withStorage(state, SettingsStorageEffectV2.LoadStorage) {
            it.copy(loading = true, loadError = null)
        }
    }

    private fun onLoaded(
        state: SettingsStateV2,
        event: SettingsStorageEventV2.StorageLoaded,
    ): SettingsReductionV2 = withStorage(state) {
        it.copy(
            snapshot = event.snapshot,
            loading = false,
            loaded = true,
            loadError = null,
        )
    }

    private fun onLoadFailed(state: SettingsStateV2, message: String): SettingsReductionV2 =
        withStorage(state) { it.copy(loading = false, loadError = message) }

    private fun onPreferencesRequested(state: SettingsStateV2): SettingsReductionV2 {
        val storage = state.storage
        if (storage.prefsLoaded || storage.prefsLoading) return state.reduction()
        return withStorage(state, SettingsStorageEffectV2.LoadStoragePreferences) {
            it.copy(prefsLoading = true, prefError = null)
        }
    }

    private fun onClearOnExitToggled(
        state: SettingsStateV2,
        enabled: Boolean,
    ): SettingsReductionV2 {
        val storage = state.storage
        if (storage.prefsSaving || storage.prefs.clearImageCacheOnExit == enabled) {
            return state.reduction()
        }
        val next = storage.copy(
            prefs = storage.prefs.copy(clearImageCacheOnExit = enabled),
            prefsSaving = true,
            prefError = null,
        )
        return SettingsReductionV2(
            state.copy(storage = next),
            listOf(SettingsStorageEffectV2.SaveStoragePreferences(next.prefs)),
        )
    }

    private fun onClearRequested(
        state: SettingsStateV2,
        action: StorageActionV2,
    ): SettingsReductionV2 {
        val storage = state.storage
        if (storage.busy || storage.loading) return state.reduction()
        // A non-destructive clear (the image cache is rebuildable) runs immediately;
        // anything that deletes user rows asks first.
        if (action.destructive) {
            return withStorage(state) { it.copy(pending = action) }
        }
        val next = state.copy(
            storage = storage.copy(running = action, feedback = null),
        )
        return SettingsReductionV2(next, listOf(SettingsStorageEffectV2.Clear(action)))
    }

    private fun onConfirmClear(state: SettingsStateV2): SettingsReductionV2 {
        val storage = state.storage
        val action = storage.pending ?: return state.reduction()
        if (storage.busy) return state.reduction()
        val next = state.copy(
            storage = storage.copy(pending = null, running = action, feedback = null),
        )
        return SettingsReductionV2(next, listOf(SettingsStorageEffectV2.Clear(action)))
    }

    private fun onClearSucceeded(
        state: SettingsStateV2,
        event: SettingsStorageEventV2.ClearSucceeded,
    ): SettingsReductionV2 = withStorage(state) {
        it.copy(
            running = null,
            pending = null,
            lastFreedBytes = event.freedBytes,
            // Only a post-clear measurement may replace the snapshot; an absent one
            // keeps the previous numbers rather than showing an invented 0 B.
            snapshot = event.snapshot ?: it.snapshot,
            feedback = StorageFeedbackV2(clearMessage(event)),
        )
    }

    private fun onClearFailed(
        state: SettingsStateV2,
        event: SettingsStorageEventV2.ClearFailed,
    ): SettingsReductionV2 = withStorage(state) {
        it.copy(
            running = null,
            pending = null,
            feedback = StorageFeedbackV2(
                "${event.action.label}失败：${event.message ?: "未知错误"}",
                isError = true,
            ),
        )
    }

    /**
     * The banner states exactly what the clear reported: freed bytes when the
     * filesystem returned a delta, a row count when the store returned one, and a
     * plain confirmation when neither is measurable.
     */
    private fun clearMessage(event: SettingsStorageEventV2.ClearSucceeded): String {
        val parts = mutableListOf(event.action.label + "完成")
        event.freedBytes?.let { parts += StorageFormatV2.freed(it) }
        event.clearedItems?.let { parts += "清除 $it 项" }
        return parts.joinToString(" · ")
    }
}

internal fun withStorage(
    state: SettingsStateV2,
    vararg effects: SettingsEffectV2,
    transform: (SettingsStorageV2) -> SettingsStorageV2,
): SettingsReductionV2 = state.copy(storage = transform(state.storage)).reduction(*effects)
