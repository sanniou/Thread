package ai.saniou.thread.v2.feed

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

/**
 * One merged read across the sources in scope.
 *
 * Each source keeps its own token and buffer; [FeedMergeCoordinator] turns the per-source pages
 * into bounded UI pages. A source that fails keeps its token so a retry can continue from the
 * same place, and its failure travels as data (the rows of healthy sources stay visible). The
 * read only fails when every source failed.
 */
internal class FeedMultiSourceReaderV2(
    private val merge: FeedMergeCoordinator,
    private val mergePageSize: Int,
    private val sourceName: (String) -> String,
    private val getSource: (String) -> Source?,
) {
    init {
        require(mergePageSize > 0) { "mergePageSize must be positive" }
    }

    suspend fun read(
        query: FeedQueryV2,
        targets: List<String>,
        append: Boolean,
        fetch: suspend (Source, PageToken?) -> Result<Page<FeedItemV2>>,
        hideBlocked: (List<FeedItemV2>) -> Pair<List<FeedItemV2>, Int>,
    ): Result<FeedPageDataV2> {
        merge.begin(query.fingerprint(), targets, query.tokens, restart = !append)
        val loaded = linkedSetOf<String>()
        val failures = linkedMapOf<String, FeedSourceFailureV2>()
        var lastOutcomes: List<SourceOutcome> = emptyList()
        var rounds = 0
        while (rounds < MAX_PULL_ROUNDS) {
            val pending = merge.targets()
            if (pending.isEmpty()) break
            val outcomes = supervisorScope {
                pending.map { cursor ->
                    async {
                        val source = getSource(cursor.sourceId)
                        if (source == null) {
                            SourceOutcome.Failure(
                                cursor.sourceId,
                                "未知来源：${cursor.sourceId}",
                                IllegalStateException("未知来源：${cursor.sourceId}"),
                            )
                        } else {
                            fetch(source, cursor.next).fold(
                                onSuccess = { SourceOutcome.Success(cursor.sourceId, it) },
                                onFailure = {
                                    SourceOutcome.Failure(
                                        cursor.sourceId,
                                        it.message ?: "加载失败",
                                        it,
                                    )
                                },
                            )
                        }
                    }
                }.awaitAll()
            }
            lastOutcomes = outcomes
            outcomes.forEach { outcome ->
                when (outcome) {
                    is SourceOutcome.Success -> {
                        merge.accept(outcome.sourceId, outcome.page)
                        loaded += outcome.sourceId
                        failures.remove(outcome.sourceId)
                    }

                    is SourceOutcome.Failure -> {
                        merge.fail(outcome.sourceId)
                        failures[outcome.sourceId] = FeedSourceFailureV2(
                            sourceId = outcome.sourceId,
                            sourceName = sourceName(outcome.sourceId),
                            message = outcome.message,
                        )
                    }
                }
            }
            if (merge.bufferedCount() >= mergePageSize || !merge.canAdvance()) break
            rounds += 1
        }
        if (loaded.isEmpty() && failures.isNotEmpty()) {
            val single = lastOutcomes.singleOrNull() as? SourceOutcome.Failure
            return Result.failure(
                single?.cause ?: IllegalStateException(failureSummary(failures.values)),
            )
        }
        val merged = merge.drain(query.sort.takeUnless { query.keyword != null }?.feedItemComparator())
        val (visible, blocked) = hideBlocked(merged.items)
        return Result.success(
            FeedPageDataV2(
                items = visible,
                loadedSourceIds = loaded,
                tokens = merged.tokens,
                hasMore = merged.hasMore,
                totalItems = null,
                totalPages = null,
                hiddenByFilter = blocked,
                failures = failures.values.toList(),
            ),
        )
    }

    private sealed interface SourceOutcome {
        val sourceId: String

        data class Success(
            override val sourceId: String,
            val page: Page<FeedItemV2>,
        ) : SourceOutcome

        data class Failure(
            override val sourceId: String,
            val message: String,
            val cause: Throwable,
        ) : SourceOutcome
    }

    private companion object {
        /** A short page may need a few small source pages to fill; bounded to stay finite. */
        const val MAX_PULL_ROUNDS = 8
    }
}
