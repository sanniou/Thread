package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.threadFocusEdge
import ai.saniou.coreui.components.patterns.threadFocusMove
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
/**
 * Pure thread reducer: loading, paging, post windows, floor jumps and read marking.
 *
 * The reader had two paging models and now has exactly one entry point per event:
 *
 * - **server windows** ([ThreadState.serverWindows]): the loaded slice comes from
 *   `TopicStreamConnector`, the full id [ThreadState.stream] is kept, and earlier/later loads
 *   name real post ids (or a target floor). Loaded header and posts are never replaced by a
 *   spinner or an error — a failed edge becomes a [ThreadWindowError] beside that edge.
 * - **page slices** (the fallback for sources without a stream connector): bounded
 *   `getTopicCommentsPage` token pages; the reducer appends or replaces the rows it
 *   receives and never slices an unbounded in-memory list.
 *
 * Post actions live in [ThreadReducerPost], composer/draft transitions in
 * [ThreadReducerComposer].
 */
object ThreadReducer {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction {
        ThreadSubscriptionReducer.reduce(state, event)?.let { return it }
        return when (event) {
        is ThreadEvent.Loaded -> onLoaded(state, event)
        is ThreadEvent.ShowBanner -> state.copy(bannerMessage = event.message).reduction()
        ThreadEvent.DismissBookmarkUpdate -> state.copy(bookmarkUpdate = null).reduction()
        ThreadEvent.UpdateBookmarkFloor -> onUpdateBookmarkFloor(state)
        ThreadEvent.BookmarkFloorUpdated -> state.copy(
            bookmarkUpdate = null,
            bookmarkFloor = state.bookmarkUpdate?.newestFloor ?: state.bookmarkFloor,
            bannerMessage = "已更新收藏到最新楼层",
        ).reduction(ThreadEffect.Notify("已更新收藏到最新楼层"))

        is ThreadEvent.BookmarkFloorUpdateFailed -> {
            val message = event.message ?: "更新收藏失败"
            state.copy(bannerMessage = message).reduction(ThreadEffect.Notify(message))
        }
        ThreadEvent.ClaimTopic -> onClaimTopic(state)
        ThreadEvent.ReleaseTopic -> onReleaseTopic(state)
        is ThreadEvent.AssignmentSettled -> onAssignmentSettled(state, event)
        is ThreadEvent.AssignmentFailed -> state.copy(
            bannerMessage = event.message ?: "指派失败",
        ).reduction(ThreadEffect.Notify(event.message ?: "指派失败"))
        ThreadEvent.SaveReadLater -> onSaveReadLater(state)
        is ThreadEvent.LoadFailed -> onLoadFailed(state, event)
        ThreadEvent.Refresh -> reload(state, ThreadPageLoad.Refresh)
        ThreadEvent.Retry -> reload(state.clearErrors(), ThreadPageLoad.Refresh)
        ThreadEvent.LoadNextPage -> loadEdge(state, earlier = false)
        ThreadEvent.LoadPreviousPage -> loadEdge(state, earlier = true)
        is ThreadEvent.RetryPage -> retryPage(state, event.page)
        is ThreadEvent.RetryWindow -> retryWindow(state, event.earlier)
        is ThreadEvent.FocusAdjacentPost -> state.focusAdjacent(event.delta)
        ThreadEvent.FocusFirstPost -> state.focusEdge(last = false)
        ThreadEvent.FocusLastPost -> state.focusEdge(last = true)
        is ThreadEvent.AnchorChanged -> state.copy(
            anchorPostId = event.postId,
            // The jump highlight belongs to the moment of the jump: once the reader scrolls
            // somewhere else it must not reappear when that row is composed again.
            highlightPostId = state.highlightPostId?.takeIf { it == event.postId },
        ).reduction()
        // Floor jumps, filter switches and 楼中楼 live in their own reducers; this one only
        // routes. Each of them is pure and tested without the loading machinery.
        ThreadEvent.JumpToFirstUnread,
        ThreadEvent.OpenJumpDialog,
        is ThreadEvent.JumpInputChanged,
        ThreadEvent.SubmitJump,
        is ThreadEvent.JumpToFloor,
        is ThreadEvent.RevealPost,
        ThreadEvent.DismissJumpDialog -> ThreadReducerJump.reduce(state, event)

        is SetThreadViewFilter,
        ThreadEvent.TogglePoOnly,
        ThreadEvent.ToggleReverse,
        ThreadEvent.ToggleNestedVisible,
        is ThreadEvent.SetVoteOrder -> ThreadReducerFilter.reduce(state, event)

        // 话题级投票（`discourse-topic-voting`）：与问答楼层投票共用 reducer。
        ThreadEvent.VoteTopic,
        is ThreadEvent.TopicVoteSettled,
        is ThreadEvent.TopicVoteFailed,
        ThreadEvent.OpenTopicVoters,
        ThreadEvent.DismissTopicVoters,
        is ThreadEvent.TopicVotersLoaded,
        is ThreadEvent.TopicVotersFailed,
        is ThreadEvent.OpenQaVoters,
        ThreadEvent.DismissQaVoters,
        is ThreadEvent.QaVotersLoaded,
        is ThreadEvent.QaVotersFailed -> ThreadVoteReducer.reduce(state, event)

        is ThreadEvent.ToggleNested,
        is ThreadEvent.LoadNestedReplies,
        is ThreadEvent.NestedRepliesLoaded,
        is ThreadEvent.NestedRepliesFailed,
        is ThreadEvent.CopyNestedReplyText,
        is ThreadEvent.ReportNestedReply,
        is ThreadEvent.ToggleNestedLike,
        is ThreadEvent.NestedLikeFailed,
        is ThreadEvent.ToggleBodyExpanded,
        is ThreadEvent.MarkRead -> ThreadReducerNested.reduce(state, event)

        ThreadEvent.ToggleSourceMode -> state.copy(sourceMode = !state.sourceMode).reduction()

        // 关注级别与标记未读（`TopicTrackingConnector`）。
        ThreadEvent.OpenWatchSheet,
        ThreadEvent.DismissWatchSheet,
        is ThreadEvent.SetWatchLevel,
        is ThreadEvent.WatchLevelSettled,
        is ThreadEvent.WatchLevelFailed,
        ThreadEvent.MarkTopicUnread,
        is ThreadEvent.MarkTopicUnreadSettled,
        is ThreadEvent.MarkTopicUnreadFailed -> ThreadReducerTracking.reduce(state, event)

        // 平铺/树形（嵌套话题插件）与话题内搜索。
        is ThreadEvent.SetViewMode,
        ThreadEvent.LoadMoreNestedRoots,
        ThreadEvent.RetryNestedRoots,
        is ThreadEvent.NestedRootsLoaded,
        is ThreadEvent.NestedRootsFailed,
        is ThreadEvent.ExpandNestedNode,
        is ThreadEvent.CollapseNestedNode,
        is ThreadEvent.LoadMoreNestedChildren,
        is ThreadEvent.RetryNestedChildren,
        is ThreadEvent.NestedChildrenLoaded,
        is ThreadEvent.NestedChildrenFailed,
        is ThreadEvent.OpenNestedContext,
        is ThreadEvent.NestedContextLoaded,
        is ThreadEvent.NestedContextFailed,
        ThreadEvent.DismissNestedContext -> ThreadReducerTree.reduce(state, event)

        is ThreadEvent.TopicSearchChanged,
        ThreadEvent.SubmitTopicSearch,
        ThreadEvent.ClearTopicSearch,
        ThreadEvent.LoadMoreTopicSearchHits,
        is ThreadEvent.TopicSearchLoaded,
        is ThreadEvent.TopicSearchFailed,
        is ThreadEvent.OpenTopicSearchHit -> ThreadReducerTopicSearch.reduce(state, event)
        // Composer and draft transitions.
        ThreadEvent.StartReply,
        is ThreadEvent.ReplyTo,
        is ThreadEvent.Quote,
        ThreadEvent.ExpandComposer,
        ThreadEvent.CollapseComposer,
        ThreadEvent.OpenAttachments,
        ThreadEvent.OpenMedia,
        ThreadEvent.ToggleEmojiPicker,
        ThreadEvent.CancelEdit,
        ThreadEvent.ClearComposerTarget,
        is ThreadEvent.DraftChanged,
        is ThreadEvent.DraftLoaded,
        ThreadEvent.DraftPersisted,
        ThreadEvent.DraftSaveFailed,
        is ThreadEvent.AttachmentPicked,
        is ThreadEvent.AttachmentRemoved,
        is ThreadEvent.AttachmentRetried,
        is ThreadEvent.ComposerWaterChanged,
        is ThreadEvent.ComposerOriginalChanged,
        is ThreadEvent.ComposerAuthorChanged,
        is ThreadEvent.ComposerPollChanged,
        ThreadEvent.ToggleComposerPreview,
        ThreadEvent.ToggleComposerFullscreen,
        ThreadEvent.ComposerWarningConfirmed,
        ThreadEvent.ComposerWarningDismissed,
        is ThreadEvent.ComposerPhrasesLoaded,
        is ThreadEvent.ComposerPhrasesChanged,
        is ThreadEvent.ComposerPeopleQueryChanged,
        is ThreadEvent.ComposerPeopleLoaded,
        is ThreadEvent.ComposerTagQueryChanged,
        is ThreadEvent.ComposerTagSuggestionsLoaded,
        ThreadEvent.SendReply,
        is ThreadEvent.SendSucceeded,
        is ThreadEvent.SendFailed,
        is ThreadEvent.EditSucceeded,
        is ThreadEvent.EditFailed,
        ThreadEvent.DismissComposerError -> ThreadReducerComposer.reduce(state, event)

        // 引用块菜单、引用面板与浏览器出口：纯动作，不依赖分页/编辑器状态。
        is CopyQuoteText,
        is CopyQuoteFloor,
        is CopyPostBody,
        is OpenReference,
        is ReferenceLoaded,
        is ReferenceFailed,
        RetryReference,
        DismissReference,
        CopyReferenceNumber,
        is OpenExternalUrl,
        is ShowNotice -> ThreadQuoteActionReducer.reduce(state, event)

        else -> ThreadReducerPost.reduce(state, event)
    }
    }

    /**
     * 认领话题：只在服务器说这个人可以指派时发请求。
     *
     * The header carries the payload's own `can_assign`; without it the menu entry does not
     * exist, and an event that still arrives is ignored instead of firing a request the
     * plugin would refuse.
     */
    private fun onClaimTopic(state: ThreadState): ThreadReduction {
        val header = state.header ?: return state.reduction()
        val assignment = header.assignment ?: return state.reduction()
        if (!assignment.canAssign || assignment.isAssigned) return state.reduction()
        return state.reduction(ThreadEffect.ClaimTopic(header.topicId))
    }

    private fun onReleaseTopic(state: ThreadState): ThreadReduction {
        val header = state.header ?: return state.reduction()
        val assignment = header.assignment ?: return state.reduction()
        if (!assignment.canAssign || !assignment.isAssigned) return state.reduction()
        return state.reduction(ThreadEffect.ReleaseTopic(header.topicId))
    }

    private fun onAssignmentSettled(
        state: ThreadState,
        event: ThreadEvent.AssignmentSettled,
    ): ThreadReduction {
        val header = state.header ?: return state.reduction()
        val assignment = header.assignment ?: return state.reduction()
        val updated = assignment.copy(
            assignedTo = event.assignedTo,
            assignedToGroup = null,
        )
        return state.copy(header = header.copy(assignment = updated)).reduction(
            ThreadEffect.Notify(if (event.assignedTo != null) "已指派" else "已取消指派"),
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
    private fun onUpdateBookmarkFloor(state: ThreadState): ThreadReduction {
        val offer = state.bookmarkUpdate ?: return state.reduction()
        val newest = state.posts.maxByOrNull { it.floor ?: 0L }
        return state.reduction(
            ThreadEffect.UpdateBookmarkFloor(
                bookmarkId = offer.bookmarkId,
                topicId = state.header?.topicId.orEmpty(),
                sourceId = state.header?.sourceId.orEmpty(),
                floor = offer.newestFloor,
                postId = newest?.id,
            ),
        )
    }

    private fun bookmarkUpdateOffer(
        state: ThreadState,
        newestFloor: Long,
    ): BookmarkUpdateOffer? {
        val id = state.bookmarkId ?: return null
        val stored = state.bookmarkFloor ?: return null
        if (newestFloor <= stored) return null
        return BookmarkUpdateOffer(bookmarkId = id, storedFloor = stored, newestFloor = newestFloor)
    }

    private fun onLoaded(
        state: ThreadState,
        event: ThreadEvent.Loaded,
    ): ThreadReduction {
        val data = event.data
        val windowMode = data.serverWindows || state.serverWindows
        val posts = if (windowMode) {
            windowPosts(state, data, event.mode)
        } else {
            pagePosts(state, data, event.mode)
        }
        val effects = mutableListOf<ThreadEffect>()

        val pendingFloor = state.pendingFocusFloor
        // A scroll is only requested for an actual jump; an appended window must not yank the
        // reader back to the post that was focused before.
        val jumpTargetId = when {
            pendingFloor != null ->
                data.focusPostId ?: posts.firstOrNull { it.floor == pendingFloor }?.id

            event.mode == ThreadPageLoad.Jump -> data.focusPostId
            else -> null
        }
        // A page jump has no target floor/post: the whole page is the destination. Without
        // a scroll request the list kept its old index (often the bottom) after the rows were
        // replaced, so “跳到第 3 页” looked like a no-op. Land on the page's first reply.
        val pageLandingId = if (
            event.mode == ThreadPageLoad.Jump && pendingFloor == null && jumpTargetId == null
        ) {
            (posts.firstOrNull { it.kind != PostKind.Original } ?: posts.firstOrNull())?.id
        } else {
            null
        }

        if (pendingFloor != null) {
            if (jumpTargetId != null) {
                effects += ThreadEffect.ScrollToPost(jumpTargetId)
            } else if (event.mode == ThreadPageLoad.Jump &&
                state.jumpCapability?.accuracy == JumpAccuracy.NEAREST_PAGE
            ) {
                effects += ThreadEffect.Notify(
                    "已定位到第 ${data.pageIndex ?: 1} 页，楼层 #$pendingFloor 不在本页",
                )
            } else {
                effects += ThreadEffect.Notify("未找到 $pendingFloor 楼")
            }
        }
        val anchor = state.anchorPostId
        val keepAnchor = event.mode == ThreadPageLoad.Previous && anchor != null

        val bounds = if (windowMode) windowBounds(state, data, posts) else null
        // A next page that added nothing is the end of the list, whatever the adapter's
        // count arithmetic still claims. Without this the footer would ask for the next page
        // forever (a real NMB thread with a stale replyCount did exactly that).
        val appendedNothing = event.mode == ThreadPageLoad.Next &&
            !windowMode &&
            event.data.posts.none { incoming -> state.posts.none { it.id == incoming.id } }
        val next = state.copy(
            header = data.header,
            dialect = data.dialect,
            posts = posts,
            phase = ThreadPhase.Ready,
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
            pendingFocusFloor = if (jumpTargetId != null || event.mode == ThreadPageLoad.Jump) {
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
            blockedCount = if (event.mode == ThreadPageLoad.Refresh ||
                event.mode == ThreadPageLoad.Jump
            ) {
                data.blockedCount
            } else {
                state.blockedCount + data.blockedCount
            },
        )
        return when {
            keepAnchor -> {
                effects += ThreadEffect.ScrollToPost(anchor, highlight = false)
                next.withScroll(anchor).reduction(effects)
            }

            jumpTargetId != null -> {
                effects += ThreadEffect.ScrollToPost(jumpTargetId)
                next.withScroll(jumpTargetId).reduction(effects)
            }

            pageLandingId != null -> {
                effects += ThreadEffect.ScrollToPost(pageLandingId, highlight = false)
                next.withScroll(pageLandingId, highlight = false).reduction(effects)
            }

            else -> next.reduction(effects)
        }
    }

    private fun pagePosts(
        state: ThreadState,
        data: ThreadPageData,
        mode: ThreadPageLoad,
    ): List<ThreadPost> {
        val merged = when (mode) {
            ThreadPageLoad.Previous -> (data.posts + state.posts).distinctBy { it.id }
            ThreadPageLoad.Next -> (state.posts + data.posts).distinctBy { it.id }
            ThreadPageLoad.Refresh, ThreadPageLoad.Jump -> data.posts
        }
        // Page order is not a display contract: Tieba reverse pages arrive in the
        // server's own order, and appending a newer page below an older one makes
        // the floor numbers jump (#37, #36, #97, #96). Sort the merged reply set
        // by floor for the current direction, keeping the original post pinned.
        return orderPagePosts(merged, reverse = state.reverse)
    }

    private fun orderPagePosts(
        posts: List<ThreadPost>,
        reverse: Boolean,
    ): List<ThreadPost> {
        if (posts.size <= 1) return posts
        val originals = posts.filter { it.kind == PostKind.Original }
        val replies = posts.filterNot { it.kind == PostKind.Original }
        if (replies.size <= 1) return originals + replies
        val ordered = if (reverse) {
            replies.sortedWith(
                compareByDescending<ThreadPost> { it.floor?.takeIf { floor -> floor > 0 } ?: Long.MIN_VALUE }
                    .thenByDescending { it.id },
            )
        } else {
            replies.sortedWith(
                compareBy<ThreadPost> { it.floor?.takeIf { floor -> floor > 0 } ?: Long.MAX_VALUE }
                    .thenBy { it.id },
            )
        }
        return originals + ordered
    }

    private fun windowPosts(
        state: ThreadState,
        data: ThreadPageData,
        mode: ThreadPageLoad,
    ): List<ThreadPost> = when (mode) {
        ThreadPageLoad.Previous, ThreadPageLoad.Next ->
            ThreadWindow.merge(state.posts, data.posts)

        ThreadPageLoad.Refresh ->
            ThreadWindow.keepOriginal(ThreadWindow.merge(emptyList(), data.posts), state.posts)

        ThreadPageLoad.Jump -> ThreadWindow.keepOriginal(
            ThreadWindow.merge(emptyList(), data.posts),
            state.posts,
        )
    }

    /** `hasPrevious` (earlier) to `hasNext` (later) for the merged window. */
    private fun windowBounds(
        state: ThreadState,
        data: ThreadPageData,
        posts: List<ThreadPost>,
    ): Pair<Boolean, Boolean> {
        val stream = data.stream.ifEmpty { state.stream }
        val loaded = posts.filter { it.kind != PostKind.Original }.map { it.id }.toSet()
        val earliest = posts.filter { it.kind != PostKind.Original }
            .mapNotNull { it.floor }.minOrNull()
        val latest = posts.mapNotNull { it.floor }.maxOrNull()
        val highest = maxOf(state.highestFloor, data.highestPostNumber, latest ?: 0L)
        return ThreadWindow.hasEarlier(stream, loaded, earliest) to
            ThreadWindow.hasLater(stream, loaded, latest, highest)
    }

    private fun onLoadFailed(
        state: ThreadState,
        event: ThreadEvent.LoadFailed,
    ): ThreadReduction {
        if (event.staleToken && !state.serverWindows &&
            (event.mode == ThreadPageLoad.Next || event.mode == ThreadPageLoad.Previous)
        ) {
            val reset = state.copy(
                posts = emptyList(),
                phase = ThreadPhase.Loading,
                nextToken = null,
                previousToken = null,
                totalItems = null,
                totalPages = null,
                pageIndex = null,
                hasNext = true,
                hasPrevious = false,
                loadingPage = ThreadPageLoad.Refresh,
                pageErrors = emptyList(),
                pendingFocusFloor = null,
                bannerMessage = "分页已过期，正在重新加载",
            )
            return reset.reduction(ThreadEffect.LoadPage(reset.request(), ThreadPageLoad.Refresh))
        }
        val edgeFailure = state.serverWindows &&
            (event.mode == ThreadPageLoad.Next || event.mode == ThreadPageLoad.Previous)
        if (edgeFailure) {
            // The loaded header/posts stay; only this edge gains a retry row.
            return state.copy(
                phase = ThreadPhase.Ready,
                loadingPage = null,
                windowError = ThreadWindowError(
                    earlier = event.mode == ThreadPageLoad.Previous,
                    message = event.message,
                ),
            ).reduction()
        }
        val next = when (event.mode) {
            ThreadPageLoad.Refresh -> if (state.posts.isEmpty()) {
                state.copy(
                    phase = ThreadPhase.Error,
                    errorMessage = event.message,
                    loadingPage = null,
                    offline = event.offline,
                )
            } else {
                state.copy(
                    phase = ThreadPhase.Ready,
                    bannerMessage = event.message,
                    loadingPage = null,
                    offline = event.offline,
                )
            }

            ThreadPageLoad.Next -> state.copy(
                phase = ThreadPhase.Ready,
                loadingPage = null,
                pageErrors = state.pageErrors + ThreadPageError(
                    (state.pageIndex ?: 1) + 1,
                    event.message,
                ),
            )

            ThreadPageLoad.Previous -> state.copy(
                phase = ThreadPhase.Ready,
                loadingPage = null,
                pageErrors = state.pageErrors + ThreadPageError(
                    ((state.pageIndex ?: 1) - 1).coerceAtLeast(1),
                    event.message,
                ),
            )

            ThreadPageLoad.Jump -> state.copy(
                phase = ThreadPhase.Ready,
                loadingPage = null,
                bannerMessage = event.message,
                pendingFocusFloor = null,
            )
        }
        return next.reduction()
    }

    private fun reload(state: ThreadState, mode: ThreadPageLoad): ThreadReduction {
        val next = state.copy(
            phase = if (state.posts.isEmpty()) ThreadPhase.Loading else ThreadPhase.Ready,
            loadingPage = mode,
            errorMessage = null,
            bannerMessage = null,
            pageErrors = emptyList(),
            windowError = null,
        )
        return next.reduction(ThreadEffect.LoadPage(next.request(), mode))
    }

    private fun loadEdge(state: ThreadState, earlier: Boolean): ThreadReduction {
        if (state.loadingPage != null) return state.reduction()
        if (earlier && !state.hasPrevious) return state.reduction()
        if (!earlier && !state.hasNext) return state.reduction()
        val mode = if (earlier) ThreadPageLoad.Previous else ThreadPageLoad.Next
        val request = if (state.serverWindows) {
            state.edgeRequest(earlier) ?: return state.reduction()
        } else {
            state.request(token = if (earlier) state.previousToken else state.nextToken)
        }
        if (!state.serverWindows && request.token == null) return state.reduction()
        val next = state.copy(loadingPage = mode, windowError = null)
        return next.reduction(ThreadEffect.LoadPage(request, mode))
    }

    private fun retryWindow(state: ThreadState, earlier: Boolean): ThreadReduction {
        if (state.windowError?.earlier != earlier) return state.reduction()
        val request = state.edgeRequest(earlier) ?: return state.reduction()
        val mode = if (earlier) ThreadPageLoad.Previous else ThreadPageLoad.Next
        val next = state.copy(loadingPage = mode, windowError = null)
        return next.reduction(ThreadEffect.LoadPage(request, mode))
    }

    private fun retryPage(state: ThreadState, page: Int): ThreadReduction {
        val failure = state.pageErrors.firstOrNull { it.page == page } ?: return state.reduction()
        val mode = if (page < (state.pageIndex ?: 1)) ThreadPageLoad.Previous else ThreadPageLoad.Next
        val token = if (mode == ThreadPageLoad.Previous) state.previousToken else state.nextToken
        if (!state.serverWindows && token == null) return state.reduction()
        val next = state.copy(
            pageErrors = state.pageErrors - failure,
            loadingPage = mode,
        )
        return next.reduction(ThreadEffect.LoadPage(next.request(token = token), mode))
    }

    // ---------------------------------------------------------------------------------------------
    // Jumping

    /**
     * The roving floor cursor. `focusPostId` is the same field a floor jump sets, so
     * J/K, a bookmark jump and the floor rail all point at one row instead of three
     * competing "current" markers.
     */
    private fun ThreadState.focusAdjacent(delta: Int): ThreadReduction {
        if (posts.isEmpty()) return reduction()
        val current = focusPostId ?: anchorPostId ?: posts.first().id
        val id = threadFocusMove(posts.map { it.id }, current, delta) ?: return reduction()
        return withScroll(id).reduction()
    }

    private fun ThreadState.focusEdge(last: Boolean): ThreadReduction {
        val id = threadFocusEdge(posts.map { it.id }, last) ?: return reduction()
        return withScroll(id).reduction()
    }
    private fun onSaveReadLater(state: ThreadState): ThreadReduction {
        val header = state.header ?: return state.reduction()
        val original = state.posts.firstOrNull { it.kind == PostKind.Original }
        val title = header.title.takeIf { it.isNotBlank() }
            ?: original?.body?.lineSequence()?.joinToString(" ")?.take(80)?.takeIf { it.isNotBlank() }
        if (title.isNullOrBlank() || header.topicId.isBlank()) {
            return state.reduction(ThreadEffect.Notify("该主题没有可保存的标题"))
        }
        val excerpt = original?.body
            ?.lineSequence()?.joinToString(" ")?.take(120)?.takeIf { it.isNotBlank() }
        return state.reduction(
            ThreadEffect.SaveReadLater(
                sourceId = header.sourceId,
                topicId = header.topicId,
                title = title,
                excerpt = excerpt,
                url = header.link.takeIf { it.isNotBlank() },
            ),
        )
    }

}
