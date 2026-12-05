package ai.saniou.thread.v2.thread

/**
 * 楼中楼 pages, body expansion and read marking.
 *
 * A first nested request is a real server page (the preview is not a page); a follow-up appends
 * with the cursor the server reported. A page already in flight ignores the event, so a double
 * click cannot issue two overlapping requests for the same parent.
 */

object ThreadReducerNestedV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.ToggleNested -> toggleNested(state, event.postId)
        is ThreadEventV2.LoadNestedReplies -> onLoadNestedReplies(state, event.postId)
        is ThreadEventV2.NestedRepliesLoaded -> onNestedRepliesLoaded(state, event)
        is ThreadEventV2.NestedRepliesFailed -> onNestedRepliesFailed(state, event)
        is ThreadEventV2.ToggleBodyExpanded -> toggleBody(state, event.postId)
        is ThreadEventV2.MarkRead -> onMarkRead(state, event.postIds)
        else -> state.reduction()
    }

private fun toggleNested(state: ThreadStateV2, postId: String): ThreadReductionV2 {
    if (state.post(postId) == null) return state.reduction()
    val expanded = if (postId in state.expandedNested) {
        state.expandedNested - postId
    } else {
        state.expandedNested + postId
    }
    return state.copy(expandedNested = expanded).reduction()
}

/**
 * The reader asked for more 楼中楼.
 *
 * A first request is a real server page (the preview is not a page), so the cursor is null
 * and the reducer shows a loading row instead of the preview. A follow-up request appends
 * using the cursor the server reported. While a request is in flight the event is ignored, so
 * a double click cannot issue two overlapping requests for the same parent.
 */
private fun onLoadNestedReplies(state: ThreadStateV2, postId: String): ThreadReductionV2 {
    val post = state.post(postId) ?: return state.reduction()
    if (!state.dialect.showsNestedReplies) return state.reduction()
    val current = state.nestedPages[postId]
    if (current?.loading == true) return state.reduction()
    val loaded = current != null && current.replies.isNotEmpty()
    if (loaded && current.nextCursor == null) return state.reduction()
    val topicId = state.header?.topicId ?: post.topicId
    val next = (current ?: NestedRepliesStateV2()).copy(loading = true, error = null)
    return state.copy(nestedPages = state.nestedPages + (postId to next)).reduction(
        ThreadEffectV2.LoadNestedReplies(
            topicId = topicId,
            postId = postId,
            cursor = if (loaded) current.nextCursor else null,
            append = loaded,
        ),
    )
}

private fun onNestedRepliesLoaded(
    state: ThreadStateV2,
    event: ThreadEventV2.NestedRepliesLoaded,
): ThreadReductionV2 {
    if (state.post(event.postId) == null) return state.reduction()
    val previous = state.nestedPages[event.postId]
    val incoming = event.page.replies
    // Appending must not duplicate a row the server returned twice (a page boundary can
    // repeat the last row when new replies arrive between two requests).
    val merged = if (event.append && previous != null) {
        val seen = previous.replies.mapTo(HashSet()) { it.id }
        previous.replies + incoming.filter { it.id !in seen }
    } else {
        incoming
    }
    val page = NestedRepliesStateV2(
        replies = merged,
        nextCursor = event.page.nextCursor,
        total = event.page.total ?: previous?.total ?: state.post(event.postId)?.nestedTotal,
        loading = false,
        error = null,
    )
    return state.copy(
        nestedPages = state.nestedPages + (event.postId to page),
        // A server page is the whole list for this parent, so the preview expansion flag
        // is meaningless from now on.
        expandedNested = state.expandedNested - event.postId,
    ).reduction()
}

private fun onNestedRepliesFailed(
    state: ThreadStateV2,
    event: ThreadEventV2.NestedRepliesFailed,
): ThreadReductionV2 {
    if (state.post(event.postId) == null) return state.reduction()
    val previous = state.nestedPages[event.postId]
    val page = (previous ?: NestedRepliesStateV2()).copy(
        loading = false,
        error = event.message ?: "楼中楼加载失败",
    )
    return state.copy(nestedPages = state.nestedPages + (event.postId to page)).reduction()
}

private fun toggleBody(state: ThreadStateV2, postId: String): ThreadReductionV2 {
    if (state.post(postId) == null) return state.reduction()
    val expanded = if (postId in state.expandedBodies) {
        state.expandedBodies - postId
    } else {
        state.expandedBodies + postId
    }
    return state.copy(expandedBodies = expanded).reduction()
}

private fun onMarkRead(state: ThreadStateV2, postIds: Set<String>): ThreadReductionV2 {
    if (postIds.isEmpty()) return state.reduction()
    val header = state.header ?: return state.reduction()
    return state.copy(readPostIds = state.readPostIds + postIds).reduction(
        ThreadEffectV2.MarkRead(header.sourceId, header.topicId, postIds),
    )
}
}
