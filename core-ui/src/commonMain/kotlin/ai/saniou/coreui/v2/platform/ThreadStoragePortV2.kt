package ai.saniou.coreui.v2.platform

import androidx.compose.runtime.Immutable

/**
 * Real on-disk footprint of the two stores the v2 app owns:
 * the SQLDelight database and the image loader's disk cache.
 *
 * A `null` member means "this target cannot measure it" — the caller renders
 * an explicit "无法读取" instead of a fabricated size. A measured `0` is real:
 * the directory exists and is empty (for example right after 清空图片缓存).
 *
 * [databasePath]/[imageCachePath] are the exact locations that were measured, so
 * the Settings row can state what the number refers to instead of implying a
 * location it never checked.
 */
@Immutable
data class ThreadStorageSnapshotV2(
    val databaseBytes: Long? = null,
    val imageCacheBytes: Long? = null,
    val databasePath: String? = null,
    val imageCachePath: String? = null,
)

/**
 * Platform boundary for the Settings -> 存储 slice.
 *
 * Implementations must measure the real files and delete real bytes; returning a
 * size or a "freed" figure that was not produced by the filesystem is the one
 * failure mode this port exists to prevent. Calls throw on I/O errors — the
 * adapter wraps them into `Result` so the section can show the message verbatim.
 */
interface ThreadStoragePortV2 {

    suspend fun snapshot(): ThreadStorageSnapshotV2

    /**
     * Deletes the image cache contents and returns the bytes actually freed
     * (measured before minus measured after, never an estimate).
     */
    suspend fun clearImageCache(): Long
}
