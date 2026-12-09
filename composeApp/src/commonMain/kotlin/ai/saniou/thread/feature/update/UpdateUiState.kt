package ai.saniou.thread.feature.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import androidx.compose.runtime.Immutable

/**
 * The update slice of Settings: policy, one check, one download.
 *
 * One state object, not four booleans scattered across the page, because the sheet's
 * controls are mutually exclusive: 下载 only exists before a package is on disk, 打开安装包
 * only after, and 取消下载 only while a transfer runs. Deriving each from one state makes an
 * impossible pair (progress bar and 打开安装包 at once) unrepresentable.
 */
@Immutable
data class UpdateUiState(
    val policy: UpdatePolicy = UpdatePolicy.Default,
    /** `null` until a check has run in this session. */
    val result: UpdateCheckResult? = null,
    val checking: Boolean = false,
    val receivedBytes: Long = 0L,
    val totalBytes: Long? = null,
    /** Non-null while a transfer is running; the version being fetched. */
    val downloadingVersion: String? = null,
    /** Final path of a completed download, ready to hand to the OS. */
    val downloadedPath: String? = null,
    val downloadError: String? = null,
    /** Set after 打开安装包 so the sheet can say what the OS did. */
    val installMessage: String? = null,
    /** Set after 复制下载链接: the clipboard verdict, success or failure. */
    val copyMessage: String? = null,
) {
    val release: UpdateRelease?
        get() = (result as? UpdateCheckResult.Available)?.release

    val downloading: Boolean
        get() = downloadingVersion != null

    /** `0f..1f`, or `null` while the server has not reported a length. */
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0 }
            ?.let { (receivedBytes.toFloat() / it).coerceIn(0f, 1f) }
}
