package ai.saniou.thread.feature.settings

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.v2.platform.ThreadStoragePortV2

/**
 * iOS has no wired storage probe or document picker yet; `null` keeps the section
 * honest instead of showing sizes it never measured.
 */
actual fun platformThreadStoragePort(): ThreadStoragePortV2? = null

actual fun platformSettingsFileService(): UserDataFileService? = null
