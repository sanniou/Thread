package ai.saniou.thread.v2.settings

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.v2.platform.ThreadStoragePortV2

/**
 * iOS has no wired storage probe or document picker yet; `null` keeps the section
 * honest instead of showing sizes it never measured.
 */
actual fun platformThreadStoragePortV2(): ThreadStoragePortV2? = null

actual fun platformSettingsFileServiceV2(): UserDataFileService? = null
