package ai.saniou.thread.feature.thread

/**
 * Post-window math shared by the reducer and its tests.
 *
 * The thread surface reads through `TopicStreamConnector` when a source exposes post
 * windows: the server returns a slice of posts plus the full id [stream], and every later
 * request names either the exact post ids at an edge or a target floor. Nothing here slices
 * an in-memory list — that is the page-model fallback ([ThreadState.serverWindows] `false`).
 *
 * Merge rules, all id-stable:
 * - dedupe by post id (the fresh server copy wins),
 * - order by floor with the original post pinned first,
 * - the OP survives a floor jump, so the header bookmark/poll/reaction targets stay valid.
 */
internal object ThreadWindow {

    /** How many posts one earlier/later request asks for. */
    const val PAGE_SIZE = 20

    fun merge(existing: List<ThreadPost>, incoming: List<ThreadPost>): List<ThreadPost> {
        if (incoming.isEmpty()) return existing
        val byId = LinkedHashMap<String, ThreadPost>(existing.size + incoming.size)
        existing.forEach { byId[it.id] = it }
        incoming.forEach { byId[it.id] = it }
        return byId.values.sortedWith(POST_ORDER)
    }

    /** Keeps the already-loaded OP when a window around a floor did not include post #1. */
    fun keepOriginal(
        posts: List<ThreadPost>,
        previous: List<ThreadPost>,
    ): List<ThreadPost> {
        if (posts.any { it.kind == PostKind.Original }) return posts
        val original = previous.firstOrNull { it.kind == PostKind.Original } ?: return posts
        return listOf(original) + posts
    }

    /** Ids strictly before the first loaded reply, capped at [PAGE_SIZE]. */
    fun earlierIds(stream: List<String>, loadedIds: Set<String>): List<String> {
        val first = stream.indexOfFirst { it in loadedIds }
        if (first < 0) return emptyList()
        val start = (first - PAGE_SIZE).coerceAtLeast(1)
        if (start >= first) return emptyList()
        return stream.subList(start, first)
    }

    /** Ids strictly after the last loaded post, capped at [PAGE_SIZE]. */
    fun laterIds(stream: List<String>, loadedIds: Set<String>): List<String> {
        val last = stream.indexOfLast { it in loadedIds }
        if (last < 0 || last >= stream.lastIndex) return emptyList()
        return stream.subList(last + 1, (last + 1 + PAGE_SIZE).coerceAtMost(stream.size))
    }

    /**
     * Whether an earlier window exists.
     *
     * The OP is not part of the presented reply list, so a stream index above 1 means there are
     * unloaded posts between the OP and the first loaded reply. Without a stream the floor gap
     * decides.
     */
    fun hasEarlier(
        stream: List<String>,
        loadedIds: Set<String>,
        earliestReplyFloor: Long?,
    ): Boolean {
        if (stream.isNotEmpty()) {
            val first = stream.indexOfFirst { it in loadedIds }
            if (first >= 0) return first > 1
        }
        return earliestReplyFloor.isNullOrGreaterThanOne()
    }

    /** Whether a later window exists, by stream position or by floor gap. */
    fun hasLater(
        stream: List<String>,
        loadedIds: Set<String>,
        latestFloor: Long?,
        highestFloor: Long,
    ): Boolean {
        if (stream.isNotEmpty()) {
            val last = stream.indexOfLast { it in loadedIds }
            if (last >= 0) return last < stream.lastIndex
        }
        if (latestFloor == null) return false
        return highestFloor > latestFloor
    }

    private fun Long?.isNullOrGreaterThanOne(): Boolean = this == null || this > 1L

    private val POST_ORDER: Comparator<ThreadPost> = compareBy(
        { if (it.kind == PostKind.Original) 0 else 1 },
        { it.floor ?: Long.MAX_VALUE },
    )
}
