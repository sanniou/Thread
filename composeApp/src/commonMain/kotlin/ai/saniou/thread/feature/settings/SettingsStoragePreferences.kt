package ai.saniou.thread.feature.settings

/**
 * Settings -> 存储 preferences that are not a measurement.
 *
 * Stored as a plain `Boolean` under [CLEAR_ON_EXIT_KEY] through `SettingsRepository`,
 * so the row is a real persisted value rather than page state and no extra
 * serialization plugin is needed in this module. The desktop window's close handler
 * reads the same key before exiting.
 */
data class StoragePreferences(
    val clearImageCacheOnExit: Boolean = false,
) {
    companion object {
        const val CLEAR_ON_EXIT_KEY: String = "storage_clear_on_exit_v1"
    }
}
