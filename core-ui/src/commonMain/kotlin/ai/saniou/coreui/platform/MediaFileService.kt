package ai.saniou.coreui.platform

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Narrow platform port for media file actions raised by the image viewer.
 *
 * The viewer never downloads bytes itself: it hands the *resolved original* URL
 * (the app's image-CDN transform already applied, never the thumbnail) to the
 * platform, which fetches with the app's own HTTP stack — so cookies, DoH and the
 * proxy setting all apply — and writes through the platform save path.
 *
 * Implementations must fail loudly: a user-visible [Result.failure] is turned into
 * the viewer's inline "保存失败" state. Returning `null`/`true` without writing is
 * not allowed.
 */
interface MediaFileService {

    /** `false` when the platform has no save path; the viewer then hides the action. */
    fun canSaveImage(): Boolean = true

    /**
     * Saves [url] under a user-chosen location.
     *
     * @return the written path (shown in the viewer's success state) or a failure
     * with a human-readable message (cancel included).
     */
    suspend fun saveImage(url: String, suggestedFileName: String): Result<String>

    /** `false` when the platform cannot put an image on the clipboard. */
    fun canCopyImage(): Boolean = false

    /** Copies the decoded image, not its URL. */
    suspend fun copyImage(url: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前平台不支持复制图片"))
}

/** Null when no platform media service is wired; the viewer hides save/copy. */
val LocalMediaFileService = staticCompositionLocalOf<MediaFileService?> { null }
