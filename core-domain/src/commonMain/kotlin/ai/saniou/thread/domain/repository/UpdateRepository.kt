package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdateDownload
import ai.saniou.thread.domain.model.update.UpdatePolicy
import kotlinx.coroutines.flow.Flow

/**
 * Release checks, the persisted policy, and package downloads.
 *
 * [check] returns a result instead of throwing: "no newer version" and "the check failed" are
 * both normal outcomes a page has to show differently, and an exception would make the two
 * indistinguishable to a caller that only catches.
 */
interface UpdateRepository {
    fun observePolicy(): Flow<UpdatePolicy>

    suspend fun policy(): UpdatePolicy

    suspend fun setPolicy(policy: UpdatePolicy)

    /** Queries the release endpoint once. Never downloads. */
    suspend fun check(): UpdateCheckResult

    /**
     * Downloads [release]'s package into the app's cache directory and returns the file path.
     *
     * [onProgress] is called as bytes arrive. A download that fails leaves no partial file
     * behind, so a retry never installs a truncated package.
     */
    suspend fun download(
        release: ai.saniou.thread.domain.model.update.UpdateRelease,
        onProgress: (UpdateDownload) -> Unit = {},
    ): Result<String>

    /** Cancels an in-flight [download]; the partial file is removed. */
    fun cancelDownload()

    /** Removes packages left in the cache by earlier downloads. */
    suspend fun clearDownloads()
}
