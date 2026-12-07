package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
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
        is ThreadEventV2.ShowBanner -> state.copy(bannerMessage = event.message).reduction()
        ThreadEventV2.DismissBookmarkUpdate -> state.copy(bookmarkUpdate = null).reduction()
        ThreadEventV2.UpdateBookmarkFloor -> onUpdateBookmarkFloor(state)
        ThreadEventV2.BookmarkFloorUpdated -> state.copy(
            bookmarkUpdate = null,
            bookmarkFloor = state.bookmarkUpdate?.newestFloor ?: state.bookmarkFloor,
            bannerMessage = "已更新收藏到最新楼层",
        ).reduction(ThreadEffectV2.Notify("已更新收藏到最新楼层"))

        is ThreadEventV2.BookmarkFloorUpdateFailed -> {
            val message = event.message ?: "更新收藏失败"
            state.copy(bannerMessage = message).reduction(ThreadEffectV2.Notify(message))
        }
        ThreadEventV2.ClaimTopic -> onClaimTopic(state)
        ThreadEventV2.ReleaseTopic -> onReleaseTopic(state)
        is ThreadEventV2.AssignmentSettled -> onAssignmentSettled(state, event)
        is ThreadEventV2.AssignmentFailed -> state.copy(
            bannerMessage = event.message ?: "指派失败",
        ).reduction(ThreadEffectV2.Notify(event.message ?: "指派失败"))
        is ThreadEventV2.LoadFailed -> onLoadFailed(state, event)
        ThreadEventV2.Refresh -> reload(state, ThreadPageLoadV2.Refresh)
        ThreadEventV2.Retry -> reload(state.clearErrors(), ThreadPageLoadV2.Refresh)
        ThreadEventV2.LoadNextPage -> loadEdge(state, earlier = false)
        ThreadEventV2.LoadPreviousPage -> loadEdge(state, earlier = true)
        is ThreadEventV2.RetryPage -> retryPage(state, event.page)
        is ThreadEventV2.RetryWindow -> retryWindow(state, event.earlier)
        is ThreadEventV2.FocusAdjacentPost -> state.focusAdjacent(event.delta)
        ThreadEventV2.FocusFirstPost -> state.focusEdge(last = false)
        ThreadEventV2.FocusLastPost -> state.focusEdge(last = true)
        is ThreadEventV2.AnchorChanged -> state.copy(
            anchorPostId = event.postId,
            // The jump highlight belongs to the moment of the jump: once the reader scrolls
            // somewhere else it must not reappear when that row is composed again.
            highlightPostId = state.highlightPostId?.takeIf { it == event.postId },
        ).reduction()
        // Floor jumps, filter switches and 楼中楼 live in their own reducers; this one only
        // routes. Each of them is pure and tested without the loading machinery.
        ThreadEventV2.JumpToFirstUnread,
        ThreadEventV2.OpenJumpDialog,
        is ThreadEventV2.JumpInputChanged,
        ThreadEventV2.SubmitJump,
        is ThreadEventV2.JumpToFloor,
        ThreadEventV2.DismissJumpDialog -> ThreadReducerJumpV2.reduce(state, event)

        is SetThreadViewFilter,
        ThreadEventV2.TogglePoOnly,
        ThreadEventV2.ToggleReverse,
        ThreadEventV2.ToggleNestedVisible,
        is ThreadEventV2.SetVoteOrder -> ThreadReducerFilterV2.reduce(state, event)

        // 话题级投票（`discourse-topic-voting`）：与问答楼层投票共用 reducer。
        ThreadEventV2.VoteTopic,
        is ThreadEventV2.TopicVoteSettled,
        is ThreadEventV2.TopicVoteFailed,
        ThreadEventV2.OpenTopicVoters,
        ThreadEventV2.DismissTopicVoters,
        is ThreadEventV2.TopicVotersLoaded,
        is ThreadEventV2.TopicVotersFailed,
        is ThreadEventV2.OpenQaVoters,
        ThreadEventV2.DismissQaVoters,
        is ThreadEventV2.QaVotersLoaded,
        is ThreadEventV2.QaVotersFailed -> ThreadVoteReducerV2.reduce(state, event)

        is ThreadEventV2.ToggleNested,
        is ThreadEventV2.LoadNestedReplies,
        is ThreadEventV2.NestedRepliesLoaded,
        is ThreadEventV2.NestedRepliesFailed,
        is ThreadEventV2.CopyNestedReplyText,
        is ThreadEventV2.ToggleBodyExpanded,
        is ThreadEventV2.MarkRead -> ThreadReducerNestedV2.reduce(state, event)

        ThreadEventV2.ToggleSourceMode -> state.copy(sourceMode = !state.sourceMode).reduction()

        // 关注级别与标记未读（`TopicTrackingConnector`）。
        ThreadEventV2.OpenWatchSheet,
        ThreadEventV2.DismissWatchSheet,
        is ThreadEventV2.SetWatchLevel,
        is ThreadEventV2.WatchLevelSettled,
        is ThreadEventV2.WatchLevelFailed,
        ThreadEventV2.MarkTopicUnread,
        is ThreadEventV2.MarkTopicUnreadSettled,
        is ThreadEventV2.MarkTopicUnreadFailed -> ThreadReducerTrackingV2.reduce(state, event)

        // 平铺/树形（嵌套话题插件）与话题内搜索。
        is ThreadEventV2.SetViewMode,
        ThreadEventV2.LoadMoreNestedRoots,
        ThreadEventV2.RetryNestedRoots,
        is ThreadEventV2.NestedRootsLoaded,
        is ThreadEventV2.NestedRootsFailed,
        is ThreadEventV2.ExpandNestedNode,
        is ThreadEventV2.CollapseNestedNode,
        is ThreadEventV2.LoadMoreNestedChildren,
        is ThreadEventV2.RetryNestedChildren,
        is ThreadEventV2.NestedChildrenLoaded,
        is ThreadEventV2.NestedChildrenFailed,
        is ThreadEventV2.OpenNestedContext,
        is ThreadEventV2.NestedContextLoaded,
        is ThreadEventV2.NestedContextFailed,
        ThreadEventV2.DismissNestedContext -> ThreadReducerTreeV2.reduce(state, event)

        is ThreadEventV2.TopicSearchChanged,
        ThreadEventV2.SubmitTopicSearch,
        ThreadEventV2.ClearTopicSearch,
        ThreadEventV2.LoadMoreTopicSearchHits,
        is ThreadEventV2.TopicSearchLoaded,
        is ThreadEventV2.TopicSearchFailed,
        is ThreadEventV2.OpenTopicSearchHit -> ThreadReducerTopicSearchV2.reduce(state, event)
        // Composer and draft transitions.
        ThreadEventV2.StartReply,
        is ThreadEventV2.ReplyTo,
        is ThreadEventV2.Quote,
        ThreadEventV2.ExpandComposer,
        ThreadEventV2.CollapseComposer,
        ThreadEventV2.OpenAttachments,
        ThreadEventV2.OpenMedia,
        ThreadEventV2.ToggleEmojiPicker,
        ThreadEventV2.CancelEdit,
        ThreadEventV2.ClearComposerTarget,
        is ThreadEventV2.DraftChanged,
        is ThreadEventV2.DraftLoaded,
        ThreadEventV2.DraftPersisted,
        ThreadEventV2.DraftSaveFailed,
        is ThreadEventV2.AttachmentPicked,
        is ThreadEventV2.AttachmentRemoved,
        is ThreadEventV2.AttachmentRetried,
        is ThreadEventV2.ComposerWaterChanged,
        is ThreadEventV2.ComposerAuthorChanged,
        is ThreadEventV2.ComposerPollChanged,
        ThreadEventV2.ToggleComposerPreview,
        ThreadEventV2.ToggleComposerFullscreen,
        ThreadEventV2.ComposerWarningConfirmed,
        ThreadEventV2.ComposerWarningDismissed,
        is ThreadEventV2.ComposerPhrasesLoaded,
        is ThreadEventV2.ComposerPhrasesChanged,
        is ThreadEventV2.ComposerPeopleQueryChanged,
        is ThreadEventV2.ComposerPeopleLoaded,
        is ThreadEventV2.ComposerTagQueryChanged,
        is ThreadEventV2.ComposerTagSuggestionsLoaded,
        ThreadEventV2.SendReply,
        is ThreadEventV2.SendSucceeded,
        is ThreadEventV2.SendFailed,
        is ThreadEventV2.EditSucceeded,
        is ThreadEventV2.EditFailed,
        ThreadEventV2.DismissComposerError -> ThreadReducerComposerV2.reduce(state, event)

        // 引用块菜单与浏览器出口：纯动作，不依赖分页/编辑器状态。
        is CopyQuoteText,
        is CopyQuoteFloor,
        is OpenExternalUrl,
        is ShowNotice -> ThreadQuoteActionReducerV2.reduce(state, event)

        else -> ThreadReducerPostV2.reduce(state, event)
    }

    /**
     * 认领话题：只在服务器说这个人可以指派时发请求。
     *
     * The header carries the payload's own `can_assign`; without it the menu entry does not
     * exist, and an event that still arrives is ignored instead of firing a request the
     * plugin would refuse.
     */
    private fun onClaimTopic(state: ThreadStateV2): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        val assignment = header.assignment ?: return state.reduction()
        if (!assignment.canAssign || assignment.isAssigned) return state.reduction()
        return state.reduction(ThreadEffectV2.ClaimTopic(header.topicId))
    }

    private fun onReleaseTopic(state: ThreadStateV2): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        val assignment = header.assignment ?: return state.reduction()
        if (!assignment.canAssign || !assignment.isAssigned) return state.reduction()
        return state.reduction(ThreadEffectV2.ReleaseTopic(header.topicId))
    }

    private fun onAssignmentSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.AssignmentSettled,
    ): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        val assignment = header.assignment ?: return state.reduction()
        val updated = assignment.copy(
            assignedTo = event.assignedTo,
            assignedToGroup = null,
        )
        return state.copy(header = header.copy(assignment = updated)).reduction(
            ThreadEffectV2.Notify(if (event.assignedTo != null) "已指派" else "已取消指派"),
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Loading and window merging
    // ---------------------------------------------------------------------------------------------

    /**
     * Builds the 更新收藏 offer, or keeps null.
     *
     * The offer is only made when the bookmark stores a floor and the reader has
     * actually loaded a higher one; an unknown newest floor (0) never offers.
     */
    /**
     * 更新收藏: writes the newest loaded floor into the bookmark.
     *
     * The post id is the last loaded post's id so the bookmark still opens at a
     * concrete post even when the floor number alone is not addressable.
     */
    private fun onUpdateBookmarkFloor(state: ThreadStateV2): ThreadReductionV2 {
        val offer = state.bookmarkUpdate ?: return state.reduction()
        val newest = state.posts.maxByOrNull { it.floor ?: 0L }
        return state.reduction(
            ThreadEffectV2.UpdateBookmarkFloor(
                bookmarkId = offer.bookmarkId,
                topicId = state.header?.topicId.orEmpty(),
                sourceId = state.header?.sourceId.orEmpty(),
                floor = offer.newestFloor,
                postId = newest?.id,
            ),
        )
    }

    private fun bookmarkUpdateOffer(
        state: ThreadStateV2,
        newestFloor: Long,
    ): BookmarkUpdateOfferV2? {
        val id = state.bookmarkId ?: return null
        val stored = state.bookmarkFloor ?: return null
        if (newestFloor <= stored) return null
        return BookmarkUpdateOfferV2(bookmarkId = id, storedFloor = stored, newestFloor = newestFloor)
    }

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
        // A next page that added nothing is the end of the list, whatever the adapter's
        // count arithmetic still claims. Without this the footer would ask for the next page
        // forever (a real NMB thread with a stale replyCount did exactly that).
        val appendedNothing = event.mode == ThreadPageLoadV2.Next &&
            !windowMode &&
            event.data.posts.none { incoming -> state.posts.none { it.id == incoming.id } }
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
            hasNext = when {
                appendedNothing -> false
                else -> bounds?.second ?: data.hasNext
            },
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
            // 更新收藏: offer only when the stored floor is provably behind the newest
            // loaded floor of the same thread; the newest floor comes from real posts.
            bookmarkUpdate = bookmarkUpdateOffer(
                state = state,
                newestFloor = maxOf(state.highestFloor, data.highestPostNumber),
            ),
            availableReactions = data.availableReactions.ifEmpty { state.availableReactions },
            // 相关话题 are topic-level facts: an appended floor window cannot carry them, so
            // keep the list the topic read returned instead of clearing it per page.
            suggestedTopics = data.suggestedTopics.ifEmpty { state.suggestedTopics },
            serverWindows = windowMode,
            // A posts-only window cannot report `is_post_voting`; keep what the topic-level
            // window already told us instead of turning the 排序 control off on every jump.
            isQa = data.isQa || state.isQa,
            // Hidden replies accumulate across appended pages: a floor gap the reader
            // created stays explained while they keep reading.
            blockedCount = if (event.mode == ThreadPageLoadV2.Refresh ||
                event.mode == ThreadPageLoadV2.Jump
            ) {
                data.blockedCount
            } else {
                state.blockedCount + data.blockedCount
            },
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
                compareByDescending<ThreadPostV2> { it.floor?.takeIf { floor -> floor > 0 } ?: Long.MIN_VALUE }
                    .thenByDescending { it.id },
            )
        } else {
            replies.sortedWith(
                compareBy<ThreadPostV2> { it.floor?.takeIf { floor -> floor > 0 } ?: Long.MAX_VALUE }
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

    /**
     * The roving floor cursor. `focusPostId` is the same field a floor jump sets, so
     * J/K, a bookmark jump and the floor rail all point at one row instead of three
     * competing "current" markers.
     */
    private fun ThreadStateV2.focusAdjacent(delta: Int): ThreadReductionV2 {
        if (posts.isEmpty()) return reduction()
        val current = focusPostId ?: anchorPostId ?: posts.first().id
        val id = threadFocusMoveV2(posts.map { it.id }, current, delta) ?: return reduction()
        return withScroll(id).reduction()
    }

    private fun ThreadStateV2.focusEdge(last: Boolean): ThreadReductionV2 {
        val id = threadFocusEdgeV2(posts.map { it.id }, last) ?: return reduction()
        return withScroll(id).reduction()
    }
}
