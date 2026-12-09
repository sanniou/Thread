package ai.saniou.thread.feature.settings

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.components.platform.ThreadStoragePort

/**
 * Platform factories for the Settings surfaces that need the real machine.
 *
 * Both mirror the `MediaFileService` split (`core-ui/.../platform/MediaFileService.kt`
 * + `rememberPlatformMediaFileService`): the interface lives in common code, the
 * implementation in the platform source set, and a target without one returns `null`
 * so Settings renders "无法读取" / hides the file action instead of inventing a size
 * or a dialog that could never open.
 *
 * Desktop returns the real port (database files + the image loader's cache directory)
 * and the existing AWT save/open dialog service. Android and iOS return `null` for
 * now: their cache directories need a Context/bundle path that this slice does not
 * have a live handle on, and the storage section states that honestly.
 */
expect fun platformThreadStoragePort(): ThreadStoragePort?

/** The desktop "保存/打开文件" dialog, or `null` on targets without one. */
expect fun platformSettingsFileService(): UserDataFileService?
