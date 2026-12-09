package ai.saniou.thread.feature.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import kotlinx.coroutines.flow.Flow

/**
 * The narrow port the update surface needs.
 *
 * Everything returns a [Result] or a result type: "you are up to date", "the check failed" and
 * "the download failed" are three different things a user must be able to tell apart, and an
 * exception collapses them.
 *
 * [openPackage] is the platform's "hand this file to the OS" action. It is a separate method
 * rather than part of the repository because opening a file is a platform capability, not a
 * network operation: a target that cannot do it returns a failure with a reason, and the sheet
 * then offers only 打开发布页.
 */
interface UpdateDependencies {
    fun observePolicy(): Flow<UpdatePolicy>

    suspend fun setPolicy(policy: UpdatePolicy): Result<Unit>

    suspend fun check(): UpdateCheckResult

    suspend fun download(
        release: UpdateRelease,
        onProgress: (received: Long, total: Long?) -> Unit,
    ): Result<String>

    fun cancelDownload()

    /**
     * Opens a downloaded package with the desktop's file handler.
     *
     * Returns the message to show on success (what the OS did) or a failure whose message is
     * user-facing. It never claims an install happened: handing a `.deb` to the system opens an
     * installer, it does not install.
     */
    suspend fun openPackage(path: String): Result<String> =
        Result.failure(IllegalStateException("当前平台没有打开安装包的入口"))

    /**
     * Clipboard write for 复制下载链接.
     *
     * A `Result` because the sheet must not print 「已复制」 for a clipboard that refused;
     * the default fails so a host that never wired a clipboard says so.
     */
    fun copyText(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /** Whether [openPackage] can do anything on this platform; `false` hides the button. */
    val canOpenPackage: Boolean
        get() = false
}
