package ai.saniou.thread.feature.settings

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.components.platform.ThreadStoragePort

/**
 * iOS has no wired storage probe or document picker yet; `null` keeps the section
 * honest instead of showing sizes it never measured.
 */
actual fun platformThreadStoragePort(): ThreadStoragePort? = null

actual fun platformSettingsFileService(): UserDataFileService? = null
