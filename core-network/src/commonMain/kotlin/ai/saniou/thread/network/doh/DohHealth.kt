package ai.saniou.thread.network.doh

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One real provider attempt made by [JsonDohResolver]; never synthesized. */
data class DohAttempt(
    val providerName: String,
    val hostname: String,
    val success: Boolean,
    val latencyMillis: Long,
    val atEpochMillis: Long,
    val error: String? = null,
)

/**
 * Last attempt plus the most recent result per provider.
 *
 * [last] is what the Network settings diagnostics shows as "engine resolution": the
 * provider that actually answered (or the last one that failed) and how long it took.
 * Cached answers do not produce an attempt, so a cache hit never rewrites history.
 */
data class DohHealthSnapshot(
    val last: DohAttempt? = null,
    val providers: Map<String, DohAttempt> = emptyMap(),
) {
    /** Providers that answered successfully at least once, in first-seen order. */
    val healthyProviders: List<String>
        get() = providers.values.filter { it.success }.map { it.providerName }
}

/**
 * Read/clear seam for the DoH cache the engine actually resolves through.
 *
 * Settings only needs these two operations, so the store does not have to expose the
 * resolver (or let a caller swap it).
 */
interface DohCacheAdmin {
    suspend fun entries(): List<DohCacheEntry>
    suspend fun clear()

    companion object {
        /** For graphs/tests without a resolver: no entries, clearing is a no-op. */
        val Empty: DohCacheAdmin = object : DohCacheAdmin {
            override suspend fun entries(): List<DohCacheEntry> = emptyList()
            override suspend fun clear() = Unit
        }
    }
}

/** Thread-safe sink shared by the engine resolver and the Settings diagnostics. */
class DohHealthStore {

    private val mutable = MutableStateFlow(DohHealthSnapshot())

    val snapshot: StateFlow<DohHealthSnapshot> = mutable.asStateFlow()

    fun record(attempt: DohAttempt) {
        mutable.update { previous ->
            DohHealthSnapshot(
                last = attempt,
                providers = previous.providers + (attempt.providerName to attempt),
            )
        }
    }

    companion object {
        /** Sink for callers that do not surface health (tests, plain probes). Records are kept in memory only. */
        val NoOp: DohHealthStore = DohHealthStore()
    }
}
