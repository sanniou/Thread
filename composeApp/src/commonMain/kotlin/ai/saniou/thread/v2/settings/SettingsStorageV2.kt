package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.platform.ThreadStorageSnapshotV2
import androidx.compose.runtime.Immutable

/**
 * Settings -> 存储: the real footprint of the database and the image cache, plus the
 * three clears the app can actually perform.
 *
 * Every number rendered by the section comes from [ThreadStorageSnapshotV2], which
 * the platform port measures on disk; nothing is estimated. A `null` byte count
 * means "this target cannot measure it" and renders as 无法读取, not as 0 B.
 */
enum class StorageActionV2(val label: String, val destructive: Boolean) {
    ClearImageCache("清空图片缓存", destructive = false),
    ClearHistory("清空浏览历史", destructive = true),
    ClearDrafts("清空草稿", destructive = true),
}

@Immutable
data class StorageFeedbackV2(val message: String, val isError: Boolean = false)

/**
 * One immutable storage state.
 *
 * [snapshot] keeps the measured paths beside the sizes so the rows can say *what*
 * was measured. [lastFreedBytes] is the delta the filesystem reported for the last
 * clear (measured before minus measured after), never an estimate of what "should"
 * have been freed.
 */
@Immutable
data class SettingsStorageV2(
    val snapshot: ThreadStorageSnapshotV2? = null,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val loadError: String? = null,
    val running: StorageActionV2? = null,
    /** Destructive action waiting for the confirm sheet. */
    val pending: StorageActionV2? = null,
    val lastFreedBytes: Long? = null,
    val feedback: StorageFeedbackV2? = null,
    /** Persisted non-measurement preferences (clear-on-exit). */
    val prefs: StoragePreferencesV2 = StoragePreferencesV2(),
    /** Last value the repository confirmed; a failed toggle rolls back to it. */
    val prefsSaved: StoragePreferencesV2 = StoragePreferencesV2(),
    val prefsLoading: Boolean = false,
    val prefsSaving: Boolean = false,
    val prefsLoaded: Boolean = false,
    val prefError: String? = null,
) {
    val busy: Boolean
        get() = running != null
}

/** Byte rendering used by the storage rows and the clear feedback. */
object StorageFormatV2 {

    /** `null` = not measurable on this target; a measured zero renders as 0 B. */
    fun bytes(value: Long?): String = when {
        value == null -> "无法读取"
        value < 1024 -> "$value B"
        value < 1024 * 1024 -> oneDecimal(value / 1024.0) + " KB"
        value < 1024L * 1024 * 1024 -> oneDecimal(value / (1024.0 * 1024)) + " MB"
        else -> oneDecimal(value / (1024.0 * 1024 * 1024)) + " GB"
    }

    fun freed(value: Long): String = "释放 ${bytes(value)}"

    private fun oneDecimal(value: Double): String {
        val scaled = (value * 10).toLong()
        return "${scaled / 10}.${scaled % 10}"
    }
}

/* ------------------------------------------------------------------------- */
/* Events                                                                    */
/* ------------------------------------------------------------------------- */

sealed interface SettingsStorageEventV2 : SettingsEventV2 {

    /** Asks for a fresh measurement; idempotent while one is in flight. */
    data object StorageRequested : SettingsStorageEventV2

    data class StorageLoaded(val snapshot: ThreadStorageSnapshotV2) : SettingsStorageEventV2

    data class StorageLoadFailed(val message: String) : SettingsStorageEventV2

    data class ClearRequested(val action: StorageActionV2) : SettingsStorageEventV2

    data object CancelClear : SettingsStorageEventV2

    data object ConfirmClear : SettingsStorageEventV2

    /**
     * [freedBytes] is the measured delta (image cache) or null when the operation
     * cannot free file bytes (history/draft rows); [clearedItems] is the row count
     * where the repository/draft store reported one.
     */
    data class ClearSucceeded(
        val action: StorageActionV2,
        val freedBytes: Long?,
        val clearedItems: Int?,
        val snapshot: ThreadStorageSnapshotV2?,
    ) : SettingsStorageEventV2

    data class ClearFailed(val action: StorageActionV2, val message: String?) :
        SettingsStorageEventV2

    data object DismissStorageFeedback : SettingsStorageEventV2

    data object PreferencesRequested : SettingsStorageEventV2

    data class PreferencesLoaded(val prefs: StoragePreferencesV2) : SettingsStorageEventV2

    data class PreferencesFailed(val message: String) : SettingsStorageEventV2

    data class ClearOnExitToggled(val enabled: Boolean) : SettingsStorageEventV2

    data class PreferencesSaved(val prefs: StoragePreferencesV2) : SettingsStorageEventV2

    data class PreferencesSaveFailed(val message: String?) : SettingsStorageEventV2
}

/* ------------------------------------------------------------------------- */
/* Effects                                                                   */
/* ------------------------------------------------------------------------- */

sealed interface SettingsStorageEffectV2 : SettingsEffectV2 {
    data object LoadStorage : SettingsStorageEffectV2
    data class Clear(val action: StorageActionV2) : SettingsStorageEffectV2
    data object LoadStoragePreferences : SettingsStorageEffectV2
    data class SaveStoragePreferences(val prefs: StoragePreferencesV2) : SettingsStorageEffectV2
}
