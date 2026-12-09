package ai.saniou.thread.feature.settings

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
internal object SettingsStorageReducer {

    fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        when (event) {
            SettingsStorageEvent.StorageRequested -> onRequested(state)
            is SettingsStorageEvent.StorageLoaded -> onLoaded(state, event)
            is SettingsStorageEvent.StorageLoadFailed -> onLoadFailed(state, event.message)
            is SettingsStorageEvent.ClearRequested -> onClearRequested(state, event.action)
            SettingsStorageEvent.CancelClear -> withStorage(state) { it.copy(pending = null) }
            SettingsStorageEvent.ConfirmClear -> onConfirmClear(state)
            is SettingsStorageEvent.ClearSucceeded -> onClearSucceeded(state, event)
            is SettingsStorageEvent.ClearFailed -> onClearFailed(state, event)
            SettingsStorageEvent.DismissStorageFeedback -> withStorage(state) {
                it.copy(feedback = null)
            }

            SettingsStorageEvent.PreferencesRequested -> onPreferencesRequested(state)
            is SettingsStorageEvent.PreferencesLoaded -> withStorage(state) {
                it.copy(
                    prefs = event.prefs,
                    prefsSaved = event.prefs,
                    prefsLoading = false,
                    prefsLoaded = true,
                    prefError = null,
                )
            }

            is SettingsStorageEvent.PreferencesFailed -> withStorage(state) {
                it.copy(
                    prefsLoading = false,
                    prefError = event.message,
                )
            }

            is SettingsStorageEvent.ClearOnExitToggled -> onClearOnExitToggled(state, event.enabled)
            is SettingsStorageEvent.PreferencesSaved -> withStorage(state) {
                it.copy(
                    prefs = event.prefs,
                    prefsSaved = event.prefs,
                    prefsSaving = false,
                    prefError = null,
                    feedback = StorageFeedback(
                        if (event.prefs.clearImageCacheOnExit) {
                            "退出时将清空图片缓存"
                        } else {
                            "已关闭退出清理"
                        },
                    ),
                )
            }

            is SettingsStorageEvent.PreferencesSaveFailed -> withStorage(state) {
                it.copy(
                    prefs = it.prefsSaved,
                    prefsSaving = false,
                    prefError = event.message ?: "存储偏好未保存",
                )
            }

            // Not a storage event; the caller only routes storage events here.
            else -> state.reduction()
        }

    private fun onRequested(state: SettingsState): SettingsReduction {
        val storage = state.storage
        if (storage.loading || storage.busy) return state.reduction()
        return withStorage(state, SettingsStorageEffect.LoadStorage) {
            it.copy(loading = true, loadError = null)
        }
    }

    private fun onLoaded(
        state: SettingsState,
        event: SettingsStorageEvent.StorageLoaded,
    ): SettingsReduction = withStorage(state) {
        it.copy(
            snapshot = event.snapshot,
            loading = false,
            loaded = true,
            loadError = null,
        )
    }

    private fun onLoadFailed(state: SettingsState, message: String): SettingsReduction =
        withStorage(state) { it.copy(loading = false, loadError = message) }

    private fun onPreferencesRequested(state: SettingsState): SettingsReduction {
        val storage = state.storage
        if (storage.prefsLoaded || storage.prefsLoading) return state.reduction()
        return withStorage(state, SettingsStorageEffect.LoadStoragePreferences) {
            it.copy(prefsLoading = true, prefError = null)
        }
    }

    private fun onClearOnExitToggled(
        state: SettingsState,
        enabled: Boolean,
    ): SettingsReduction {
        val storage = state.storage
        if (storage.prefsSaving || storage.prefs.clearImageCacheOnExit == enabled) {
            return state.reduction()
        }
        val next = storage.copy(
            prefs = storage.prefs.copy(clearImageCacheOnExit = enabled),
            prefsSaving = true,
            prefError = null,
        )
        return SettingsReduction(
            state.copy(storage = next),
            listOf(SettingsStorageEffect.SaveStoragePreferences(next.prefs)),
        )
    }

    private fun onClearRequested(
        state: SettingsState,
        action: StorageAction,
    ): SettingsReduction {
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
        return SettingsReduction(next, listOf(SettingsStorageEffect.Clear(action)))
    }

    private fun onConfirmClear(state: SettingsState): SettingsReduction {
        val storage = state.storage
        val action = storage.pending ?: return state.reduction()
        if (storage.busy) return state.reduction()
        val next = state.copy(
            storage = storage.copy(pending = null, running = action, feedback = null),
        )
        return SettingsReduction(next, listOf(SettingsStorageEffect.Clear(action)))
    }

    private fun onClearSucceeded(
        state: SettingsState,
        event: SettingsStorageEvent.ClearSucceeded,
    ): SettingsReduction = withStorage(state) {
        it.copy(
            running = null,
            pending = null,
            lastFreedBytes = event.freedBytes,
            // Only a post-clear measurement may replace the snapshot; an absent one
            // keeps the previous numbers rather than showing an invented 0 B.
            snapshot = event.snapshot ?: it.snapshot,
            feedback = StorageFeedback(clearMessage(event)),
        )
    }

    private fun onClearFailed(
        state: SettingsState,
        event: SettingsStorageEvent.ClearFailed,
    ): SettingsReduction = withStorage(state) {
        it.copy(
            running = null,
            pending = null,
            feedback = StorageFeedback(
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
    private fun clearMessage(event: SettingsStorageEvent.ClearSucceeded): String {
        val parts = mutableListOf(event.action.label + "完成")
        event.freedBytes?.let { parts += StorageFormat.freed(it) }
        event.clearedItems?.let { parts += "清除 $it 项" }
        return parts.joinToString(" · ")
    }
}

internal fun withStorage(
    state: SettingsState,
    vararg effects: SettingsEffect,
    transform: (SettingsStorage) -> SettingsStorage,
): SettingsReduction = state.copy(storage = transform(state.storage)).reduction(*effects)
