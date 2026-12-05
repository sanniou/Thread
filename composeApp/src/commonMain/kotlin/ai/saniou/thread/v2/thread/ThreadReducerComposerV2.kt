package ai.saniou.thread.v2.thread

/**
 * Composer and draft transitions: reply targets, attachments, debounced draft status, send
 * and in-place editing.
 *
 * Draft persistence is owned by the store (a side effect of typing); this object only decides
 * what the state means. A stored draft fills a blank composer and nothing else, and a sent reply
 * discards the draft so it cannot reappear on the next open.
 *
 * Two modes share one buffer: a reply (default) and an in-place edit
 * ([ComposerStateV2.editingPostId]). The mode only changes the button label and which effect
 * the send transition emits; the text, draft debounce and error handling are identical.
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
            composer = state.composer.copy(expanded = false, emojiOpen = false),
        ).reduction()
        ThreadEventV2.OpenAttachments -> onOpenAttachments(state)
        ThreadEventV2.ToggleEmojiPicker -> onToggleEmoji(state)
        ThreadEventV2.CancelEdit -> onCancelEdit(state)
        ThreadEventV2.ClearComposerTarget -> state.copy(
            composer = state.composer.copy(
                replyToPostId = null,
                replyToName = null,
                quotePostId = null,
                quoteLabel = null,
                emojiOpen = false,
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
        is ThreadEventV2.EditSucceeded -> onEditSucceeded(state, event)
        is ThreadEventV2.EditFailed -> state.copy(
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
                // Leaving edit mode is explicit: 回复 always starts a new reply buffer.
                editingPostId = null,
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
                editingPostId = null,
            ),
        ).reduction()
    }

    private fun quote(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        if (!state.dialect.supportsQuote) return state.reduction()
        if (!state.canCompose) return state.reduction()
        // A 楼中楼 id is not a top-level post; quoting it is how Tieba/NMB address a reply to
        // another reply (`quote_id`/`repostid`), so the lookup must not stop at `state.posts`.
        val post = state.post(postId)
        val nested = if (post == null) {
            state.posts.firstNotNullOfOrNull { parent ->
                parent.nestedReplies.firstOrNull { it.id == postId }
            }
        } else {
            null
        }
        val author = post?.authorName ?: nested?.authorName ?: return state.reduction()
        val label = if (post != null) {
            "$author · ${state.identityLabel(post) ?: "楼主"}"
        } else {
            "回复 $author · 楼中楼"
        }
        return state.copy(
            composer = state.composer.copy(
                expanded = true,
                replyToPostId = null,
                replyToName = author,
                quotePostId = postId,
                quoteLabel = label,
                error = null,
                editingPostId = null,
            ),
        ).reduction()
    }

    private fun onOpenAttachments(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.canCompose || state.dialect.maxAttachments <= 0) return state.reduction()
        return state.reduction(ThreadEffectV2.PickAttachment)
    }

    /**
     * The emoji panel is page state: the picker renders inside the dock, so opening it is a
     * pure toggle. It needs an open composer to have room, so a collapsed dock expands first.
     */
    private fun onToggleEmoji(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.canCompose) return state.reduction()
        val composer = state.composer
        return state.copy(
            composer = composer.copy(
                expanded = true,
                emojiOpen = !composer.emojiOpen,
            ),
        ).reduction()
    }

    /**
     * Leaving edit mode keeps the text so an accidental 取消 never loses typed work; the
     * reply targets were cleared when edit mode was entered, so nothing else has to be undone.
     */
    private fun onCancelEdit(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.composer.isEditing) return state.reduction()
        return state.copy(
            composer = state.composer.copy(editingPostId = null, sending = false, error = null),
        ).reduction()
    }

    private fun onDraftChanged(state: ThreadStateV2, text: String): ThreadReductionV2 {
        val next = state.copy(
            composer = state.composer.copy(
                text = text,
                draftStatus = DraftStatusV2.Saving,
                error = null,
            ),
        )
        // An in-place edit is not a reply draft: persisting it under the topic key would
        // resurrect the edited body as a reply the next time the composer opens.
        if (next.composer.isEditing) return next.reduction()
        val topicId = state.header?.topicId ?: return next.reduction()
        return next.reduction(ThreadEffectV2.SaveDraft(topicId, text))
    }

    private fun onDraftLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.DraftLoaded,
    ): ThreadReductionV2 {
        if (state.header?.topicId != event.topicId) return state.reduction()
        if (event.text.isBlank()) return state.reduction()
        // A stored reply draft must never overwrite the post body being edited.
        if (state.composer.isEditing) return state.reduction()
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
        val header = state.header ?: return state.reduction()
        val editingPostId = composer.editingPostId
        if (editingPostId != null) return onSaveEdit(state, header.topicId, editingPostId, composer)
        if (!composer.canSend(state.dialect, state.isLocked)) return state.reduction()
        val next = state.copy(
            composer = composer.copy(sending = true, error = null, emojiOpen = false),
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

    /**
     * 保存: the same buffer, the edit effect.
     *
     * The gate is the edit capability rather than the composer capability — a source can
     * accept replies without accepting an in-place rewrite. An empty body is refused locally
     * because the server would reject it with a less useful message.
     */
    private fun onSaveEdit(
        state: ThreadStateV2,
        topicId: String,
        postId: String,
        composer: ComposerStateV2,
    ): ThreadReductionV2 {
        if (!state.dialect.supportsEdit) return state.reduction()
        if (composer.sending || composer.text.isBlank()) return state.reduction()
        val limit = state.dialect.maxPostLength
        if (limit != null && composer.text.length > limit) return state.reduction()
        val next = state.copy(
            composer = composer.copy(sending = true, error = null, emojiOpen = false),
        )
        return next.reduction(ThreadEffectV2.EditPost(topicId, postId, composer.text))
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

    /**
     * The row body is replaced in place with the text the server just stored, so the reader
     * sees the saved version without a reload; the composer closes and its draft is dropped.
     */
    private fun onEditSucceeded(
        state: ThreadStateV2,
        event: ThreadEventV2.EditSucceeded,
    ): ThreadReductionV2 {
        val posts = state.posts.map { post ->
            if (post.id != event.postId) {
                post
            } else {
                post.copy(body = event.text, edited = true)
            }
        }
        val topicId = state.header?.topicId
        val next = state.copy(
            posts = posts,
            composer = ComposerStateV2(),
        )
        return if (topicId != null) {
            next.reduction(
                ThreadEffectV2.DiscardDraft(topicId),
                ThreadEffectV2.Notify("已保存"),
            )
        } else {
            next.reduction(ThreadEffectV2.Notify("已保存"))
        }
    }
}
