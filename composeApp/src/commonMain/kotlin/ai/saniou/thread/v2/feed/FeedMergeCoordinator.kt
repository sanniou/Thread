package ai.saniou.thread.v2.feed

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageToken

/** One source's continuation state in the multi-source feed merge. */
data class FeedSourceCursorState(
    val sourceId: String,
    val next: PageToken?,
    val exhausted: Boolean,
    val buffer: List<FeedItemV2>,
    val started: Boolean,
)

/** One bounded UI page produced by [FeedMergeCoordinator]. */
data class FeedMergeOutcomeV2(
    val items: List<FeedItemV2>,
    val tokens: Map<String, PageToken>,
    val exhaustedSourceIds: Set<String>,
    val hasMore: Boolean,
)

/**
 * Merges independent per-source pages into bounded UI pages.
 *
 * Each source keeps its own opaque token and a buffer of rows that did not fit
 * into the last emitted page. Rows are deduped by `sourceId:itemId`; the merge
 * order is the caller's comparator over the buffered rows (never "page N of
 * every source", which cannot preserve a global order).
 *
 * A query change (different [begin] fingerprint, or an empty token map which
 * means "restart") drops every token and buffer. A failed source keeps its
 * token so the next retry can continue from the same place.
 */
class FeedMergeCoordinator(private val pageSize: Int = DEFAULT_PAGE_SIZE) {

    private var fingerprint: String? = null
    private val order = mutableListOf<String>()
    private val states = linkedMapOf<String, MutableSourceCursorState>()
    private val emittedKeys = mutableSetOf<String>()

    init {
        require(pageSize > 0) { "pageSize must be positive" }
    }

    /**
     * Starts (or continues) a merge session.
     *
     * [tokens] comes from the surface state. [restart] is the explicit "this is a
     * new query/refresh" signal: only a restart drops buffers and emitted keys.
     * Treating an empty token map as a restart is wrong: a source can be exhausted
     * (`next == null`) while its rows still sit in a buffer, and the next append
     * would then refetch page one instead of draining them.
     */
    fun begin(
        fingerprint: String,
        sourceIds: List<String>,
        tokens: Map<String, PageToken>,
        restart: Boolean = false,
    ) {
        if (fingerprint != this.fingerprint || restart) {
            this.fingerprint = fingerprint
            order.clear()
            states.clear()
            emittedKeys.clear()
        }
        val targetIds = sourceIds.toSet()
        // Keep non-target buffers: a retry can ask for a subset of sources and must
        // not discard rows another source already buffered for the next page.
        order.removeAll { it !in targetIds }
        sourceIds.forEach { sourceId ->
            if (sourceId !in states) {
                states[sourceId] = MutableSourceCursorState(sourceId)
            }
            if (sourceId !in order) order += sourceId
            val state = states.getValue(sourceId)
            state.failed = false
            if (!state.started) state.next = tokens[sourceId]
        }
    }

    /** Sources that should be pulled now: empty buffer and a possible next page. */
    fun targets(): List<FeedSourceCursorState> = order.mapNotNull { sourceId ->
        states[sourceId]?.takeIf { it.needsPage() }?.snapshot()
    }

    fun accept(sourceId: String, page: Page<FeedItemV2>) {
        val state = states.getOrPut(sourceId) {
            order += sourceId
            MutableSourceCursorState(sourceId)
        }
        state.next = page.next
        state.exhausted = page.next == null && !page.hasMore
        state.started = true
        state.buffer = appendDistinct(state.buffer, page.items)
    }

    /** A failed source keeps its token; the next load retries it from that token. */
    fun fail(sourceId: String) {
        states[sourceId]?.let { state ->
            state.failed = true
            state.started = false
        }
    }

    fun canAdvance(): Boolean = order.any { sourceId ->
        states[sourceId]?.let { !it.exhausted } == true
    }

    fun bufferedCount(): Int = order.sumOf { states[it]?.buffer?.size ?: 0 }

    fun drain(comparator: Comparator<FeedItemV2>?): FeedMergeOutcomeV2 {
        val rows = order.flatMap { sourceId -> states[sourceId]?.buffer.orEmpty() }
        val deduped = rows
            .filterNot { it.mergeKey in emittedKeys }
            .distinctBy { it.mergeKey }
        val ordered = if (comparator == null) deduped else deduped.sortedWith(comparator)
        val emitted = ordered.take(pageSize)
        emittedKeys += emitted.map { it.mergeKey }
        val remainder = ordered.drop(pageSize).groupBy { it.sourceId }
        states.forEach { (sourceId, state) ->
            state.buffer = remainder[sourceId].orEmpty()
        }
        val tokens = buildMap {
            states.forEach { (sourceId, state) ->
                state.next?.let { put(sourceId, it) }
            }
        }
        val exhausted = states.filterValues { it.exhausted }.keys
        return FeedMergeOutcomeV2(
            items = emitted,
            tokens = tokens,
            exhaustedSourceIds = exhausted,
            hasMore = states.values.any { it.next != null || it.buffer.isNotEmpty() },
        )
    }

    private fun MutableSourceCursorState.needsPage(): Boolean =
        !failed && !exhausted && buffer.isEmpty() && (!started || next != null)

    private fun MutableSourceCursorState.snapshot(): FeedSourceCursorState =
        FeedSourceCursorState(
            sourceId = sourceId,
            next = next,
            exhausted = exhausted,
            buffer = buffer,
            started = started,
        )

    private fun appendDistinct(
        existing: List<FeedItemV2>,
        incoming: List<FeedItemV2>,
    ): List<FeedItemV2> {
        if (incoming.isEmpty()) return existing
        val known = existing.mapTo(HashSet()) { it.mergeKey }
        return existing + incoming.filter { known.add(it.mergeKey) }
    }

    private class MutableSourceCursorState(val sourceId: String) {
        var next: PageToken? = null
        var exhausted: Boolean = false
        var buffer: List<FeedItemV2> = emptyList()
        var started: Boolean = false
        var failed: Boolean = false
    }

    companion object {
        /** Default UI page size; adapters may pass the surface's own bounded size. */
        const val DEFAULT_PAGE_SIZE = 30
    }
}

/** Stable row identity across sources: `sourceId:itemId`. */
internal val FeedItemV2.mergeKey: String
    get() = "$sourceId:${id.substringAfter(':')}"
