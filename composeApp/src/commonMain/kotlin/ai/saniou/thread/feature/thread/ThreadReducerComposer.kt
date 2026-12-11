package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.isSameFileAs
import ai.saniou.thread.feature.compose.ComposeAttachment

/**
 * Composer and draft transitions: reply targets, attachments, debounced draft status, send
 * and in-place editing.
 *
 * Draft persistence is owned by the store (a side effect of typing); this object only decides
 * what the state means. A stored draft fills a blank composer and nothing else, and a sent reply
 * discards the draft so it cannot reappear on the next open.
 *
 * Two modes share one buffer: a reply (default) and an in-place edit
 * ([ComposerState.editingPostId]). The mode only changes the button label and which effect
 * the send transition emits; the text, draft debounce and error handling are identical.
 */
internal object ThreadReducerComposer {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        ThreadEvent.StartReply -> startReply(state)
        is ThreadEvent.ReplyTo -> replyTo(state, event.postId)
        is ThreadEvent.Quote -> quote(state, event.postId)
        ThreadEvent.ExpandComposer -> state.copy(
            composer = state.composer.copy(expanded = true),
        ).reduction()
        ThreadEvent.CollapseComposer -> state.copy(
            composer = state.composer.copy(expanded = false, emojiOpen = false),
        ).reduction()
        ThreadEvent.OpenAttachments -> onOpenAttachments(state)
        ThreadEvent.OpenMedia -> onOpenMedia(state)
        ThreadEvent.ToggleEmojiPicker -> onToggleEmoji(state)
        ThreadEvent.CancelEdit -> onCancelEdit(state)
        ThreadEvent.ClearComposerTarget -> state.copy(
            composer = state.composer.copy(
                replyToPostId = null,
                replyToName = null,
                quotePostId = null,
                quoteLabel = null,
                emojiOpen = false,
            ),
        ).reduction()
        is ThreadEvent.DraftChanged -> onDraftChanged(state, event.text)
        is ThreadEvent.DraftLoaded -> onDraftLoaded(state, event)
        ThreadEvent.DraftPersisted -> state.copy(
            composer = state.composer.copy(draftStatus = DraftStatus.Saved),
        ).reduction()
        ThreadEvent.DraftSaveFailed -> state.copy(
            composer = state.composer.copy(draftStatus = DraftStatus.Failed),
        ).reduction()
        is ThreadEvent.AttachmentPicked -> onAttachmentPicked(state, event)
        is ThreadEvent.AttachmentRemoved -> onAttachmentRemoved(state, event.index)
        is ThreadEvent.AttachmentRetried -> onAttachmentRetried(state, event.index)
        is ThreadEvent.ComposerWaterChanged ->
            ThreadReducerComposerExtras.onWaterChanged(state, event.water)
        is ThreadEvent.ComposerOriginalChanged ->
            ThreadReducerComposerExtras.onOriginalChanged(state, event.original)
        is ThreadEvent.ComposerAuthorChanged ->
            ThreadReducerComposerExtras.onAuthorChanged(state, event.name)
        is ThreadEvent.ComposerWhisperChanged ->
            ThreadReducerComposerExtras.onWhisperChanged(state, event.whisper)
        is ThreadEvent.ComposerPollChanged ->
            ThreadReducerComposerExtras.onPollChanged(state, event)
        ThreadEvent.ToggleComposerPreview -> ThreadReducerComposerExtras.onTogglePreview(state)
        ThreadEvent.ToggleComposerFullscreen -> ThreadReducerComposerExtras.onToggleFullscreen(state)
        ThreadEvent.ComposerWarningConfirmed -> onWarningConfirmed(state)
        ThreadEvent.ComposerWarningDismissed -> state.copy(
            composer = state.composer.copy(warningOpen = false),
        ).reduction()
        is ThreadEvent.ComposerPhrasesLoaded -> state.copy(
            composer = state.composer.copy(phrases = event.library),
        ).reduction()
        is ThreadEvent.ComposerPhrasesChanged -> state.copy(
            composer = state.composer.copy(phrases = event.library),
        ).reduction(ThreadEffect.SaveComposerPhrases(event.library))
        is ThreadEvent.ComposerPeopleQueryChanged ->
            ThreadReducerComposerExtras.onPeopleQueryChanged(state, event.query)
        is ThreadEvent.ComposerPeopleLoaded ->
            ThreadReducerComposerExtras.onPeopleLoaded(state, event)
        is ThreadEvent.ComposerTagQueryChanged ->
            ThreadReducerComposerExtras.onTagQueryChanged(state, event.query)
        is ThreadEvent.ComposerTagSuggestionsLoaded ->
            ThreadReducerComposerExtras.onTagsLoaded(state, event)
        ThreadEvent.SendReply -> onSend(state)
        is ThreadEvent.SendSucceeded -> onSendSucceeded(state, event.post)
        is ThreadEvent.SendFailed -> onSendFailed(state, event.message)
        is ThreadEvent.EditSucceeded -> onEditSucceeded(state, event)
        is ThreadEvent.EditFailed -> state.copy(
            composer = state.composer.copy(sending = false, error = event.message),
        ).reduction()
        ThreadEvent.DismissComposerError -> state.copy(
            composer = state.composer.copy(error = null),
        ).reduction()
        else -> state.reduction()
    }

    private fun startReply(state: ThreadState): ThreadReduction {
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

    private fun replyTo(state: ThreadState, postId: String): ThreadReduction {
        if (!state.canCompose) return state.reduction()
        val post = state.post(postId)
        if (post != null) {
            // A reference dialect (NMB) has no per-post reply field and no `@` mention: the
            // target travels as `>>No.<id>` in the body, so the chip names the reference and
            // the connector writes the prefix from `quotePostId` at submit time.
            val byReference = state.dialect.quotesByReference
            val isOriginal = post.kind == PostKind.Original
            return state.copy(
                composer = state.composer.copy(
                    expanded = true,
                    // Answering a floor anchors on that floor: `quotePostId` is the id the
                    // connectors thread by (Tieba quote_id, Discourse reply_to_post_number).
                    // `replyToPostId` is reserved for 楼中楼 targets, which no floor is.
                    // Answering the OP is a reply in the thread, so it anchors on nothing.
                    replyToPostId = null,
                    replyToName = if (byReference) null else post.authorName,
                    quotePostId = post.id.takeIf { !isOriginal },
                    quoteLabel = if (byReference && !isOriginal) {
                        "引用 ${state.referenceLabel(post)}"
                    } else {
                        null
                    },
                    error = null,
                    editingPostId = null,
                ),
            ).reduction()
        }
        // A 楼中楼 id is not a floor of its own: it goes in the sub-reply field, anchored on
        // its parent floor, which is the pair Tieba's `sub_post_id` + `quote_id` expects.
        val nested = state.nestedReply(postId) ?: return state.reduction()
        val byReference = state.dialect.quotesByReference
        return state.copy(
            composer = state.composer.copy(
                expanded = true,
                replyToPostId = nested.id,
                replyToName = if (byReference) null else nested.authorName,
                quotePostId = state.nestedParent(nested.id)?.id,
                quoteLabel = if (byReference) "引用 No.${nested.id}" else null,
                error = null,
                editingPostId = null,
            ),
        ).reduction()
    }

    private fun quote(state: ThreadState, postId: String): ThreadReduction {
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
        val byReference = state.dialect.quotesByReference
        val label = when {
            byReference && post != null -> "引用 ${state.referenceLabel(post)}"
            byReference -> "引用 No.${nested!!.id}"
            post != null -> "$author · ${state.identityLabel(post) ?: "楼主"}"
            else -> "回复 $author · 楼中楼"
        }
        return state.copy(
            composer = state.composer.copy(
                expanded = true,
                replyToPostId = null,
                replyToName = if (byReference) null else author,
                quotePostId = postId,
                quoteLabel = label,
                error = null,
                editingPostId = null,
            ),
        ).reduction()
    }

    /**
     * The source's own reference for a quoted post (`No.69920996`), never a fabricated floor.
     *
     * `identityLabel` already resolves the source's label; the server post id is only the
     * fallback for a payload that carried a reference-less row.
     */
    private fun ThreadState.referenceLabel(post: ThreadPost): String =
        identityLabel(post) ?: "No.${post.serverPostId}"

    private fun onOpenAttachments(state: ThreadState): ThreadReduction {
        if (!state.canCompose || state.dialect.maxAttachments <= 0) return state.reduction()
        if (!state.composer.canAddAttachment(state.dialect)) {
            return state.copy(
                composer = state.composer.copy(
                    error = "最多附加 ${state.dialect.maxAttachments} 个文件",
                ),
            ).reduction()
        }
        return state.reduction(ThreadEffect.PickAttachment)
    }

    /** Audio/video is a separate picker; a source that only takes images keeps the image one. */
    private fun onOpenMedia(state: ThreadState): ThreadReduction {
        if (!state.canCompose || !state.dialect.supportsMediaAttachments) {
            return state.reduction()
        }
        if (!state.composer.canAddAttachment(state.dialect)) {
            return state.copy(
                composer = state.composer.copy(
                    error = "最多附加 ${state.dialect.maxAttachments} 个文件",
                ),
            ).reduction()
        }
        return state.reduction(ThreadEffect.PickMedia)
    }

    /**
     * The emoji panel is page state: the picker renders inside the dock, so opening it is a
     * pure toggle. It needs an open composer to have room, so a collapsed dock expands first.
     */
    private fun onToggleEmoji(state: ThreadState): ThreadReduction {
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
    private fun onCancelEdit(state: ThreadState): ThreadReduction {
        if (!state.composer.isEditing) return state.reduction()
        return state.copy(
            composer = state.composer.copy(editingPostId = null, sending = false, error = null),
        ).reduction()
    }

    private fun onDraftChanged(state: ThreadState, text: String): ThreadReduction {
        val next = state.copy(
            composer = state.composer.copy(
                text = text,
                draftStatus = DraftStatus.Saving,
                error = null,
            ),
        )
        // An in-place edit is not a reply draft: persisting it under the topic key would
        // resurrect the edited body as a reply the next time the composer opens.
        if (next.composer.isEditing) return next.reduction()
        val topicId = state.header?.topicId ?: return next.reduction()
        return next.reduction(ThreadEffect.SaveDraft(topicId, text))
    }

    private fun onDraftLoaded(
        state: ThreadState,
        event: ThreadEvent.DraftLoaded,
    ): ThreadReduction {
        if (state.header?.topicId != event.topicId) return state.reduction()
        if (event.text.isBlank()) return state.reduction()
        // A stored reply draft must never overwrite the post body being edited.
        if (state.composer.isEditing) return state.reduction()
        // A stored draft must never overwrite what the reader already typed.
        if (state.composer.text.isNotBlank()) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                text = event.text,
                draftStatus = DraftStatus.Saved,
            ),
        ).reduction()
    }

    /**
     * A pick appends until the dialect's real limit; a byte-identical duplicate is refused
     * with a visible reason instead of uploading the same file twice.
     */
    private fun onAttachmentPicked(
        state: ThreadState,
        event: ThreadEvent.AttachmentPicked,
    ): ThreadReduction {
        val composer = state.composer
        if (state.dialect.maxAttachments <= 0) return state.reduction()
        if (!composer.canAddAttachment(state.dialect)) {
            return state.copy(
                composer = composer.copy(
                    error = "最多附加 ${state.dialect.maxAttachments} 个文件",
                ),
            ).reduction()
        }
        if (composer.attachments.any { it.attachment.isSameFileAs(event.attachment) }) {
            return state.copy(
                composer = composer.copy(error = "「${event.attachment.fileName}」已在附件列表里"),
            ).reduction()
        }
        return state.copy(
            composer = composer.copy(
                attachments = composer.attachments + ComposeAttachment(event.attachment),
                error = null,
            ),
        ).reduction()
    }

    private fun onAttachmentRemoved(state: ThreadState, index: Int): ThreadReduction {
        val composer = state.composer
        if (composer.sending || index !in composer.attachments.indices) return state.reduction()
        return state.copy(
            composer = composer.copy(
                attachments = composer.attachments.filterIndexed { position, _ ->
                    position != index
                },
            ),
        ).reduction()
    }

    private fun onAttachmentRetried(state: ThreadState, index: Int): ThreadReduction {
        val composer = state.composer
        if (composer.sending || index !in composer.attachments.indices) return state.reduction()
        return state.copy(
            composer = composer.copy(
                attachments = composer.attachments.mapIndexed { position, chip ->
                    if (position == index) chip.copy(failed = false) else chip
                },
                error = null,
            ),
        ).reduction()
    }

    private fun onWarningConfirmed(state: ThreadState): ThreadReduction {
        if (!state.composer.warningOpen) return state.reduction()
        return onSend(state.copy(composer = state.composer.copy(warningAcknowledged = true)))
            .let { reduction ->
                reduction.copy(
                    state = reduction.state.copy(
                        composer = reduction.state.composer.copy(warningOpen = false),
                    ),
                )
            }
    }

    private fun onSend(state: ThreadState): ThreadReduction {
        val composer = state.composer
        val header = state.header ?: return state.reduction()
        val editingPostId = composer.editingPostId
        if (editingPostId != null) return onSaveEdit(state, header.topicId, editingPostId, composer)
        // Preview is a read-only render: the dock hides send and the keyboard path is
        // refused here too, so Ctrl+Enter can never post from preview.
        if (composer.previewOpen) return state.reduction()
        if (!composer.canSend(state.dialect, state.isLocked)) return state.reduction()
        if (state.dialect.requiresPostWarning && !composer.warningAcknowledged) {
            return state.copy(
                composer = composer.copy(warningOpen = true, error = null),
            ).reduction()
        }
        val next = state.copy(
            composer = composer.copy(sending = true, error = null, emojiOpen = false),
        )
        return next.reduction(
            ThreadEffect.SendReply(
                ReplyDraft(
                    topicId = header.topicId,
                    sourceId = header.sourceId,
                    text = composer.text,
                    replyToPostId = composer.replyToPostId,
                    quotePostId = composer.quotePostId,
                    attachments = composer.attachments.map { it.attachment },
                    water = composer.water,
                    original = composer.original,
                    authorName = composer.authorName.trim(),
                    poll = composer.poll?.toDraft(),
                    whisper = composer.whisper,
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
        state: ThreadState,
        topicId: String,
        postId: String,
        composer: ComposerState,
    ): ThreadReduction {
        if (!state.dialect.supportsEdit) return state.reduction()
        if (composer.sending || composer.text.isBlank()) return state.reduction()
        val limit = state.dialect.maxPostLength
        if (limit != null && composer.text.length > limit) return state.reduction()
        val next = state.copy(
            composer = composer.copy(sending = true, error = null, emojiOpen = false),
        )
        return next.reduction(ThreadEffect.EditPost(topicId, postId, composer.text))
    }

    private fun onSendSucceeded(state: ThreadState, post: ThreadPost?): ThreadReduction {
        val posts = if (post != null && state.posts.none { it.id == post.id }) {
            state.posts + post
        } else {
            state.posts
        }
        val topicId = state.header?.topicId
        val next = state.copy(
            posts = posts,
            // Keep the phrase library: it belongs to the reader, not to this one reply.
            // The watermark returns to the source default, as the reference composer does.
            composer = ComposerState(
                phrases = state.composer.phrases,
                water = state.dialect.supportsWatermark,
                original = false,
            ),
            phase = ThreadPhase.Ready,
        )
        // The reply is committed: its local draft must not reappear on the next open.
        return if (topicId != null) {
            next.reduction(
                ThreadEffect.DiscardDraft(topicId),
                ThreadEffect.Notify("回复成功"),
            )
        } else {
            next.reduction(ThreadEffect.Notify("回复成功"))
        }
    }

    /**
     * A failed send keeps every character and file. The chips are marked failed because the
     * connector uploads inside the post and cannot attribute a byte offset after the fact;
     * the error line carries the server's own reason.
     */
    private fun onSendFailed(state: ThreadState, message: String): ThreadReduction {
        val composer = state.composer
        return state.copy(
            composer = composer.copy(
                sending = false,
                error = message,
                attachments = composer.attachments.map { it.copy(failed = true) },
            ),
        ).reduction()
    }

    /**
     * The row body is replaced in place with the text the server just stored, so the reader
     * sees the saved version without a reload; the composer closes and its draft is dropped.
     */
    private fun onEditSucceeded(
        state: ThreadState,
        event: ThreadEvent.EditSucceeded,
    ): ThreadReduction {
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
            composer = ComposerState(
                phrases = state.composer.phrases,
                water = state.dialect.supportsWatermark,
                original = false,
            ),
        )
        return if (topicId != null) {
            next.reduction(
                ThreadEffect.DiscardDraft(topicId),
                ThreadEffect.Notify("已保存"),
            )
        } else {
            next.reduction(ThreadEffect.Notify("已保存"))
        }
    }
}
