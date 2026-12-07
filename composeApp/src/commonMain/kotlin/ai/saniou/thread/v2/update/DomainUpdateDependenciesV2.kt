package ai.saniou.thread.v2.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import ai.saniou.thread.domain.repository.UpdateRepository
import kotlinx.coroutines.flow.Flow

/**
 * Production port: the real [UpdateRepository] plus the platform's file opener.
 *
 * The opener is injected rather than `expect`-declared here so the same adapter serves every
 * target: a target passes a lambda that does the platform thing, or leaves the default and the
 * sheet hides 打开安装包. That keeps the decision "can this platform open a package?" in one
 * place ([canOpenPackage]) instead of being re-derived at each call site.
 */
class DomainUpdateDependenciesV2(
    private val repository: UpdateRepository,
    private val openFile: (suspend (String) -> Result<String>)? = platformOpenFileV2(),
    private val onCopy: ((String) -> Unit)? = null,
) : UpdateDependenciesV2 {

    override fun observePolicy(): Flow<UpdatePolicy> = repository.observePolicy()

    override suspend fun setPolicy(policy: UpdatePolicy): Result<Unit> = runCatching {
        repository.setPolicy(policy)
    }

    override suspend fun check(): UpdateCheckResult = repository.check()

    override suspend fun download(
        release: UpdateRelease,
        onProgress: (received: Long, total: Long?) -> Unit,
    ): Result<String> = repository.download(release) { progress ->
        onProgress(progress.receivedBytes, progress.totalBytes)
    }

    override fun cancelDownload() {
        repository.cancelDownload()
    }

    override fun copyText(text: String): Result<Unit> {
        val copy = onCopy
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(text) }
    }

    override val canOpenPackage: Boolean
        get() = openFile != null

    override suspend fun openPackage(path: String): Result<String> {
        val opener = openFile
            ?: return Result.failure(IllegalStateException("当前平台无法打开安装包"))
        return opener(path)
    }
}
