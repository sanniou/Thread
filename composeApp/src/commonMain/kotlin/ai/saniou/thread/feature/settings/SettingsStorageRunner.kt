package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.platform.ThreadStorageSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Executes [SettingsStorageEffect]s: measures the real footprint and runs the three
 * clears. Never shares its mutex with the appearance/network/backup slices.
 *
 * The size shown after a clear is a *new* measurement taken after the delete. For the
 * image cache the port also returns the freed byte count; for history and drafts the
 * delta is the database file's own size before minus after (SQLite may not return
 * pages, so the banner reports the measured delta, including 0 B, and the row count
 * when the store reported one).
 */
internal class SettingsStorageRunner(
    private val dependencies: SettingsDependencies,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEvent) -> Unit,
) {
    private val mutex = Mutex()
    private var job: Job? = null
    private var stopped = false

    fun execute(effect: SettingsStorageEffect) {
        if (stopped) return
        job = scope.launch {
            mutex.withLock {
                when (effect) {
                    SettingsStorageEffect.LoadStorage -> load()
                    is SettingsStorageEffect.Clear -> clear(effect.action)
                    SettingsStorageEffect.LoadStoragePreferences -> loadPreferences()
                    is SettingsStorageEffect.SaveStoragePreferences -> savePreferences(effect.prefs)
                }
            }
        }
    }

    fun stop() {
        stopped = true
        job?.cancel()
        job = null
    }

    private suspend fun load() {
        guarded { dependencies.storageSnapshot() }.fold(
            onSuccess = { dispatch(SettingsStorageEvent.StorageLoaded(it)) },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEvent.StorageLoadFailed(error.message ?: "存储读取失败"),
                )
            },
        )
    }

    private suspend fun loadPreferences() {
        guarded { dependencies.loadStoragePreferences() }.fold(
            onSuccess = { dispatch(SettingsStorageEvent.PreferencesLoaded(it)) },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEvent.PreferencesFailed(
                        error.message ?: "存储偏好读取失败",
                    ),
                )
            },
        )
    }

    private suspend fun savePreferences(prefs: StoragePreferences) {
        guarded { dependencies.saveStoragePreferences(prefs) }.fold(
            onSuccess = { dispatch(SettingsStorageEvent.PreferencesSaved(prefs)) },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEvent.PreferencesSaveFailed(error.message),
                )
            },
        )
    }

    private suspend fun clear(action: StorageAction) {
        // The image cache reports the bytes it freed itself, so no pre-read is needed;
        // history/drafts can only be measured from the database file's delta.
        val before = if (action == StorageAction.ClearImageCache) {
            null
        } else {
            guarded { dependencies.storageSnapshot() }.getOrNull()
        }
        val outcome: Result<Pair<Long?, Int?>> = when (action) {
            StorageAction.ClearImageCache ->
                guarded { dependencies.clearImageCache() }.map { freed -> freed to null }

            StorageAction.ClearHistory ->
                guarded { dependencies.clearHistory() }.map { null to null }

            StorageAction.ClearDrafts ->
                guarded { dependencies.clearDrafts() }.map { count -> null to count }
        }

        outcome.fold(
            onSuccess = { (reportedFreed, clearedItems) ->
                val after = guarded { dependencies.storageSnapshot() }.getOrNull()
                dispatch(
                    SettingsStorageEvent.ClearSucceeded(
                        action = action,
                        freedBytes = freedBytes(action, reportedFreed, before, after),
                        clearedItems = clearedItems,
                        snapshot = after,
                    ),
                )
            },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEvent.ClearFailed(action, error.message ?: "未知错误"),
                )
            },
        )
    }

    /**
     * Bytes the delete actually freed: the port's own measurement where it made one,
     * otherwise the database file's delta. Negative deltas (a WAL checkpoint during
     * the clear) clamp to 0 so the banner never claims a gain.
     */
    private fun freedBytes(
        action: StorageAction,
        reported: Long?,
        before: ThreadStorageSnapshot?,
        after: ThreadStorageSnapshot?,
    ): Long? = when (action) {
        StorageAction.ClearImageCache -> reported
        else -> {
            val beforeBytes = before?.databaseBytes
            val afterBytes = after?.databaseBytes
            if (beforeBytes == null || afterBytes == null) {
                null
            } else {
                (beforeBytes - afterBytes).coerceAtLeast(0L)
            }
        }
    }

    private suspend fun <T> guarded(block: suspend () -> Result<T>): Result<T> = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
