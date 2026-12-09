package ai.saniou.thread.feature.desktop

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue

import ai.saniou.thread.feature.settings.platformThreadStoragePort
import kotlinx.coroutines.runBlocking
import org.kodein.di.DI
import org.kodein.di.direct
import org.kodein.di.instance

/**
 * Settings -> 存储 -> 「退出时清空图片缓存」, executed from the window's close handler.
 *
 * This reads the same persisted key the Settings toggle writes
 * (`StoragePreferences.CLEAR_ON_EXIT_KEY`) and deletes through the real
 * [ai.saniou.coreui.components.platform.ThreadStoragePort], so it frees the bytes the
 * cache section measures. Best-effort by contract: a settings read failure or a
 * delete failure must never block closing the window, and the app's own data
 * (database, history, drafts) is never touched here.
 */
internal fun runExitStorageCleanup(di: DI) {
    val enabled = runCatching {
        val settings = di.direct.instance<SettingsRepository>()
        runBlocking {
            settings.getValue<Boolean>(ai.saniou.thread.feature.settings.StoragePreferences.CLEAR_ON_EXIT_KEY)
        } == true
    }.getOrDefault(false)
    if (!enabled) return
    val storage = platformThreadStoragePort() ?: return
    runCatching { runBlocking { storage.clearImageCache() } }
}
