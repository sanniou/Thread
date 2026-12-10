package ai.saniou.thread.feature.media.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** Persisted lifecycle of one offline download. */
@Serializable
enum class MediaDownloadState { QUEUED, RUNNING, COMPLETED, FAILED, CANCELED }

/**
 * One real download job.
 *
 * [receivedBytes]/[totalBytes] come from the transport's byte counter (and the response
 * Content-Length). `totalBytes == null` means the server sent no length; the UI must show
 * "已下载 N" rather than inventing a percentage. [savedPath] is non-null only after the
 * complete file was moved into place.
 */
@Serializable
data class MediaDownloadJob(
    val id: String,
    val url: String,
    val fileName: String,
    val state: MediaDownloadState = MediaDownloadState.QUEUED,
    val receivedBytes: Long = 0,
    val totalBytes: Long? = null,
    val attempts: Int = 0,
    val maxAttempts: Int = 3,
    val error: String? = null,
    val savedPath: String? = null,
    val createdAtMs: Long = 0,
) {
    val isTerminal: Boolean
        get() = state in setOf(
            MediaDownloadState.COMPLETED,
            MediaDownloadState.FAILED,
            MediaDownloadState.CANCELED,
        )

    val canRetry: Boolean
        get() = state == MediaDownloadState.FAILED && attempts < maxAttempts

    val percent: Int?
        get() {
            val total = totalBytes ?: return null
            if (total <= 0) return null
            return ((receivedBytes.toDouble() / total) * 100).toInt().coerceIn(0, 100)
        }

    companion object {
        val TerminalStates: Set<MediaDownloadState> = setOf(
            MediaDownloadState.COMPLETED,
            MediaDownloadState.FAILED,
            MediaDownloadState.CANCELED,
        )
    }
}

/**
 * Persistence slot for the queue. Read is total: a missing or corrupt document returns
 * an empty list, because a broken file must not prevent the app from starting.
 */
interface MediaDownloadStore {
    fun read(): List<MediaDownloadJob>

    fun write(jobs: List<MediaDownloadJob>)
}

/**
 * Real byte transfer boundary. [onProgress] is called with actual bytes read; the total
 * is the response length when known and null otherwise. Implementations write to a temp
 * file and only return the final path after every byte is on disk.
 */
interface MediaDownloadTransport {
    suspend fun download(
        url: String,
        suggestedFileName: String,
        onProgress: (receivedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String>
}

/**
 * Persisted download queue over the real media transport.
 *
 * - [restore] reads the stored jobs and converts an interrupted RUNNING row to FAILED
 *   with a truthful reason; completed rows stay listed in the media library.
 * - [enqueue]/[retry]/[cancel]/[remove] are suspend so each state change can be written
 *   through one [persistMutex], never leaving the file half-updated.
 * - Progress updates only repaint the flow; start/terminal transitions persist. A
 *   download writes its final name only after the transport confirms the complete file.
 */
class MediaDownloadQueue(
    private val store: MediaDownloadStore,
    private val transport: MediaDownloadTransport,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val mutableJobs = MutableStateFlow<List<MediaDownloadJob>>(emptyList())
    val jobs: StateFlow<List<MediaDownloadJob>> = mutableJobs.asStateFlow()

    private val active = mutableMapOf<String, Job>()
    private val persistMutex = Mutex()
    private var sequence = 0
    private var restored = false

    /**
     * Loads the persisted queue once; interrupted rows fail honestly instead of spinning.
     * Repeated calls (a second ⌘T window sharing the queue) are no-ops: re-reading would
     * race a live download and replace its RUNNING row with the stale interrupted one.
     */
    suspend fun restore() {
        if (restored) return
        restored = true
        val stored = runCatching { store.read() }.getOrDefault(emptyList())
        val repaired = stored.map { job ->
            if (job.state == MediaDownloadState.RUNNING) {
                job.copy(
                    state = MediaDownloadState.FAILED,
                    error = "上次下载在完成前中断，可重试",
                )
            } else {
                job
            }
        }
        mutableJobs.value = repaired
        if (repaired != stored) persist()
    }

    suspend fun enqueue(url: String, fileName: String? = null): Result<MediaDownloadJob> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("只支持 http(s) 下载地址"))
        }
        val id = "${nowMs()}-${sequence++}"
        val job = MediaDownloadJob(
            id = id,
            url = cleanUrl,
            fileName = sanitizeFileName(fileName?.trim().takeUnless { it.isNullOrBlank() }
                ?: cleanUrl.substringAfterLast('/').substringBefore('?')
                .ifBlank { "media-$id" }),
            createdAtMs = nowMs(),
        )
        mutableJobs.update { it + job }
        persist()
        start(job.id)
        return Result.success(job)
    }

    suspend fun retry(id: String) {
        val job = find(id) ?: return
        if (job.state != MediaDownloadState.FAILED && job.state != MediaDownloadState.CANCELED) return
        if (job.attempts >= job.maxAttempts) return
        mutableJobs.update { list -> list.map { if (it.id == id) it.copy(error = null) else it } }
        start(id)
    }

    suspend fun cancel(id: String) {
        active.remove(id)?.cancel()
        mutableJobs.update { list ->
            list.map { job ->
                if (job.id == id && !job.isTerminal) {
                    job.copy(state = MediaDownloadState.CANCELED, error = "已取消")
                } else {
                    job
                }
            }
        }
        persist()
    }

    suspend fun remove(id: String) {
        active.remove(id)?.cancel()
        mutableJobs.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    private fun start(id: String) {
        active.remove(id)?.cancel()
        val job = find(id) ?: return
        active[id] = scope.launch {
            mutableJobs.update { list ->
                list.map {
                    if (it.id == id) {
                        it.copy(
                            state = MediaDownloadState.RUNNING,
                            attempts = it.attempts + 1,
                            receivedBytes = 0,
                            totalBytes = null,
                            error = null,
                            savedPath = null,
                        )
                    } else {
                        it
                    }
                }
            }
            persist()
            val result = try {
                transport.download(job.url, job.fileName) { received, total ->
                    mutableJobs.update { list ->
                        list.map {
                            if (it.id == id) {
                                it.copy(receivedBytes = received, totalBytes = total)
                            } else {
                                it
                            }
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { path ->
                    mutableJobs.update { list ->
                        list.map {
                            if (it.id == id) {
                                it.copy(
                                    state = MediaDownloadState.COMPLETED,
                                    savedPath = path,
                                    error = null,
                                    receivedBytes = it.totalBytes ?: it.receivedBytes,
                                )
                            } else {
                                it
                            }
                        }
                    }
                },
                onFailure = { error ->
                    val cancelled = error is CancellationException
                    mutableJobs.update { list ->
                        list.map {
                            if (it.id == id) {
                                it.copy(
                                    state = if (cancelled) {
                                        MediaDownloadState.CANCELED
                                    } else {
                                        MediaDownloadState.FAILED
                                    },
                                    error = if (cancelled) {
                                        "已取消"
                                    } else {
                                        error.message?.takeIf(String::isNotBlank) ?: "下载失败"
                                    },
                                )
                            } else {
                                it
                            }
                        }
                    }
                },
            )
            active.remove(id)
            persist()
        }
    }

    private fun find(id: String): MediaDownloadJob? = mutableJobs.value.firstOrNull { it.id == id }

    private suspend fun persist() {
        val snapshot = mutableJobs.value
        persistMutex.withLock { store.write(snapshot) }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").take(120).ifBlank { "media" }
}
