package ai.saniou.thread.v2.thread

/**
 * Pure thread reducer. Paging, first-unread, optimistic actions and composer
 * state are all here; the page and the store never mutate state directly.
 */
object ThreadReducerV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is ThreadEventV2.Loaded -> onLoaded(state, event)
        is ThreadEventV2.LoadFailed -> onLoadFailed(state, event)
        ThreadEventV2.Refresh -> reload(state, ThreadPageLoadV2.Refresh)
        ThreadEventV2.Retry -> reload(state.clearErrors(), ThreadPageLoadV2.Refresh)
        ThreadEventV2.LoadNextPage -> loadNext(state)
        ThreadEventV2.LoadPreviousPage -> loadPrevious(state)
        is ThreadEventV2.RetryPage -> retryPage(state, event.page)
        is ThreadEventV2.AnchorChanged -> state.copy(anchorPostId = event.postId).reduction()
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
        is ThreadEventV2.ToggleBodyExpanded -> toggleBody(state, event.postId)
        is ThreadEventV2.ToggleLike -> toggleLike(state, event.postId)
        is ThreadEventV2.LikeSettled -> onLikeSettled(state, event)
        is ThreadEventV2.LikeFailed -> onLikeFailed(state, event)
        is ThreadEventV2.ToggleSaved -> toggleSaved(state, event.postId)
        is ThreadEventV2.SaveFailed -> onSaveFailed(state, event)
        is ThreadEventV2.OpenMenu -> state.copy(menuPostId = event.postId).reduction()
        ThreadEventV2.DismissMenu -> state.copy(menuPostId = null).reduction()
        ThreadEventV2.ShareThread -> state.reduction(
            ThreadEffectV2.ShareThread(
                title = state.header?.title.orEmpty().ifBlank { "帖子" },
                link = state.header?.link.orEmpty(),
            ),
        )
        is ThreadEventV2.CopyPostLink -> onCopyPostLink(state, event.postId)
        is ThreadEventV2.SharePost -> onSharePost(state, event.postId)
        is ThreadEventV2.ReportPost -> onReportPost(state, event.postId)
        is ThreadEventV2.BlockAuthor -> onBlockAuthor(state, event.postId)
        is ThreadEventV2.EditPost -> onEditPost(state, event.postId)
        is ThreadEventV2.RequestDeletePost -> onRequestDelete(state, event.postId)
        is ThreadEventV2.ConfirmDeletePost -> onConfirmDelete(state, event.postId)
        ThreadEventV2.DismissDelete -> state.copy(deleteTargetPostId = null).reduction()
        is ThreadEventV2.DeleteSettled -> onDeleteSettled(state, event)
        ThreadEventV2.StartReply -> startReply(state)
        is ThreadEventV2.ReplyTo -> replyTo(state, event.postId)
        is ThreadEventV2.Quote -> quote(state, event.postId)
        ThreadEventV2.ExpandComposer -> state.copy(
            composer = state.composer.copy(expanded = true),
        ).reduction()
        ThreadEventV2.CollapseComposer -> state.copy(
            composer = state.composer.copy(expanded = false),
        ).reduction()
        ThreadEventV2.OpenAttachments -> onOpenAttachments(state)
        is ThreadEventV2.AttachmentPicked -> state.copy(
            composer = state.composer.copy(attachment = event.attachment, error = null),
        ).reduction()
        ThreadEventV2.AttachmentRemoved -> state.copy(
            composer = state.composer.copy(attachment = null),
        ).reduction()
        ThreadEventV2.OpenEmoji -> state.reduction(ThreadEffectV2.OpenEmoji)
        ThreadEventV2.ClearComposerTarget -> state.copy(
            composer = state.composer.copy(
                replyToPostId = null,
                replyToName = null,
                quotePostId = null,
                quoteLabel = null,
            ),
        ).reduction()
        is ThreadEventV2.DraftChanged -> onDraftChanged(state, event.text)
        is ThreadEventV2.DraftLoaded -> onDraftLoaded(state, event)
        ThreadEventV2.DraftPersisted -> state.copy(
            composer = state.composer.copy(draftStatus = DraftStatusV2.Saved),
        ).reduction()
        ThreadEventV2.DraftSaveFailed -> state.copy(
            composer = state.composer.copy(draftStatus = DraftStatusV2.Failed),
        ).reduction()
        ThreadEventV2.SendReply -> onSend(state)
        is ThreadEventV2.SendSucceeded -> onSendSucceeded(state, event.post)
        is ThreadEventV2.SendFailed -> state.copy(
            composer = state.composer.copy(sending = false, error = event.message),
        ).reduction()
        ThreadEventV2.DismissComposerError -> state.copy(
            composer = state.composer.copy(error = null),
        ).reduction()
        is ThreadEventV2.MarkRead -> onMarkRead(state, event.postIds)
    }

    private fun onLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.Loaded,
    ): ThreadReductionV2 {
        val data = event.data
        val incoming = data.posts
        val posts = when (event.mode) {
            ThreadPageLoadV2.Previous -> (incoming + state.posts).distinctBy { it.id }
            ThreadPageLoadV2.Next -> (state.posts + incoming).distinctBy { it.id }
            ThreadPageLoadV2.Refresh, ThreadPageLoadV2.Jump -> incoming
        }
        val pendingFloor = state.pendingFocusFloor
        val jumpTarget = pendingFloor?.let { floor -> posts.firstOrNull { it.floor == floor } }
        val effects = mutableListOf<ThreadEffectV2>()
        if (jumpTarget != null) {
            effects += ThreadEffectV2.ScrollToPost(jumpTarget.id)
        } else if (pendingFloor != null) {
            effects += ThreadEffectV2.Notify("未找到 $pendingFloor 楼")
        }
        val anchor = state.anchorPostId
        if (event.mode == ThreadPageLoadV2.Previous && anchor != null) {
            effects += ThreadEffectV2.ScrollToPost(anchor, highlight = false)
        }

        val next = state.copy(
            header = data.header,
            dialect = data.dialect,
            posts = posts,
            phase = ThreadPhaseV2.Ready,
            errorMessage = null,
            bannerMessage = null,
            page = data.page,
            totalPages = data.totalPages,
            nextCursor = data.nextCursor,
            previousCursor = data.previousCursor,
            hasNext = data.hasNext,
            hasPrevious = data.hasPrevious,
            loadingPage = null,
            pageErrors = state.pageErrors.filterNot { it.page == data.page },
            firstUnreadPostId = state.firstUnreadPostId ?: data.firstUnreadPostId,
            focusPostId = jumpTarget?.id ?: state.focusPostId,
            highlightPostId = jumpTarget?.id ?: state.highlightPostId,
            pendingFocusFloor = if (jumpTarget != null) null else pendingFloor,
            offline = data.cached,
        )
        return next.reduction(effects)
    }

    private fun onLoadFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.LoadFailed,
    ): ThreadReductionV2 {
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
                pageErrors = state.pageErrors + ThreadPageErrorV2(state.page + 1, event.message),
            )

            ThreadPageLoadV2.Previous -> state.copy(
                phase = ThreadPhaseV2.Ready,
                loadingPage = null,
                pageErrors = state.pageErrors + ThreadPageErrorV2(
                    (state.page - 1).coerceAtLeast(1),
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
        )
        return next.reduction(ThreadEffectV2.LoadPage(next.request(1), mode))
    }

    private fun loadNext(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.hasNext || state.loadingPage != null) return state.reduction()
        val next = state.copy(loadingPage = ThreadPageLoadV2.Next)
        return next.reduction(
            ThreadEffectV2.LoadPage(
                next.request(state.page + 1, cursor = state.nextCursor),
                ThreadPageLoadV2.Next,
            ),
        )
    }

    private fun loadPrevious(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.hasPrevious || state.loadingPage != null) return state.reduction()
        val next = state.copy(loadingPage = ThreadPageLoadV2.Previous)
        return next.reduction(
            ThreadEffectV2.LoadPage(
                next.request((state.page - 1).coerceAtLeast(1), cursor = state.previousCursor),
                ThreadPageLoadV2.Previous,
            ),
        )
    }

    private fun retryPage(state: ThreadStateV2, page: Int): ThreadReductionV2 {
        val failure = state.pageErrors.firstOrNull { it.page == page } ?: return state.reduction()
        val mode = if (page < state.page) ThreadPageLoadV2.Previous else ThreadPageLoadV2.Next
        val next = state.copy(
            pageErrors = state.pageErrors - failure,
            loadingPage = mode,
        )
        val cursor = if (mode == ThreadPageLoadV2.Previous) state.previousCursor else state.nextCursor
        return next.reduction(ThreadEffectV2.LoadPage(next.request(page, cursor), mode))
    }

    private fun onJumpToFirstUnread(state: ThreadStateV2): ThreadReductionV2 {
        val targetId = state.firstUnreadPostId
            ?: return state.reduction(ThreadEffectV2.Notify("没有未读回复"))
        val post = state.post(targetId)
            ?: return state.reduction(ThreadEffectV2.Notify("未读楼层还未加载"))
        return state.copy(
            focusPostId = post.id,
            highlightPostId = post.id,
        ).reduction(ThreadEffectV2.ScrollToPost(post.id))
    }

    private fun onOpenJumpDialog(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsJump) return state.reduction()
        val currentFloor = state.focusPostId?.let { state.post(it)?.floor }
        return state.copy(
            jumpDialogOpen = true,
            jumpInput = currentFloor?.toString().orEmpty(),
            jumpError = null,
        ).reduction()
    }

    private fun onSubmitJump(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsJump) {
            return state.copy(jumpError = "该来源不支持跳转").reduction()
        }
        val input = state.jumpInput.trim().removePrefix("#").removePrefix("No.")
        val target = input.toLongOrNull()
            ?: return state.copy(jumpError = "请输入楼层数字").reduction()
        if (target <= 0) return state.copy(jumpError = "楼层必须大于 0").reduction()
        if (state.totalFloors > 0 && target > state.totalFloors) {
            return state.copy(jumpError = "楼层超出范围（共 ${state.totalFloors} 楼）").reduction()
        }
        val post = state.posts.firstOrNull { it.floor == target }
        if (post != null) {
            return state.copy(
                jumpDialogOpen = false,
                jumpError = null,
                focusPostId = post.id,
                highlightPostId = post.id,
            ).reduction(ThreadEffectV2.ScrollToPost(post.id))
        }
        val pageSize = state.dialect.commentPageSize.coerceAtLeast(1)
        val page = (((target - 1) / pageSize) + 1).toInt()
        val next = state.copy(
            jumpDialogOpen = false,
            jumpError = null,
            pendingFocusFloor = target,
            loadingPage = ThreadPageLoadV2.Jump,
        )
        return next.reduction(
            ThreadEffectV2.LoadPage(next.request(page), ThreadPageLoadV2.Jump),
        )
    }

    private fun togglePoOnly(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsPoOnly) return state.reduction()
        val next = state.copy(
            poOnly = !state.poOnly,
            posts = emptyList(),
            phase = ThreadPhaseV2.Loading,
            hasNext = true,
            hasPrevious = false,
            page = 1,
            loadingPage = ThreadPageLoadV2.Refresh,
            expandedNested = emptySet(),
        )
        return next.reduction(
            ThreadEffectV2.LoadPage(next.request(1), ThreadPageLoadV2.Refresh),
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
            page = 1,
            loadingPage = ThreadPageLoadV2.Refresh,
        )
        return next.reduction(
            ThreadEffectV2.LoadPage(next.request(1), ThreadPageLoadV2.Refresh),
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

    private fun toggleBody(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (state.post(postId) == null) return state.reduction()
        val expanded = if (postId in state.expandedBodies) {
            state.expandedBodies - postId
        } else {
            state.expandedBodies + postId
        }
        return state.copy(expandedBodies = expanded).reduction()
    }

    private fun toggleLike(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsLike) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        val liked = !post.liked
        val updated = post.copy(
            liked = liked,
            likeCount = if (liked) post.likeCount + 1 else (post.likeCount - 1).coerceAtLeast(0),
        )
        val next = state.copy(posts = state.posts.replaced(updated))
        return next.reduction(
            ThreadEffectV2.SetLike(
                topicId = updated.topicId,
                postId = updated.id,
                liked = liked,
            ),
        )
    }

    private fun onLikeSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.LikeSettled,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(post.copy(likeCount = event.count, liked = event.liked)),
        ).reduction()
    }

    private fun onLikeFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.LikeFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        val previous = post.copy(
            liked = !post.liked,
            likeCount = if (post.liked) (post.likeCount - 1).coerceAtLeast(0) else post.likeCount + 1,
        )
        return state.copy(posts = state.posts.replaced(previous)).reduction(
            ThreadEffectV2.Notify(event.message ?: "点赞失败，已还原"),
        )
    }

    private fun toggleSaved(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val saved = !post.saved
        val updated = post.copy(saved = saved)
        val next = state.copy(posts = state.posts.replaced(updated))
        return next.reduction(
            ThreadEffectV2.SetSaved(postId = updated.id, saved = saved),
            ThreadEffectV2.Notify(if (saved) "已收藏" else "已取消收藏"),
        )
    }

    private fun onSaveFailed(
        state: ThreadStateV2,
        event: ThreadEventV2.SaveFailed,
    ): ThreadReductionV2 {
        val post = state.post(event.postId) ?: return state.reduction()
        return state.copy(
            posts = state.posts.replaced(post.copy(saved = !post.saved)),
        ).reduction(ThreadEffectV2.Notify(event.message ?: "收藏失败，已还原"))
    }

    private fun onCopyPostLink(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val link = post.link.ifBlank { state.header?.link.orEmpty() }
        if (link.isBlank()) return state.reduction(ThreadEffectV2.Notify("无可复制的链接"))
        return state.copy(menuPostId = null).reduction(
            ThreadEffectV2.CopyText(link),
            ThreadEffectV2.Notify("链接已复制"),
        )
    }

    private fun onSharePost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        val link = post.link.ifBlank { state.header?.link.orEmpty() }
        return state.copy(menuPostId = null).reduction(
            ThreadEffectV2.ShareThread(
                title = state.header?.title.orEmpty().ifBlank { "帖子" },
                link = link,
            ),
        )
    }

    private fun onReportPost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!state.dialect.supportsReport || !post.canReport) return state.reduction()
        return state.copy(menuPostId = null).reduction(
            ThreadEffectV2.ReportPost(post.id),
        )
    }

    private fun onBlockAuthor(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        return state.copy(menuPostId = null).reduction(
            ThreadEffectV2.BlockAuthor(post.authorId, post.authorName),
        )
    }

    private fun onEditPost(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canEdit) return state.reduction()
        return state.copy(menuPostId = null).reduction(ThreadEffectV2.OpenEditor(post.id))
    }

    private fun onRequestDelete(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!post.canDelete) return state.reduction()
        return state.copy(menuPostId = null, deleteTargetPostId = post.id).reduction()
    }

    private fun onConfirmDelete(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (state.deleteTargetPostId != postId) return state.reduction()
        return state.copy(deleteTargetPostId = null).reduction(
            ThreadEffectV2.DeletePost(postId),
        )
    }

    private fun onDeleteSettled(
        state: ThreadStateV2,
        event: ThreadEventV2.DeleteSettled,
    ): ThreadReductionV2 {
        if (event.message != null) {
            return state.reduction(ThreadEffectV2.Notify(event.message))
        }
        return state.copy(posts = state.posts.filterNot { it.id == event.postId }).reduction(
            ThreadEffectV2.Notify("已删除"),
        )
    }

    private fun startReply(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.canCompose) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                expanded = true,
                replyToPostId = null,
                replyToName = null,
                quotePostId = null,
                quoteLabel = null,
                error = null,
            ),
        ).reduction()
    }

    private fun replyTo(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val post = state.post(postId) ?: return state.reduction()
        if (!state.canCompose) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                expanded = true,
                replyToPostId = post.id,
                replyToName = post.authorName,
                quotePostId = null,
                quoteLabel = null,
                error = null,
            ),
        ).reduction()
    }

    private fun quote(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsQuote) return state.reduction()
        val post = state.post(postId) ?: return state.reduction()
        if (!state.canCompose) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                expanded = true,
                replyToPostId = null,
                replyToName = post.authorName,
                quotePostId = post.id,
                quoteLabel = "${post.authorName} · ${state.identityLabel(post) ?: "楼主"}",
                error = null,
            ),
        ).reduction()
    }

    private fun onOpenAttachments(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.canCompose || state.dialect.maxAttachments <= 0) return state.reduction()
        return state.reduction(ThreadEffectV2.PickAttachment)
    }

    private fun onDraftChanged(state: ThreadStateV2, text: String): ThreadReductionV2 {
        val next = state.copy(
            composer = state.composer.copy(
                text = text,
                draftStatus = DraftStatusV2.Saving,
                error = null,
            ),
        )
        val topicId = state.header?.topicId ?: return next.reduction()
        return next.reduction(ThreadEffectV2.SaveDraft(topicId, text))
    }

    private fun onDraftLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.DraftLoaded,
    ): ThreadReductionV2 {
        if (state.header?.topicId != event.topicId) return state.reduction()
        if (event.text.isBlank()) return state.reduction()
        // A stored draft must never overwrite what the reader already typed.
        if (state.composer.text.isNotBlank()) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                text = event.text,
                draftStatus = DraftStatusV2.Saved,
            ),
        ).reduction()
    }

    private fun onSend(state: ThreadStateV2): ThreadReductionV2 {
        val composer = state.composer
        if (!composer.canSend(state.dialect, state.isLocked)) return state.reduction()
        val header = state.header ?: return state.reduction()
        val next = state.copy(
            composer = composer.copy(sending = true, error = null),
        )
        return next.reduction(
            ThreadEffectV2.SendReply(
                ReplyDraftV2(
                    topicId = header.topicId,
                    sourceId = header.sourceId,
                    text = composer.text,
                    replyToPostId = composer.replyToPostId,
                    quotePostId = composer.quotePostId,
                    attachment = composer.attachment,
                ),
            ),
        )
    }

    private fun onSendSucceeded(state: ThreadStateV2, post: ThreadPostV2?): ThreadReductionV2 {
        val posts = if (post != null && state.posts.none { it.id == post.id }) {
            state.posts + post
        } else {
            state.posts
        }
        val topicId = state.header?.topicId
        val next = state.copy(
            posts = posts,
            composer = ComposerStateV2(),
            phase = ThreadPhaseV2.Ready,
        )
        // The reply is committed: its local draft must not reappear on the next open.
        return if (topicId != null) {
            next.reduction(
                ThreadEffectV2.DiscardDraft(topicId),
                ThreadEffectV2.Notify("回复成功"),
            )
        } else {
            next.reduction(ThreadEffectV2.Notify("回复成功"))
        }
    }

    private fun onMarkRead(state: ThreadStateV2, postIds: Set<String>): ThreadReductionV2 {
        if (postIds.isEmpty()) return state.reduction()
        val header = state.header ?: return state.reduction()
        return state.copy(readPostIds = state.readPostIds + postIds).reduction(
            ThreadEffectV2.MarkRead(header.sourceId, header.topicId, postIds),
        )
    }

    private fun ThreadStateV2.request(page: Int, cursor: String? = null): ThreadRequestV2 =
        ThreadRequestV2(
            topicId = header?.topicId.orEmpty(),
            sourceId = header?.sourceId.orEmpty(),
            page = page,
            cursor = cursor,
            poOnly = poOnly,
            reverse = reverse,
            privateMessage = header?.privateMessage == true,
        )

    private fun ThreadStateV2.clearErrors(): ThreadStateV2 = copy(
        errorMessage = null,
        bannerMessage = null,
        pageErrors = emptyList(),
    )
}

private fun ThreadStateV2.reduction(vararg effects: ThreadEffectV2): ThreadReductionV2 =
    ThreadReductionV2(this, effects.toList())

private fun ThreadStateV2.reduction(effects: List<ThreadEffectV2>): ThreadReductionV2 =
    ThreadReductionV2(this, effects)

private fun List<ThreadPostV2>.replaced(post: ThreadPostV2): List<ThreadPostV2> =
    map { if (it.id == post.id) post else it }
