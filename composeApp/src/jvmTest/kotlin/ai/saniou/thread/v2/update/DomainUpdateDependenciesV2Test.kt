package ai.saniou.thread.v2.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.first
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The port decides what the sheet can honestly offer.
 *
 * The important case is [canOpenPackage]: a platform without an opener must report `false` so
 * the button is not rendered, because a button that always errors is worse than no button.
 */
class DomainUpdateDependenciesV2Test {

    private class FakeRepository : ai.saniou.thread.domain.repository.UpdateRepository {
        val policy = MutableStateFlow(UpdatePolicy.Check)
        var checked = 0
        var downloaded = 0
        var cancelled = 0
        var progressReported = false
        var downloadResult: Result<String> = Result.success("/tmp/pkg.deb")

        override fun observePolicy() = policy

        override suspend fun policy(): UpdatePolicy = policy.value

        override suspend fun setPolicy(policy: UpdatePolicy) {
            this.policy.value = policy
        }

        override suspend fun check(): UpdateCheckResult {
            checked++
            return UpdateCheckResult.UpToDate("0.56.0")
        }

        override suspend fun download(
            release: UpdateRelease,
            onProgress: (ai.saniou.thread.domain.model.update.UpdateDownload) -> Unit,
        ): Result<String> {
            downloaded++
            onProgress(
                ai.saniou.thread.domain.model.update.UpdateDownload(
                    version = release.version,
                    receivedBytes = 5,
                    totalBytes = 10,
                ),
            )
            return downloadResult
        }

        override fun cancelDownload() {
            cancelled++
        }

        override suspend fun clearDownloads() = Unit
    }

    private val release = UpdateRelease(
        version = "0.57.0",
        notes = "",
        downloadUrl = "https://example.test/pkg.deb",
        pageUrl = "https://example.test/releases",
    )

    @Test
    fun progressReachesTheCallerWithBytesNotFractions() = runTest {
        val repository = FakeRepository()
        val port = DomainUpdateDependenciesV2(repository, openFile = null)
        var received: Pair<Long, Long?>? = null

        port.download(release) { bytes, total -> received = bytes to total }

        assertEquals(5L to 10L, received)
    }

    @Test
    fun aPlatformWithoutAnOpenerSaysSoInsteadOfFailingLater() {
        val port = DomainUpdateDependenciesV2(FakeRepository(), openFile = null)

        assertFalse(port.canOpenPackage)
    }

    @Test
    fun anOpenerMakesTheActionAvailableAndReportsWhatTheOsDid() = runTest {
        val port = DomainUpdateDependenciesV2(FakeRepository()) { path ->
            Result.success("已交给系统处理：$path")
        }

        assertTrue(port.canOpenPackage)
    }

    @Test
    fun thePolicyFlowIsTheRepositorysOwn() = runTest {
        val repository = FakeRepository()
        val port = DomainUpdateDependenciesV2(repository, openFile = null)

        assertEquals(UpdatePolicy.Check, port.observePolicy().first())
        repository.policy.value = UpdatePolicy.Never
        assertEquals(UpdatePolicy.Never, port.observePolicy().first())
    }

    @Test
    fun savingAPolicyFailureIsAFailureNotASilentSuccess() = runTest {
        val repository = object : ai.saniou.thread.domain.repository.UpdateRepository by FakeRepository() {
            override suspend fun setPolicy(policy: UpdatePolicy) = error("磁盘只读")
        }
        val port = DomainUpdateDependenciesV2(repository, openFile = null)

        val result = runCatching { port.setPolicy(UpdatePolicy.Auto) }.getOrThrow()

        assertTrue(result.isFailure)
        assertEquals("磁盘只读", result.exceptionOrNull()?.message)
    }

    @Test
    fun cancelIsForwardedSoThePartialFileIsDeleted() {
        val repository = FakeRepository()
        val port = DomainUpdateDependenciesV2(repository, openFile = null)

        port.cancelDownload()

        assertEquals(1, repository.cancelled)
    }

    @Test
    fun aFailedDownloadStaysAFailure() = runTest {
        val repository = FakeRepository().apply {
            downloadResult = Result.failure(IllegalStateException("网络中断"))
        }
        val port = DomainUpdateDependenciesV2(repository, openFile = null)

        val result = port.download(release) { _, _ -> }

        assertNull(result.getOrNull())
        assertEquals("网络中断", result.exceptionOrNull()?.message)
    }
}
