package ai.saniou.thread.v2.thread

import kotlinx.coroutines.launch

/**
 * The reading tools that open a sheet: AI summary, edit history and the 楼中楼 answer sheet.
 *
 * They are extension functions on [ThreadReadingStoreV2] so the store file stays within the
 * project's budget; every one of them writes the store's single state flow and uses the same
 * scope, so a page leaving cancels the request exactly like the paging effects do.
 */

    // --- AI summary --------------------------------------------------------------------------

    /**
     * Opens the summary sheet.
     *
     * A cached summary is read first; generation only runs when the site has no cache, so
     * tapping the entry point twice does not spend an LLM call on the plugin's tight rate
     * limit. 重新生成 always generates.
     */
    fun ThreadReadingStoreV2.openSummary() {
        val state = mutableState.value
        if (state.summary.open) return
        mutableState.value = state.copy(summary = ThreadSummaryStateV2(open = true, loading = true))
        loadSummary(regenerate = false)
    }

    fun ThreadReadingStoreV2.regenerateSummary() {
        val current = mutableState.value
        if (!current.summary.open) return
        mutableState.value = current.copy(
            summary = current.summary.copy(loading = true, error = null),
        )
        loadSummary(regenerate = true)
    }

    fun ThreadReadingStoreV2.dismissSummary() {
        summaryJob?.cancel()
        mutableState.value = mutableState.value.copy(summary = ThreadSummaryStateV2())
    }

    private fun ThreadReadingStoreV2.loadSummary(regenerate: Boolean) {
        val header = mainState.value.header ?: return
        summaryJob?.cancel()
        summaryJob = scope.launch {
            val result = if (regenerate) {
                dependencies.generateSummary(header.sourceId, header.topicId, regenerate = true)
            } else {
                dependencies.cachedSummary(header.sourceId, header.topicId)
                    .mapCatching { cached ->
                        cached ?: dependencies.generateSummary(
                            header.sourceId,
                            header.topicId,
                            regenerate = false,
                        ).getOrThrow()
                    }
            }
            val current = mutableState.value
            if (!current.summary.open) return@launch
            mutableState.value = current.copy(
                summary = current.summary.copy(
                    loading = false,
                    summary = result.getOrNull(),
                    error = result.exceptionOrNull()?.presentableMessageV2(),
                ),
            )
        }
    }

    // --- edit history ------------------------------------------------------------------------

    fun ThreadReadingStoreV2.openRevisions(post: ThreadPostV2) {
        if (!post.canViewEditHistory) return
        mutableState.value = mutableState.value.copy(
            revisions = ThreadRevisionsStateV2(
                postId = post.id,
                serverPostId = post.serverPostId,
                loading = true,
            ),
        )
        loadRevision(post.serverPostId, version = null)
    }

    fun ThreadReadingStoreV2.showRevision(version: Int) {
        val current = mutableState.value.revisions
        if (!current.open) return
        val serverPostId = current.serverPostId ?: return
        mutableState.value = mutableState.value.copy(
            revisions = current.copy(loading = true, error = null),
        )
        loadRevision(serverPostId, version)
    }

    fun ThreadReadingStoreV2.dismissRevisions() {
        revisionJob?.cancel()
        mutableState.value = mutableState.value.copy(revisions = ThreadRevisionsStateV2())
    }

    private fun ThreadReadingStoreV2.loadRevision(serverPostId: String, version: Int?) {
        val sourceId = mainState.value.header?.sourceId ?: return
        revisionJob?.cancel()
        revisionJob = scope.launch {
            val result = dependencies.postRevision(sourceId, serverPostId, version)
            val current = mutableState.value
            if (!current.revisions.open) return@launch
            mutableState.value = current.copy(
                revisions = current.revisions.copy(
                    loading = false,
                    revision = result.getOrNull(),
                    error = result.exceptionOrNull()?.presentableMessageV2(),
                ),
            )
        }
    }

    // --- 楼中楼 sheet -------------------------------------------------------------------------

    fun ThreadReadingStoreV2.openNestedSheet(post: ThreadPostV2) {
        mutableState.value = mutableState.value.copy(
            nestedSheet = ThreadNestedSheetV2(postId = post.id),
        )
        // The sheet shows the server page, not only the preview: ask for the first page when
        // nothing was loaded yet. Loading is idempotent while a page is in flight.
        if (mainState.value.nestedPage(post.id) == null) {
            onEvent(ThreadEventV2.LoadNestedReplies(post.id))
        }
    }

    fun ThreadReadingStoreV2.replyToNested(postId: String, reply: ThreadNestedReplyV2) {
        val sheet = mutableState.value.nestedSheet?.takeIf { it.postId == postId } ?: return
        mutableState.value = mutableState.value.copy(
            nestedSheet = sheet.copy(
                targetReplyId = reply.id,
                targetAuthor = reply.authorName,
                error = null,
            ),
        )
    }

    /** Answer the parent floor again (clears the nested target, keeps the draft). */
    fun ThreadReadingStoreV2.clearNestedTarget(postId: String) {
        val sheet = mutableState.value.nestedSheet?.takeIf { it.postId == postId } ?: return
        mutableState.value = mutableState.value.copy(
            nestedSheet = sheet.copy(targetReplyId = null, targetAuthor = null),
        )
    }

    fun ThreadReadingStoreV2.nestedDraftChanged(text: String) {
        val sheet = mutableState.value.nestedSheet ?: return
        mutableState.value = mutableState.value.copy(
            nestedSheet = sheet.copy(draft = text, error = null),
        )
    }

    fun ThreadReadingStoreV2.dismissNestedSheet() {
        nestedJob?.cancel()
        mutableState.value = mutableState.value.copy(nestedSheet = null)
    }

    /**
     * Sends the sheet's draft as a nested answer.
     *
     * The target is the nested reply when one was picked, otherwise the parent floor; the reply
     * travels through the same `sendReply` port the dock uses ([ReplyDraftV2.replyToPostId] is
     * the nested target). On success the sheet reloads the first server page, so the new row is
     * the server's own row rather than a locally invented one.
     */
    fun ThreadReadingStoreV2.sendNestedReply() {
        val header = mainState.value.header ?: return
        val sheet = mutableState.value.nestedSheet ?: return
        val text = sheet.draft.trim()
        if (text.isEmpty() || sheet.sending) return
        mutableState.value = mutableState.value.copy(
            nestedSheet = sheet.copy(sending = true, error = null),
        )
        nestedJob?.cancel()
        nestedJob = scope.launch {
            val result = dependencies.sendReply(
                ReplyDraftV2(
                    topicId = header.topicId,
                    sourceId = header.sourceId,
                    text = text,
                    replyToPostId = sheet.targetReplyId,
                    quotePostId = sheet.targetReplyId,
                ),
            )
            val current = mutableState.value
            val open = current.nestedSheet ?: return@launch
            if (open.postId != sheet.postId) return@launch
            result.fold(
                onSuccess = {
                    mutableState.value = current.copy(
                        nestedSheet = open.copy(draft = "", sending = false, targetReplyId = null, targetAuthor = null),
                    )
                    onEvent(ThreadEventV2.LoadNestedReplies(sheet.postId))
                },
                onFailure = { error ->
                    mutableState.value = current.copy(
                        nestedSheet = open.copy(sending = false, error = error.presentableMessageV2()),
                    )
                },
            )
        }
    }

    fun ThreadReadingStoreV2.retryNestedPage() {
        val sheet = mutableState.value.nestedSheet ?: return
        onEvent(ThreadEventV2.LoadNestedReplies(sheet.postId))
    }

