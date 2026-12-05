package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
/**
 * Pure thread reducer: loading, paging, post windows, floor jumps and read marking.
 *
 * The reader had two paging models and now has exactly one entry point per event:
 *
 * - **server windows** ([ThreadStateV2.serverWindows]): the loaded slice comes from
 *   `TopicStreamConnector`, the full id [ThreadStateV2.stream] is kept, and earlier/later loads
 *   name real post ids (or a target floor). Loaded header and posts are never replaced by a
 *   spinner or an error — a failed edge becomes a [ThreadWindowErrorV2] beside that edge.
 * - **page slices** (the fallback for sources without a stream connector): bounded
 *   `getTopicCommentsPage` token pages; the reducer appends or replaces the rows it
 *   receives and never slices an unbounded in-memory list.
 *
 * Post actions live in [ThreadReducerPostV2], composer/draft transitions in
 * [ThreadReducerComposerV2].
 */
object ThreadReducerV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.Loaded -> onLoaded(state, event)
        is ThreadEventV2.LoadFailed -> onLoadFailed(state, event)
        ThreadEventV2.Refresh -> reload(state, ThreadPageLoadV2.Refresh)
        ThreadEventV2.Retry -> reload(state.clearErrors(), ThreadPageLoadV2.Refresh)
        ThreadEventV2.LoadNextPage -> loadEdge(state, earlier = false)
        ThreadEventV2.LoadPreviousPage -> loadEdge(state, earlier = true)
        is ThreadEventV2.RetryPage -> retryPage(state, event.page)
        is ThreadEventV2.RetryWindow -> retryWindow(state, event.earlier)
        is ThreadEventV2.AnchorChanged -> state.copy(
            anchorPostId = event.postId,
            // The jump highlight belongs to the moment of the jump: once the reader scrolls
            // somewhere else it must not reappear when that row is composed again.
            highlightPostId = state.highlightPostId?.takeIf { it == event.postId },
        ).reduction()
        ThreadEventV2.JumpToFirstUnread -> onJumpToFirstUnread(state)
        ThreadEventV2.OpenJumpDialog -> onOpenJumpDialog(state)
        is ThreadEventV2.JumpInputChanged ->
            state.copy(jumpInput = event.input, jumpError = null).reduction()
        ThreadEventV2.SubmitJump -> onSubmitJump(state)
        is ThreadEventV2.JumpToFloor -> onSubmitJump(state.copy(jumpInput = event.input))
        ThreadEventV2.DismissJumpDialog ->
            state.copy(jumpDialogOpen = false, jumpError = null).reduction()
        ThreadEventV2.TogglePoOnly -> togglePoOnly(state)
        ThreadEventV2.ToggleReverse -> toggleReverse(state)
        ThreadEventV2.ToggleNestedVisible ->
            state.copy(nestedVisible = !state.nestedVisible).reduction()
        is ThreadEventV2.ToggleNested -> toggleNested(state, event.postId)
        is ThreadEventV2.LoadNestedReplies -> onLoadNestedReplies(state, event.postId)
        is ThreadEventV2.NestedRepliesLoaded -> onNestedRepliesLoaded(state, event)
        is ThreadEventV2.NestedRepliesFailed -> onNestedRepliesFailed(state, event)
        is ThreadEventV2.ToggleBodyExpanded -> toggleBody(state, event.postId)
        is ThreadEventV2.MarkRead -> onMarkRead(state, event.postIds)
        // Composer and draft transitions.
        ThreadEventV2.StartReply,
        is ThreadEventV2.ReplyTo,
        is ThreadEventV2.Quote,
        ThreadEventV2.ExpandComposer,
        ThreadEventV2.CollapseComposer,
        ThreadEventV2.OpenAttachments,
        ThreadEventV2.ToggleEmojiPicker,
        ThreadEventV2.CancelEdit,
        ThreadEventV2.ClearComposerTarget,
        is ThreadEventV2.DraftChanged,
        is ThreadEventV2.DraftLoaded,
        ThreadEventV2.DraftPersisted,
        ThreadEventV2.DraftSaveFailed,
        is ThreadEventV2.AttachmentPicked,
        ThreadEventV2.AttachmentRemoved,
        ThreadEventV2.SendReply,
        is ThreadEventV2.SendSucceeded,
        is ThreadEventV2.SendFailed,
        is ThreadEventV2.EditSucceeded,
        is ThreadEventV2.EditFailed,
        ThreadEventV2.DismissComposerError -> ThreadReducerComposerV2.reduce(state, event)
        else -> ThreadReducerPostV2.reduce(state, event)
    }

    // ---------------------------------------------------------------------------------------------
    // Loading and window merging
    // ---------------------------------------------------------------------------------------------

    private fun onLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.Loaded,
    ): ThreadReductionV2 {
        val data = event.data
        val windowMode = data.serverWindows || state.serverWindows
        val posts = if (windowMode) {
            windowPosts(state, data, event.mode)
        } else {
            pagePosts(state, data, event.mode)
        }
        val effects = mutableListOf<ThreadEffectV2>()

        val pendingFloor = state.pendingFocusFloor
        // A scroll is only requested for an actual jump; an appended window must not yank the
        // reader back to the post that was focused before.
        val jumpTargetId = when {
            pendingFloor != null ->
                data.focusPostId ?: posts.firstOrNull { it.floor == pendingFloor }?.id

            event.mode == ThreadPageLoadV2.Jump -> data.focusPostId
            else -> null
        }

        if (pendingFloor != null) {
            if (jumpTargetId != null) {
                effects += ThreadEffectV2.ScrollToPost(jumpTargetId)
            } else if (event.mode == ThreadPageLoadV2.Jump &&
                state.jumpCapability?.accuracy == JumpAccuracy.NEAREST_PAGE
            ) {
                effects += ThreadEffectV2.Notify(
                    "已定位到第 ${data.pageIndex ?: 1} 页，楼层 #$pendingFloor 不在本页",
                )
            } else {
                effects += ThreadEffectV2.Notify("未找到 $pendingFloor 楼")
            }
        }
        val anchor = state.anchorPostId
        val keepAnchor = event.mode == ThreadPageLoadV2.Previous && anchor != null

        val bounds = if (windowMode) windowBounds(state, data, posts) else null
        val next = state.copy(
            header = data.header,
            dialect = data.dialect,
            posts = posts,
            phase = ThreadPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            nextToken = if (windowMode) null else data.nextToken,
            previousToken = if (windowMode) null else data.previousToken,
            totalItems = data.totalItems,
            totalPages = if (windowMode) null else data.totalPages,
            pageIndex = if (windowMode) null else data.pageIndex,
            jumpCapability = data.jumpCapability ?: state.jumpCapability,
            hasNext = bounds?.second ?: data.hasNext,
            hasPrevious = bounds?.first ?: data.hasPrevious,
            loadingPage = null,
            pageErrors = data.pageIndex?.let { index ->
                state.pageErrors.filterNot { it.page == index }
            } ?: state.pageErrors,
            windowError = null,
            firstUnreadPostId = state.firstUnreadPostId ?: data.firstUnreadPostId,
            pendingFocusFloor = if (jumpTargetId != null || event.mode == ThreadPageLoadV2.Jump) {
                null
            } else {
                pendingFloor
            },
            offline = data.cached,
            stream = data.stream.ifEmpty { state.stream },
            highestFloor = maxOf(state.highestFloor, data.highestPostNumber),
            availableReactions = data.availableReactions.ifEmpty { state.availableReactions },
            serverWindows = windowMode,
        )
        return when {
            keepAnchor -> {
                effects += ThreadEffectV2.ScrollToPost(anchor, highlight = false)
                next.withScroll(anchor).reduction(effects)
            }

            jumpTargetId != null -> {
                effects += ThreadEffectV2.ScrollToPost(jumpTargetId)
                next.withScroll(jumpTargetId).reduction(effects)
            }

            else -> next.reduction(effects)
        }
    }

    private fun pagePosts(
        state: ThreadStateV2,
        data: ThreadPageDataV2,
        mode: ThreadPageLoadV2,
    ): List<ThreadPostV2> {
        val merged = when (mode) {
            ThreadPageLoadV2.Previous -> (data.posts + state.posts).distinctBy { it.id }
            ThreadPageLoadV2.Next -> (state.posts + data.posts).distinctBy { it.id }
            ThreadPageLoadV2.Refresh, ThreadPageLoadV2.Jump -> data.posts
        }
        // Page order is not a display contract: Tieba reverse pages arrive in the
        // server's own order, and appending a newer page below an older one makes
        // the floor numbers jump (#37, #36, #97, #96). Sort the merged reply set
        // by floor for the current direction, keeping the original post pinned.
        return orderPagePosts(merged, reverse = state.reverse)
    }

    private fun orderPagePosts(
        posts: List<ThreadPostV2>,
        reverse: Boolean,
    ): List<ThreadPostV2> {
        if (posts.size <= 1) return posts
        val originals = posts.filter { it.kind == PostKindV2.Original }
        val replies = posts.filterNot { it.kind == PostKindV2.Original }
        if (replies.size <= 1) return originals + replies
        val ordered = if (reverse) {
            replies.sortedWith(
                compareByDescending<ThreadPostV2> { it.floor ?: Long.MIN_VALUE }
                    .thenByDescending { it.id },
            )
        } else {
            replies.sortedWith(
                compareBy<ThreadPostV2> { it.floor ?: Long.MAX_VALUE }
                    .thenBy { it.id },
            )
        }
        return originals + ordered
    }

    private fun windowPosts(
        state: ThreadStateV2,
        data: ThreadPageDataV2,
        mode: ThreadPageLoadV2,
    ): List<ThreadPostV2> = when (mode) {
        ThreadPageLoadV2.Previous, ThreadPageLoadV2.Next ->
            ThreadWindowV2.merge(state.posts, data.posts)

        ThreadPageLoadV2.Refresh ->
            ThreadWindowV2.keepOriginal(ThreadWindowV2.merge(emptyList(), data.posts), state.posts)

        ThreadPageLoadV2.Jump -> ThreadWindowV2.keepOriginal(
            ThreadWindowV2.merge(emptyList(), data.posts),
            state.posts,
        )
    }

    /** `hasPrevious` (earlier) to `hasNext` (later) for the merged window. */
    private fun windowBounds(
        state: ThreadStateV2,
        data: ThreadPageDataV2,
        posts: List<ThreadPostV2>,
    ): Pair<Boolean, Boolean> {
        val stream = data.stream.ifEmpty { state.stream }
        val loaded = posts.filter { it.kind != PostKindV2.Original }.map { it.id }.toSet()
        val earliest = posts.filter { it.kind != PostKindV2.Original }
            .mapNotNull { it.floor }.minOrNull()
        val latest = posts.mapNotNull { it.floor }.maxOrNull()
        val highest = maxOf(state.highestFloor, data.highestPostNumber, latest ?: 0L)
        return ThreadWindowV2.hasEarlier(stream, loaded, earliest) to
            ThreadWindowV2.hasLater(stream, loaded, latest, highest)
    }

    private fun onLoadFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.LoadFailed,
    ): ThreadReductionV2 {
        if (event.staleToken && !state.serverWindows &&
            (event.mode == ThreadPageLoadV2.Next || event.mode == ThreadPageLoadV2.Previous)
        ) {
            val reset = state.copy(
                posts = emptyList(),
                phase = ThreadPhaseV2.Loading,
                nextToken = null,
                previousToken = null,
                totalItems = null,
                totalPages = null,
                pageIndex = null,
                hasNext = true,
                hasPrevious = false,
                loadingPage = ThreadPageLoadV2.Refresh,
                pageErrors = emptyList(),
                pendingFocusFloor = null,
                bannerMessage = "分页已过期，正在重新加载",
            )
            return reset.reduction(ThreadEffectV2.LoadPage(reset.request(), ThreadPageLoadV2.Refresh))
        }
        val edgeFailure = state.serverWindows &&
            (event.mode == ThreadPageLoadV2.Next || event.mode == ThreadPageLoadV2.Previous)
        if (edgeFailure) {
            // The loaded header/posts stay; only this edge gains a retry row.
            return state.copy(
                phase = ThreadPhaseV2.Ready,
                loadingPage = null,
                windowError = ThreadWindowErrorV2(
                    earlier = event.mode == ThreadPageLoadV2.Previous,
                    message = event.message,
                ),
            ).reduction()
        }
        val next = when (event.mode) {
            ThreadPageLoadV2.Refresh -> if (state.posts.isEmpty()) {
                state.copy(
                    phase = ThreadPhaseV2.Error,
                    errorMessage = event.message,
                    loadingPage = null,
                    offline = event.offline,
                )
            } else {
                state.copy(
                    phase = ThreadPhaseV2.Ready,
                    bannerMessage = event.message,
                    loadingPage = null,
                    offline = event.offline,
                )
            }

            ThreadPageLoadV2.Next -> state.copy(
                phase = ThreadPhaseV2.Ready,
                loadingPage = null,
                pageErrors = state.pageErrors + ThreadPageErrorV2(
                    (state.pageIndex ?: 1) + 1,
                    event.message,
                ),
            )

            ThreadPageLoadV2.Previous -> state.copy(
                phase = ThreadPhaseV2.Ready,
                loadingPage = null,
                pageErrors = state.pageErrors + ThreadPageErrorV2(
                    ((state.pageIndex ?: 1) - 1).coerceAtLeast(1),
                    event.message,
                ),
            )

            ThreadPageLoadV2.Jump -> state.copy(
                phase = ThreadPhaseV2.Ready,
                loadingPage = null,
                bannerMessage = event.message,
                pendingFocusFloor = null,
            )
        }
        return next.reduction()
    }

    private fun reload(state: ThreadStateV2, mode: ThreadPageLoadV2): ThreadReductionV2 {
        val next = state.copy(
            phase = if (state.posts.isEmpty()) ThreadPhaseV2.Loading else ThreadPhaseV2.Ready,
            loadingPage = mode,
            errorMessage = null,
            bannerMessage = null,
            pageErrors = emptyList(),
            windowError = null,
        )
        return next.reduction(ThreadEffectV2.LoadPage(next.request(), mode))
    }

    private fun loadEdge(state: ThreadStateV2, earlier: Boolean): ThreadReductionV2 {
        if (state.loadingPage != null) return state.reduction()
        if (earlier && !state.hasPrevious) return state.reduction()
        if (!earlier && !state.hasNext) return state.reduction()
        val mode = if (earlier) ThreadPageLoadV2.Previous else ThreadPageLoadV2.Next
        val request = if (state.serverWindows) {
            state.edgeRequest(earlier) ?: return state.reduction()
        } else {
            state.request(token = if (earlier) state.previousToken else state.nextToken)
        }
        if (!state.serverWindows && request.token == null) return state.reduction()
        val next = state.copy(loadingPage = mode, windowError = null)
        return next.reduction(ThreadEffectV2.LoadPage(request, mode))
    }

    private fun retryWindow(state: ThreadStateV2, earlier: Boolean): ThreadReductionV2 {
        if (state.windowError?.earlier != earlier) return state.reduction()
        val request = state.edgeRequest(earlier) ?: return state.reduction()
        val mode = if (earlier) ThreadPageLoadV2.Previous else ThreadPageLoadV2.Next
        val next = state.copy(loadingPage = mode, windowError = null)
        return next.reduction(ThreadEffectV2.LoadPage(request, mode))
    }

    private fun retryPage(state: ThreadStateV2, page: Int): ThreadReductionV2 {
        val failure = state.pageErrors.firstOrNull { it.page == page } ?: return state.reduction()
        val mode = if (page < (state.pageIndex ?: 1)) ThreadPageLoadV2.Previous else ThreadPageLoadV2.Next
        val token = if (mode == ThreadPageLoadV2.Previous) state.previousToken else state.nextToken
        if (!state.serverWindows && token == null) return state.reduction()
        val next = state.copy(
            pageErrors = state.pageErrors - failure,
            loadingPage = mode,
        )
        return next.reduction(ThreadEffectV2.LoadPage(next.request(token = token), mode))
    }

    // ---------------------------------------------------------------------------------------------
    // Jumping
    // ---------------------------------------------------------------------------------------------

    private fun onJumpToFirstUnread(state: ThreadStateV2): ThreadReductionV2 {
        val targetId = state.firstUnreadPostId
            ?: return state.reduction(ThreadEffectV2.Notify("没有未读回复"))
        val post = state.post(targetId)
        if (post != null) {
            return state.withScroll(post.id).reduction(ThreadEffectV2.ScrollToPost(post.id))
        }
        // A window source knows the unread post id but may not have loaded it yet: the id's
        // position in the stream is its post number, so the jump is a real window request.
        val floor = state.stream.indexOf(targetId)
        if (state.serverWindows && floor >= 0) {
            return jumpToFloor(state, (floor + 1).toLong())
        }
        return state.reduction(ThreadEffectV2.Notify("未读楼层还未加载"))
    }

    private fun onOpenJumpDialog(state: ThreadStateV2): ThreadReductionV2 {
        val capability = state.jumpCapability ?: return state.reduction()
        if (!state.dialect.supportsJump || capability.accuracy == JumpAccuracy.UNSUPPORTED) {
            return state.reduction()
        }
        val currentFloor = state.focusPostId?.let { state.post(it)?.floor }
        return state.copy(
            jumpDialogOpen = true,
            jumpInput = currentFloor?.toString().orEmpty(),
            jumpError = null,
        ).reduction()
    }

    private fun onSubmitJump(state: ThreadStateV2): ThreadReductionV2 {
        val capability = state.jumpCapability
        if (!state.dialect.supportsJump || capability == null ||
            capability.accuracy == JumpAccuracy.UNSUPPORTED
        ) {
            return state.copy(jumpError = "该来源不支持跳转").reduction()
        }
        val input = state.jumpInput.trim().removePrefix("#").removePrefix("No.")
        val target = input.toLongOrNull()
            ?: return state.copy(jumpError = "请输入楼层数字").reduction()
        if (target <= 0) return state.copy(jumpError = "楼层必须大于 0").reduction()
        if (capability.target == JumpTarget.POST_NUMBER) {
            val maximum = when {
                state.usesServerWindows -> state.highestFloor.takeIf { it > 0 }
                state.totalItems != null -> state.totalItems + 1
                else -> null
            }
            if (maximum != null && target > maximum) {
                return state.copy(jumpError = "楼层超出范围（共 $maximum 楼）").reduction()
            }
            val post = state.posts.firstOrNull { it.floor == target }
            if (post != null) {
                return state.copy(
                    jumpDialogOpen = false,
                    jumpError = null,
                ).withScroll(post.id).reduction(ThreadEffectV2.ScrollToPost(post.id))
            }
        }
        return jumpTo(state, target, capability.target)
    }

    /** Requests the adapter-resolved page; the reducer focuses what the source actually returned. */
    private fun jumpTo(
        state: ThreadStateV2,
        value: Long,
        target: JumpTarget,
    ): ThreadReductionV2 {
        val next = state.copy(
            jumpDialogOpen = false,
            jumpError = null,
            pendingFocusFloor = value.takeIf { target == JumpTarget.POST_NUMBER },
            loadingPage = ThreadPageLoadV2.Jump,
            windowError = null,
            nextToken = null,
            previousToken = null,
        )
        val request = next.request(
            jump = JumpRequest(target = target, value = value),
        )
        return next.reduction(ThreadEffectV2.LoadPage(request, ThreadPageLoadV2.Jump))
    }

    private fun jumpToFloor(state: ThreadStateV2, floor: Long): ThreadReductionV2 {
        val target = state.jumpCapability?.target ?: JumpTarget.POST_NUMBER
        return jumpTo(state, floor, target)
    }

    // ---------------------------------------------------------------------------------------------
    // Filters and per-post toggles
    // ---------------------------------------------------------------------------------------------

    private fun togglePoOnly(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsPoOnly) return state.reduction()
        val next = state.copy(
            poOnly = !state.poOnly,
            posts = emptyList(),
            phase = ThreadPhaseV2.Loading,
            hasNext = true,
            hasPrevious = false,
            nextToken = null,
            previousToken = null,
            totalItems = null,
            totalPages = null,
            pageIndex = null,
            pendingFocusFloor = null,
            loadingPage = ThreadPageLoadV2.Refresh,
            expandedNested = emptySet(),
            stream = emptyList(),
        )
        return next.reduction(
            ThreadEffectV2.LoadPage(next.request(), ThreadPageLoadV2.Refresh),
        )
    }

    private fun toggleReverse(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsReverse) return state.reduction()
        val next = state.copy(
            reverse = !state.reverse,
            posts = emptyList(),
            phase = ThreadPhaseV2.Loading,
            hasNext = true,
            hasPrevious = false,
            nextToken = null,
            previousToken = null,
            totalItems = null,
            totalPages = null,
            pageIndex = null,
            pendingFocusFloor = null,
            loadingPage = ThreadPageLoadV2.Refresh,
            stream = emptyList(),
        )
        return next.reduction(
            ThreadEffectV2.LoadPage(next.request(), ThreadPageLoadV2.Refresh),
        )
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
