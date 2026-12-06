package ai.saniou.thread.data.update

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdateDownload
import ai.saniou.thread.domain.model.update.UpdatePackageSink
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.domain.model.update.UpdateRelease
import ai.saniou.thread.domain.model.update.compareVersions
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.UpdateRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.network.ConsentRefusedException
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Release checks against the GitHub releases API.
 *
 * The reference client (`lightdao/lib/utils/update_checker.dart`) reads the same endpoint and
 * the same `tag_name` / `body` / `assets[].browser_download_url` fields, so the parsing is
 * pinned by a contract test instead of guessed.
 *
 * Three properties matter more than the happy path:
 *
 * 1. **A failed check never claims an update exists.** A parse error, a non-200 and a missing
 *    tag all become [UpdateCheckResult.Failed] with a real reason.
 * 2. **Consent is enforced by the transport**, not here: the client carries the consent gate,
 *    so a declined update service throws [ConsentRefusedException] and this class turns it
 *    into a failure whose message says where to allow it.
 * 3. **A cancelled or failed download leaves no file.** Installing a truncated package is
 *    worse than having no download at all.
 */
class GithubUpdateRepository(
    private val settingsRepository: SettingsRepository,
    private val client: HttpClient,
    private val currentVersion: String,
    private val sink: UpdatePackageSink,
    private val releaseUrl: String = DEFAULT_RELEASE_URL,
    private val assetMatcher: (String) -> Boolean = ::defaultAssetMatcher,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) : UpdateRepository {

    private val downloadLock = Mutex()
    private var downloadJob: Job? = null

    override fun observePolicy(): Flow<UpdatePolicy> = settingsRepository
        .observeValue<String>(KEY_POLICY)
        .map { UpdatePolicy.fromKey(it) }
        .catch { emit(UpdatePolicy.Default) }

    override suspend fun policy(): UpdatePolicy = UpdatePolicy.fromKey(
        runCatching { settingsRepository.getValue<String>(KEY_POLICY) }.getOrNull(),
    )

    override suspend fun setPolicy(policy: UpdatePolicy) {
        settingsRepository.saveValue(KEY_POLICY, policy.name)
    }

    override suspend fun check(): UpdateCheckResult {
        val response = try {
            client.get(releaseUrl)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (refused: ConsentRefusedException) {
            return UpdateCheckResult.Failed(refused.message)
        } catch (error: Throwable) {
            return UpdateCheckResult.Failed(
                "检查更新失败：${error.message ?: error::class.simpleName ?: "网络错误"}",
            )
        }
        if (response.status == HttpStatusCode.Forbidden) {
            return UpdateCheckResult.Failed("检查更新失败：GitHub 拒绝了请求（403），请稍后再试")
        }
        if (!response.status.isSuccess()) {
            return UpdateCheckResult.Failed("检查更新失败：服务器返回 ${response.status.value}")
        }
        val release = parseRelease(response.bodyAsText(), assetMatcher)
            ?: return UpdateCheckResult.Failed("检查更新失败：无法解析发布信息")
        return if (compareVersions(release.version, currentVersion) > 0) {
            UpdateCheckResult.Available(currentVersion, release)
        } else {
            UpdateCheckResult.UpToDate(currentVersion)
        }
    }

    override suspend fun download(
        release: UpdateRelease,
        onProgress: (UpdateDownload) -> Unit,
    ): Result<String> = withContext(ioDispatcher) {
        val url = release.downloadUrl
            ?: return@withContext Result.failure(
                IllegalStateException("该版本没有可下载的安装包，请打开发布页手动下载"),
            )
        val directory = sink.directory()
            ?: return@withContext Result.failure(
                IllegalStateException("当前平台不支持应用内下载安装包，请打开发布页手动下载"),
            )
        val name = url.substringAfterLast('/').ifBlank { "thread-${release.version}" }
        val target = "$directory/$name"
        val temporary = "$target.part"
        var receivedBytes = 0L
        val job = scope.launch {
            val response = client.get(url)
            if (!response.status.isSuccess()) {
                error("下载失败：服务器返回 ${response.status.value}")
            }
            val total = response.headers["Content-Length"]?.toLongOrNull()
            val channel = response.bodyAsChannel()
            val buffer = ByteArray(64 * 1024)
            // Streamed to disk: a release package is tens of megabytes and buffering it whole
            // would turn a download into an out-of-memory crash.
            val writer = sink.open(temporary)
            try {
                while (true) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read <= 0) break
                    writer.write(buffer, read)
                    receivedBytes += read
                    onProgress(UpdateDownload(release.version, receivedBytes, total))
                }
            } finally {
                writer.close()
            }
            // The final name only appears once every byte is on disk.
            sink.commit(temporary, target)
        }
        downloadLock.withLock {
            downloadJob?.cancelAndJoin()
            downloadJob = job
        }
        try {
            job.join()
            Result.success(target)
        } catch (cancelled: CancellationException) {
            sink.delete(temporary)
            throw cancelled
        } catch (error: Throwable) {
            sink.delete(temporary)
            Result.failure(error as? Exception ?: Exception(error.message ?: "下载失败"))
        } finally {
            downloadLock.withLock {
                if (downloadJob === job) downloadJob = null
            }
        }
    }

    override fun cancelDownload() {
        downloadJob?.cancel()
    }

    override suspend fun clearDownloads() {
        withContext(ioDispatcher) { sink.clear() }
    }

    companion object {
        const val KEY_POLICY: String = "update_policy"
        const val DEFAULT_RELEASE_URL: String =
            "https://api.github.com/repos/sanniou/Thread/releases/latest"

        /** Matches a package this desktop build can actually install. */
        fun defaultAssetMatcher(name: String): Boolean {
            val lower = name.lowercase()
            return lower.endsWith(".deb") || lower.endsWith(".dmg") || lower.endsWith(".msi") ||
                lower.endsWith(".exe") || lower.endsWith(".apk") || lower.endsWith(".zip")
        }

        /**
         * Parses one release payload.
         *
         * Returns `null` when the payload has no usable `tag_name`/`html_url`: such a release
         * cannot be shown or opened, so reporting it would produce an update dialog leading
         * nowhere.
         */
        fun parseRelease(
            body: String,
            assetMatcher: (String) -> Boolean = ::defaultAssetMatcher,
        ): UpdateRelease? = runCatching {
            val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
            val version = root["tag_name"]?.jsonPrimitive?.contentOrNull
                ?.removePrefix("v")
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val pageUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val assets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val asset = assets.firstOrNull { entry ->
                assetMatcher(entry["name"]?.jsonPrimitive?.contentOrNull.orEmpty())
            }
            UpdateRelease(
                version = version,
                notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                downloadUrl = asset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull,
                pageUrl = pageUrl,
                publishedAtMillis = root["published_at"]?.jsonPrimitive?.contentOrNull
                    ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() },
                downloadBytes = asset?.get("size")?.jsonPrimitive?.longOrNull,
            )
        }.getOrNull()
    }
}
