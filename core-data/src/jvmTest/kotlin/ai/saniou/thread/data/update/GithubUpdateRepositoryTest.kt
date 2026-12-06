package ai.saniou.thread.data.update

import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import ai.saniou.thread.domain.model.update.compareVersions
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.network.SaniouHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Release checks: the parsing, the version comparison and the failure modes.
 *
 * These pin the same payload shape the reference client consumes
 * (`lightdao/lib/utils/update_checker.dart`), because a made-up fixture would pass while the
 * real GitHub payload failed in production.
 */
class GithubUpdateRepositoryTest {

    @Test
    fun anAvailableReleaseIsParsedFromTheRealPayloadShape() {
        val release = GithubUpdateRepository.parseRelease(RELEASE_JSON)

        assertEquals("0.57.0", release?.version)
        assertEquals("Fixed the reply pager\n", release?.notes)
        assertEquals("https://github.com/sanniou/Thread/releases/tag/v0.57.0", release?.pageUrl)
        // The `.deb` asset wins over the checksum/zip attachments.
        assertEquals(
            "https://github.com/sanniou/Thread/releases/download/v0.57.0/thread-0.57.0.deb",
            release?.downloadUrl,
        )
        assertEquals(42_000_000L, release?.downloadBytes)
    }

    @Test
    fun aReleaseWithoutTagOrPageIsNotReported() {
        // An update dialog that cannot show a version or open a page leads nowhere.
        assertNull(GithubUpdateRepository.parseRelease("""{"body":"x"}"""))
        assertNull(GithubUpdateRepository.parseRelease("""{"tag_name":"v1.0"}"""))
        assertNull(GithubUpdateRepository.parseRelease("not json"))
    }

    @Test
    fun aNewerReleaseIsAvailableAndAnOlderOneIsNot() = runTest {
        val newer = repository(RELEASE_JSON, current = "0.56.0")
        val available = newer.check()
        assertIs<UpdateCheckResult.Available>(available)
        assertEquals("0.57.0", available.release.version)

        val older = repository(RELEASE_JSON, current = "0.58.0")
        assertEquals(UpdateCheckResult.UpToDate("0.58.0"), older.check())
    }

    @Test
    fun aServerErrorIsReportedAsAFailureNotAsUpToDate() = runTest {
        // "Up to date" after a 500 is a lie the user cannot see through.
        val repository = repository("", current = "0.56.0", status = HttpStatusCode.InternalServerError)
        val result = repository.check()

        assertIs<UpdateCheckResult.Failed>(result)
        assertTrue(result.message.contains("500"))
    }

    @Test
    fun aRefusedConsentIsReportedWithThePermissionMessage() = runTest {
        val repository = repository(
            body = "",
            current = "0.56.0",
            engine = MockEngine { throw ai.saniou.thread.network.ConsentRefusedException(
                "api.github.com",
                "需要使用第三方服务「GitHub 更新检查」，请先在「设置 - 网络 - 第三方服务」里同意",
            ) },
        )

        val result = repository.check()

        assertIs<UpdateCheckResult.Failed>(result)
        assertTrue(result.message.contains("GitHub 更新检查"))
    }

    @Test
    fun policyIsPersistedAndUnknownValuesFallBackToCheck() = runTest {
        val settings = FakeSettings()
        val repository = repository(RELEASE_JSON, current = "0.56.0", settings = settings)

        assertEquals(UpdatePolicy.Check, repository.policy())
        repository.setPolicy(UpdatePolicy.Never)
        assertEquals(UpdatePolicy.Never, repository.policy())
        // A corrupt stored value must not crash the check or silently disable it forever.
        settings.values["update_policy"] = "bogus"
        assertEquals(UpdatePolicy.Check, repository.policy())
    }

    @Test
    fun versionsCompareNumericallyNotLexicographically() {
        // The classic mistake: "0.10.0" < "0.9.0" as strings.
        assertTrue(compareVersions("0.10.0", "0.9.0") > 0)
        assertTrue(compareVersions("1.0", "1.0.0") == 0)
        assertTrue(compareVersions("2.0.0-beta1", "2.0.0") < 0)
        assertTrue(compareVersions("2.0.0-beta2", "2.0.0-beta1") > 0)
        assertTrue(compareVersions("v3.1.4", "3.1.3") > 0)
    }

    @Test
    fun aDownloadWithoutAnAssetFailsWithAnExplanation() = runTest {
        val repository = repository(RELEASE_JSON, current = "0.56.0")
        val noAsset = UpdateRelease(
            version = "0.57.0",
            notes = "",
            downloadUrl = null,
            pageUrl = "https://github.com/sanniou/Thread/releases/tag/v0.57.0",
        )

        val result = repository.download(noAsset)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("发布页") == true)
    }

    @Test
    fun aPlatformWithoutASinkDoesNotPretendToDownload() = runTest {
        val repository = repository(
            RELEASE_JSON,
            current = "0.56.0",
            sink = object : ai.saniou.thread.domain.model.update.UpdatePackageSink {
                override fun directory(): String? = null
                override fun open(path: String) = error("must not be called")
                override fun commit(temporaryPath: String, finalPath: String) = Unit
                override fun delete(path: String) = Unit
                override fun clear() = Unit
            },
        )
        val release = GithubUpdateRepository.parseRelease(RELEASE_JSON)!!

        val result = repository.download(release)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("不支持") == true)
    }

    private fun repository(
        body: String,
        current: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        settings: FakeSettings = FakeSettings(),
        engine: MockEngine? = null,
        sink: ai.saniou.thread.domain.model.update.UpdatePackageSink = NoopSink,
    ): GithubUpdateRepository {
        val client = SaniouHttpClient(
            engine = engine ?: MockEngine {
                respond(
                    content = body,
                    status = status,
                    headers = headersOf("Content-Type", "application/json"),
                )
            },
        )
        return GithubUpdateRepository(
            settingsRepository = settings,
            client = client,
            currentVersion = current,
            sink = sink,
        )
    }

    private class FakeSettings : SettingsRepository {
        val values = mutableMapOf<String, Any?>()

        @Suppress("UNCHECKED_CAST")
        override suspend fun <T : Any> getValue(key: String, type: KType): T? =
            values[key] as? T

        override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
            values[key] = value
        }

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
            MutableStateFlow(values[key]).map { it as T? }
    }

    private object NoopSink : ai.saniou.thread.domain.model.update.UpdatePackageSink {
        override fun directory(): String = "/tmp/thread-updates"
        override fun open(path: String) = object : ai.saniou.thread.domain.model.update.UpdatePackageWriter {
            override fun write(bytes: ByteArray, length: Int) = Unit
            override fun close() = Unit
        }
        override fun commit(temporaryPath: String, finalPath: String) = Unit
        override fun delete(path: String) = Unit
        override fun clear() = Unit
    }

    private companion object {
        val RELEASE_JSON = """
            {
              "tag_name": "v0.57.0",
              "html_url": "https://github.com/sanniou/Thread/releases/tag/v0.57.0",
              "body": "Fixed the reply pager\n",
              "published_at": "2026-12-06T10:00:00Z",
              "assets": [
                {
                  "name": "thread-0.57.0.deb.sha256",
                  "browser_download_url": "https://github.com/sanniou/Thread/releases/download/v0.57.0/thread-0.57.0.deb.sha256"
                },
                {
                  "name": "thread-0.57.0.deb",
                  "browser_download_url": "https://github.com/sanniou/Thread/releases/download/v0.57.0/thread-0.57.0.deb",
                  "size": 42000000
                }
              ]
            }
        """.trimIndent()
    }
}
