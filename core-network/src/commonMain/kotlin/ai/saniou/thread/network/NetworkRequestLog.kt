package ai.saniou.thread.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

/**
 * One finished (or failed) request, already redacted.
 *
 * Only the method, host, path, status, duration and verdict are kept: no headers, no cookies,
 * no query string and no body ever enters the buffer, so the log can be copied into a bug
 * report without leaking a session. [path] is the encoded path only — a tracking parameter or
 * an uploaded file name behind `?` is dropped at the call site.
 */
data class NetworkRequestLogEntry(
    val method: String,
    val host: String,
    val path: String,
    val status: Int?,
    val durationMillis: Long,
    val atEpochMillis: Long,
    /** Real failure text (`ConnectException`, `HttpRequestTimeoutException`, ...), never invented. */
    val error: String? = null,
    /** Source id the client belongs to; `null` for shared/probe clients. */
    val sourceId: String? = null,
    /** Redirect hops taken for this entry (0 = the server answered directly). */
    val hops: Int = 0,
) {
    val succeeded: Boolean
        get() = error == null && status != null && status in 200..399

    /** `GET linux.do/latest.json 200 · 143 ms`, redacted and copy-safe. */
    fun toLine(): String = buildString {
        append(method)
        append(' ')
        append(host)
        if (path.isNotEmpty()) append('/').append(path.trimStart('/'))
        append(' ')
        append(status?.toString() ?: "—")
        append(" · ")
        append(durationMillis)
        append(" ms")
        if (hops > 0) append(" · ").append(hops).append(" 跳")
        if (sourceId != null) append(" · ").append(sourceId)
        error?.let { append(" · ").append(it) }
    }
}

/**
 * Bounded, process-wide ring buffer of request outcomes behind Settings → 网络 → 诊断.
 *
 * Why bounded: the audit found no request log at all, and an unbounded one is worse than none
 * (it grows with every poll until the app dies). [capacity] entries are kept, oldest dropped
 * first; the copy action renders the snapshot, so the memory held is exactly one small list.
 *
 * Why a singleton: the app builds one Ktor client per API surface, and a per-client log would
 * only show the page the user happens to be reading.
 */
class NetworkRequestLog(
    private val capacity: Int = DEFAULT_CAPACITY,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    init {
        require(capacity > 0) { "capacity must be positive" }
    }

    private val mutable = MutableStateFlow<List<NetworkRequestLogEntry>>(emptyList())

    /** Newest first; at most [capacity] entries. */
    val entries: StateFlow<List<NetworkRequestLogEntry>> = mutable.asStateFlow()

    fun record(
        method: String,
        url: String,
        status: Int?,
        durationMillis: Long,
        error: String? = null,
        sourceId: String? = null,
        hops: Int = 0,
    ) {
        val (host, path) = redact(url)
        val entry = NetworkRequestLogEntry(
            method = method.uppercase(),
            host = host,
            path = path,
            status = status,
            durationMillis = durationMillis.coerceAtLeast(0),
            atEpochMillis = clock(),
            error = error?.take(MAX_ERROR_LENGTH),
            sourceId = sourceId,
            hops = hops,
        )
        mutable.update { previous -> (listOf(entry) + previous).take(capacity) }
    }

    fun clear() {
        mutable.value = emptyList()
    }

    /** Text the copy/share action puts on the clipboard; header line + one line per entry. */
    fun exportText(): String = exportTextOf(mutable.value)

    companion object {
        /** Pure renderer shared with the Settings store (which holds a snapshot, not the log). */
        fun exportTextOf(entries: List<NetworkRequestLogEntry>): String {
            if (entries.isEmpty()) return "请求记录为空"
            return buildString {
                append("Thread 网络请求记录（最近 ")
                append(entries.size)
                append(" 条，已去除查询参数）")
                append('\n')
                entries.forEach { append(it.toLine()).append('\n') }
            }
        }

        const val DEFAULT_CAPACITY: Int = 200
        private const val MAX_ERROR_LENGTH: Int = 200
        private const val MAX_PATH_LENGTH: Int = 160

        /** Process-wide instance every production client records into. */
        val shared: NetworkRequestLog = NetworkRequestLog()

        /**
         * Splits a URL into `host` + `path`, dropping scheme, query and fragment. A malformed
         * URL is kept as its authority-less text so the entry still says which host was tried.
         */
        internal fun redact(url: String): Pair<String, String> {
            val withoutFragment = url.substringBefore('#')
            val withoutQuery = withoutFragment.substringBefore('?')
            val afterScheme = withoutQuery.substringAfter("://", withoutQuery)
            val authority = afterScheme.substringBefore('/')
            val path = afterScheme.substringAfter('/', "").take(MAX_PATH_LENGTH)
            return authority to path
        }
    }
}
