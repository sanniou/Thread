package ai.saniou.thread.v2.thread

/**
 * Composer and draft transitions: reply targets, attachments, debounced draft status, send.
 *
 * Draft persistence is owned by the store (a side effect of typing); this object only decides
 * what the state means. A stored draft fills a blank composer and nothing else, and a sent reply
 * discards the draft so it cannot reappear on the next open.
 */
internal object ThreadReducerComposerV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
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
        is ThreadEventV2.AttachmentPicked -> state.copy(
            composer = state.composer.copy(attachment = event.attachment, error = null),
        ).reduction()
        ThreadEventV2.AttachmentRemoved -> state.copy(
            composer = state.composer.copy(attachment = null),
        ).reduction()
        ThreadEventV2.SendReply -> onSend(state)
        is ThreadEventV2.SendSucceeded -> onSendSucceeded(state, event.post)
        is ThreadEventV2.SendFailed -> state.copy(
            composer = state.composer.copy(sending = false, error = event.message),
        ).reduction()
        ThreadEventV2.DismissComposerError -> state.copy(
            composer = state.composer.copy(error = null),
        ).reduction()
        else -> state.reduction()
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
}
