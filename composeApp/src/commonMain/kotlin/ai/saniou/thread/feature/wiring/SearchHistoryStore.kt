package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Local search history, shared by every source.
 *
 * Why local: only Discourse answers `u/recent-searches.json`; Tieba and NMB have no such
 * endpoint, so a "recent searches" list that only worked on one source was a partial
 * feature. This store keeps the last [LIMIT] submitted terms per scope in
 * [SettingsRepository] (the app's own `KeyValue` table) and merges the remote list when a
 * source does provide one.
 *
 * Scopes: `null` (all sources) and each source id get their own key, so switching the
 * scope chip shows that scope's history instead of every source's terms mixed together.
 * A per-row delete rewrites the stored list, so `search.history` deletes one term rather
 * than clearing everything.
 */
class SearchHistoryStore(
    private val settings: SettingsRepository,
) {
    private val mutex = Mutex()

    /** Most recent first, newest submission at the head, duplicates moved up. */
    suspend fun terms(scope: String?): List<String> = mutex.withLock { read(scope) }

    suspend fun record(scope: String?, term: String) {
        val value = term.trim().take(MAX_TERM_LENGTH)
        if (value.isBlank()) return
        mutex.withLock {
            val current = read(scope)
            write(scope, (listOf(value) + current.filterNot { it.equals(value, ignoreCase = true) })
                .take(LIMIT))
        }
    }

    suspend fun remove(scope: String?, term: String) {
        val value = term.trim()
        if (value.isBlank()) return
        mutex.withLock {
            val current = read(scope)
            val next = current.filterNot { it.equals(value, ignoreCase = true) }
            if (next.size != current.size) write(scope, next)
        }
    }

    suspend fun clear(scope: String?) {
        mutex.withLock { write(scope, emptyList()) }
    }

    private suspend fun read(scope: String?): List<String> =
        settings.getValue<List<String>>(key(scope)).orEmpty()

    private suspend fun write(scope: String?, terms: List<String>) {
        settings.saveValue(key(scope), terms)
    }

    private fun key(scope: String?): String =
        "$KEY_PREFIX${scope ?: ALL_SCOPE}"

    private companion object {
        const val KEY_PREFIX = "v2.search.history."
        const val ALL_SCOPE = "all"
        const val LIMIT = 12
        const val MAX_TERM_LENGTH = 120
    }
}
