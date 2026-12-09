package ai.saniou.thread.feature.settings

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.v2.platform.ThreadStoragePortV2

/**
 * Android has no wired storage probe or file dialog in this slice: the cache
 * directories need a live `Context` the Settings port does not receive, and the
 * SAF picker is separate work. Returning `null` makes the storage section say
 * 无法读取 and hides 保存到文件 instead of reporting invented numbers.
 */
actual fun platformThreadStoragePort(): ThreadStoragePortV2? = null

actual fun platformSettingsFileService(): UserDataFileService? = null
