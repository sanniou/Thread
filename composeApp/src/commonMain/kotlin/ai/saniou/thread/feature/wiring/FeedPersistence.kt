package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedMarkAllReadOutcome
import ai.saniou.thread.feature.feed.FeedPinsCodec
import ai.saniou.thread.feature.feed.FeedPreferences
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * The two feed writes that must be able to fail.
 *
 * Kept out of [DomainFeedDependencies] so that adapter stays a mapping layer: this is the
 * only place that knows the preference key layout and the bulk-read fan-out, and both are
 * exercised directly by tests.
 */
internal object FeedPersistence {

    /**
     * Bulk read write over the rows the page showed as unread.
     *
     * The per-row `setRead` path is the only honest writer: it owns the local visit marker
     * **and** the source's own visit call, and it reports a failure per row. Fanning out at
     * most [MARK_ALL_READ_CONCURRENCY] at a time keeps a 50-row page from opening 50
     * simultaneous requests, and every row answers its own outcome — a partial result is
     * reported as one, never rounded up to success.
     */
    suspend fun markAllRead(
        items: List<FeedItem>,
        setRead: suspend (FeedItem, Boolean) -> Result<Unit>,
    ): Result<FeedMarkAllReadOutcome> {
        if (items.isEmpty()) {
            return Result.success(FeedMarkAllReadOutcome(saved = emptyList(), failed = emptyList()))
        }
        val saved = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var firstError: String? = null
        val mutex = Mutex()
        val semaphore = Semaphore(MARK_ALL_READ_CONCURRENCY)
        coroutineScope {
            items.forEach { item ->
                launch {
                    semaphore.withPermit {
                        setRead(item, true).fold(
                            onSuccess = { mutex.withLock { saved += item.id } },
                            onFailure = { error ->
                                mutex.withLock {
                                    failed += item.id
                                    if (firstError == null) firstError = error.message ?: "写入失败"
                                }
                            },
                        )
                    }
                }
            }
        }
        return Result.success(
            FeedMarkAllReadOutcome(
                // Report in the order the page showed the rows, not in completion order.
                saved = items.map { it.id }.filter { it in saved },
                failed = items.map { it.id }.filter { it in failed },
                firstError = firstError,
            ),
        )
    }

    /**
     * Persists the view preferences.
     *
     * A `Result` because the layout on screen is optimistic: a host without a store, or a
     * throwing write, must reach the reader as a real failure and let the page put back the
     * preference it actually has on disk. All four keys are written inside one `runCatching`
     * so a mid-way throw is reported instead of leaving the set half-applied and silent.
     */
    suspend fun savePreferences(
        store: SettingsRepository?,
        preferences: FeedPreferences,
    ): Result<Unit> {
        if (store == null) {
            return Result.failure(IllegalStateException("当前宿主没有设置存储，视图设置未保存"))
        }
        return runCatching {
            store.saveValue(VIEW_MODE_KEY, preferences.viewMode.name)
            store.saveValue(COLUMN_WIDTH_KEY, preferences.columnWidthDp.toString())
            store.saveValue(MULTI_COLUMN_KEY, preferences.multiColumn.toString())
            store.saveValue(CATEGORY_PINS_KEY, FeedPinsCodec.encode(preferences))
        }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                Result.failure(
                    IllegalStateException("视图设置未保存：${error.message ?: "写入失败"}", error),
                )
            },
        )
    }

    /**
     * Persisted preference keys. The `v2.` prefix is part of the on-disk format — renaming
     * it would orphan every stored value — so it stays even though the code no longer has a
     * v2 layer.
     */
    const val VIEW_MODE_KEY = "v2.feed.view_mode"
    const val COLUMN_WIDTH_KEY = "v2.feed.column_width"
    const val MULTI_COLUMN_KEY = "v2.feed.multi_column"
    const val CATEGORY_PINS_KEY = "v2.feed.category_tabs"

    /**
     * Bulk read fan-out ceiling.
     *
     * Four is enough to hide per-request latency without turning a page of rows into a burst
     * the source can rate-limit or a desktop app can choke on.
     */
    const val MARK_ALL_READ_CONCURRENCY = 4
}
