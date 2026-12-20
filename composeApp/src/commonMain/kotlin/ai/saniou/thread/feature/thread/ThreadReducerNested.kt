package ai.saniou.thread.feature.thread

/**
 * 楼中楼 pages, body expansion and read marking.
 *
 * A first nested request is a real server page (the preview is not a page); a follow-up appends
 * with the cursor the server reported. A page already in flight ignores the event, so a double
 * click cannot issue two overlapping requests for the same parent.
 */

object ThreadReducerNested {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is ThreadEvent.ToggleNested -> toggleNested(state, event.postId)
        is ThreadEvent.LoadNestedReplies -> onLoadNestedReplies(state, event.postId)
        is ThreadEvent.NestedRepliesLoaded -> onNestedRepliesLoaded(state, event)
        is ThreadEvent.NestedRepliesFailed -> onNestedRepliesFailed(state, event)
        is ThreadEvent.CopyNestedReplyText -> copyNestedReplyText(state, event)
        is ThreadEvent.ReportNestedReply -> reportNestedReply(state, event)
        is ThreadEvent.ToggleNestedLike -> toggleNestedLike(state, event)
        is ThreadEvent.NestedLikeFailed -> onNestedLikeFailed(state, event)
        is ThreadEvent.ToggleBodyExpanded -> toggleBody(state, event.postId)
        is ThreadEvent.MarkRead -> onMarkRead(state, event.postIds)
        else -> state.reduction()
    }

private fun toggleNested(state: ThreadState, postId: String): ThreadReduction {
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
private fun onLoadNestedReplies(state: ThreadState, postId: String): ThreadReduction {
    val post = state.post(postId) ?: return state.reduction()
    if (!state.dialect.showsNestedReplies) return state.reduction()
    val current = state.nestedPages[postId]
    if (current?.loading == true) return state.reduction()
    val loaded = current != null && current.replies.isNotEmpty()
    if (loaded && current.nextCursor == null) return state.reduction()
    val topicId = state.header?.topicId ?: post.topicId
    val next = (current ?: NestedRepliesState()).copy(loading = true, error = null)
    return state.copy(nestedPages = state.nestedPages + (postId to next)).reduction(
        ThreadEffect.LoadNestedReplies(
            topicId = topicId,
            postId = postId,
            cursor = if (loaded) current.nextCursor else null,
            append = loaded,
        ),
    )
}

private fun onNestedRepliesLoaded(
    state: ThreadState,
    event: ThreadEvent.NestedRepliesLoaded,
): ThreadReduction {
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
    val page = NestedRepliesState(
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
    state: ThreadState,
    event: ThreadEvent.NestedRepliesFailed,
): ThreadReduction {
    if (state.post(event.postId) == null) return state.reduction()
    val previous = state.nestedPages[event.postId]
    val page = (previous ?: NestedRepliesState()).copy(
        loading = false,
        error = event.message ?: "楼中楼加载失败",
    )
    return state.copy(nestedPages = state.nestedPages + (event.postId to page)).reduction()
}

/**
 * Copy one nested reply's body.
 *
 * The row that dispatched the event is display state; the reducer re-reads the body from the
 * same list the reader saw ([ThreadState.visibleNested], where a server page replaces the
 * preview), so a stale menu cannot copy a row that was replaced by a newer page. A blocked
 * sub-post is refused here as well as in the menu: its body must never reach the clipboard
 * through a stale event.
 */
private fun copyNestedReplyText(
    state: ThreadState,
    event: ThreadEvent.CopyNestedReplyText,
): ThreadReduction {
    val post = state.post(event.postId)
        ?: return state.reduction(ThreadEffect.Notify("这条楼中楼已不在已加载范围内"))
    // `visibleNested` is the list the reader saw (server page replacing the preview, dialect
    // depth cap applied), so a stale menu cannot copy a row the newer page dropped.
    val reply = state.visibleNested(post).firstOrNull { it.id == event.replyId }
        ?: return state.reduction(ThreadEffect.Notify("这条楼中楼已不在已加载范围内"))
    if (reply.blockedReason != null) {
        return state.reduction(ThreadEffect.Notify("这条楼中楼已被屏蔽，展开后才能复制"))
    }
    val text = reply.body.trim()
    if (text.isEmpty()) return state.reduction(ThreadEffect.Notify("这条楼中楼没有可复制的内容"))
    return state.reduction(ThreadEffect.CopyText(text))
}

/**
 * 举报 one 楼中楼.
 *
 * A sub-post is a real post id on Tieba, so the source's own report route addresses it
 * exactly; a source that advertises no report path never renders the action.
 */
private fun reportNestedReply(
    state: ThreadState,
    event: ThreadEvent.ReportNestedReply,
): ThreadReduction {
    if (!state.dialect.supportsReport) return state.reduction()
    val post = state.post(event.postId) ?: return state.reduction()
    val reply = state.visibleNested(post).firstOrNull { it.id == event.replyId }
        ?: return state.reduction(ThreadEffect.Notify("这条楼中楼已不在已加载范围内"))
    if (reply.blockedReason != null) return state.reduction()
    // A sub-post has no presentation row of its own: the picker opens for the reply id and
    // the connector addresses it as a real post, so the same reason list applies.
    return ThreadReducerReport.reduce(state, ThreadEvent.ReportPost(reply.id))
}

/**
 * 点赞 one 楼中楼 optimistically, then ask the connector's sub-post endpoint.
 *
 * The row can live in the inline preview or in a loaded server page; both are written so
 * the visible row and the stored page cannot disagree. The server does not report a
 * sub-post liked flag, so the toggle is the reader's own state and is reversed on failure.
 */
private fun toggleNestedLike(
    state: ThreadState,
    event: ThreadEvent.ToggleNestedLike,
): ThreadReduction {
    if (!state.dialect.supportsNestedActions) return state.reduction()
    val post = state.post(event.postId) ?: return state.reduction()
    val reply = state.visibleNested(post).firstOrNull { it.id == event.replyId }
        ?: return state.reduction()
    if (reply.blockedReason != null) return state.reduction()
    val liked = !reply.liked
    val updated = reply.copy(
        liked = liked,
        likeCount = if (liked) reply.likeCount + 1 else (reply.likeCount - 1).coerceAtLeast(0),
    )
    val next = state.withNestedReply(post, updated) ?: return state.reduction()
    val topicId = state.header?.topicId ?: post.topicId
    return next.reduction(
        ThreadEffect.SetNestedLike(topicId = topicId, replyId = reply.id, liked = liked),
    )
}

private fun onNestedLikeFailed(
    state: ThreadState,
    event: ThreadEvent.NestedLikeFailed,
): ThreadReduction {
    val post = state.post(event.postId) ?: return state.reduction()
    val reply = state.visibleNested(post).firstOrNull { it.id == event.replyId }
        ?: return state.reduction(ThreadEffect.Notify(event.message ?: "点赞失败"))
    val reverted = reply.copy(
        liked = !reply.liked,
        likeCount = if (reply.liked) {
            (reply.likeCount - 1).coerceAtLeast(0)
        } else {
            reply.likeCount + 1
        },
    )
    val next = state.withNestedReply(post, reverted) ?: return state.reduction()
    return next.reduction(ThreadEffect.Notify(event.message ?: "点赞失败，已还原"))
}

/** Write [updated] into the preview list or the loaded page, never both. */
private fun ThreadState.withNestedReply(
    post: ThreadPost,
    updated: ThreadNestedReply,
): ThreadState? {
    if (post.nestedReplies.any { it.id == updated.id }) {
        val replaced = post.copy(
            nestedReplies = post.nestedReplies.map { if (it.id == updated.id) updated else it },
        )
        return copy(posts = posts.replaced(replaced))
    }
    val page = nestedPages[post.id] ?: return null
    if (page.replies.none { it.id == updated.id }) return null
    val replacedPage = page.copy(
        replies = page.replies.map { if (it.id == updated.id) updated else it },
    )
    return copy(nestedPages = nestedPages + (post.id to replacedPage))
}

private fun toggleBody(state: ThreadState, postId: String): ThreadReduction {
    if (state.post(postId) == null) return state.reduction()
    val expanded = if (postId in state.expandedBodies) {
        state.expandedBodies - postId
    } else {
        state.expandedBodies + postId
    }
    return state.copy(expandedBodies = expanded).reduction()
}

private fun onMarkRead(state: ThreadState, postIds: Set<String>): ThreadReduction {
    if (postIds.isEmpty()) return state.reduction()
    val header = state.header ?: return state.reduction()
    return state.copy(readPostIds = state.readPostIds + postIds).reduction(
        ThreadEffect.MarkRead(header.sourceId, header.topicId, postIds),
    )
}
}
