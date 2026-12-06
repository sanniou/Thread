package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.platform.ThreadStorageSnapshotV2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Executes [SettingsStorageEffectV2]s: measures the real footprint and runs the three
 * clears. Never shares its mutex with the appearance/network/backup slices.
 *
 * The size shown after a clear is a *new* measurement taken after the delete. For the
 * image cache the port also returns the freed byte count; for history and drafts the
 * delta is the database file's own size before minus after (SQLite may not return
 * pages, so the banner reports the measured delta, including 0 B, and the row count
 * when the store reported one).
 */
internal class SettingsStorageRunnerV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEventV2) -> Unit,
) {
    private val mutex = Mutex()
    private var job: Job? = null
    private var stopped = false

    fun execute(effect: SettingsStorageEffectV2) {
        if (stopped) return
        job = scope.launch {
            mutex.withLock {
                when (effect) {
                    SettingsStorageEffectV2.LoadStorage -> load()
                    is SettingsStorageEffectV2.Clear -> clear(effect.action)
                    SettingsStorageEffectV2.LoadStoragePreferences -> loadPreferences()
                    is SettingsStorageEffectV2.SaveStoragePreferences -> savePreferences(effect.prefs)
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
            onSuccess = { dispatch(SettingsStorageEventV2.StorageLoaded(it)) },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEventV2.StorageLoadFailed(error.message ?: "存储读取失败"),
                )
            },
        )
    }

    private suspend fun loadPreferences() {
        guarded { dependencies.loadStoragePreferences() }.fold(
            onSuccess = { dispatch(SettingsStorageEventV2.PreferencesLoaded(it)) },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEventV2.PreferencesFailed(
                        error.message ?: "存储偏好读取失败",
                    ),
                )
            },
        )
    }

    private suspend fun savePreferences(prefs: StoragePreferencesV2) {
        guarded { dependencies.saveStoragePreferences(prefs) }.fold(
            onSuccess = { dispatch(SettingsStorageEventV2.PreferencesSaved(prefs)) },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEventV2.PreferencesSaveFailed(error.message),
                )
            },
        )
    }

    private suspend fun clear(action: StorageActionV2) {
        // The image cache reports the bytes it freed itself, so no pre-read is needed;
        // history/drafts can only be measured from the database file's delta.
        val before = if (action == StorageActionV2.ClearImageCache) {
            null
        } else {
            guarded { dependencies.storageSnapshot() }.getOrNull()
        }
        val outcome: Result<Pair<Long?, Int?>> = when (action) {
            StorageActionV2.ClearImageCache ->
                guarded { dependencies.clearImageCache() }.map { freed -> freed to null }

            StorageActionV2.ClearHistory ->
                guarded { dependencies.clearHistory() }.map { null to null }

            StorageActionV2.ClearDrafts ->
                guarded { dependencies.clearDrafts() }.map { count -> null to count }
        }

        outcome.fold(
            onSuccess = { (reportedFreed, clearedItems) ->
                val after = guarded { dependencies.storageSnapshot() }.getOrNull()
                dispatch(
                    SettingsStorageEventV2.ClearSucceeded(
                        action = action,
                        freedBytes = freedBytes(action, reportedFreed, before, after),
                        clearedItems = clearedItems,
                        snapshot = after,
                    ),
                )
            },
            onFailure = { error ->
                dispatch(
                    SettingsStorageEventV2.ClearFailed(action, error.message ?: "未知错误"),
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
        action: StorageActionV2,
        reported: Long?,
        before: ThreadStorageSnapshotV2?,
        after: ThreadStorageSnapshotV2?,
    ): Long? = when (action) {
        StorageActionV2.ClearImageCache -> reported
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
