package ai.saniou.thread.v2.compose


/**
 * Pure Compose reducer. Performs no I/O: channel reads and submit calls are returned
 * as [ComposeEffectV2] so tests assert the state and the request together.
 *
 * Rules that live here (never in the page):
 * - a source is only selectable when it is in the catalog, and only submittable when
 *   it declares topic creation;
 * - the title field is required exactly when the selected source wants a title;
 * - validation runs on submit, not on every keystroke, but editing a field clears
 *   that field's error;
 * - there is never more than one in-flight submit and never a submit after success;
 * - the attachment list is the source of truth (a single-file source caps it at one), a
 *   duplicate pick is refused, and a source switch clamps the list with a visible notice;
 * - typing before answering the draft-restore prompt always wins over the stored copy.
 */
object ComposeReducerV2 {

    fun reduce(state: ComposeStateV2, event: ComposeEventV2): ComposeReductionV2 =
        reduceEvent(state, event).supersedePendingDraftOnEdit(event)

    private fun reduceEvent(state: ComposeStateV2, event: ComposeEventV2): ComposeReductionV2 = when (event) {
        is ComposeEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is ComposeEventV2.SourcesFailed -> state.copy(
            channelsPhase = ComposeChannelsPhaseV2.Idle,
            error = event.message,
        ).reduction()

        is ComposeEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        is ComposeEventV2.ChannelsLoaded -> onChannelsLoaded(state, event)
        is ComposeEventV2.ChannelsFailed -> onChannelsFailed(state, event)
        is ComposeEventV2.SelectChannel -> onSelectChannel(state, event.channelId)
        ComposeEventV2.RefreshChannels -> onRefreshChannels(state)
        is ComposeEventV2.TitleChanged -> onTitleChanged(state, event.title)
        is ComposeEventV2.BodyChanged -> onBodyChanged(state, event.body)
        ComposeEventV2.TogglePreview -> onTogglePreview(state)
        ComposeEventV2.TogglePoll -> ComposePollReducerV2.toggle(state)
        is ComposeEventV2.PollQuestionChanged ->
            ComposePollReducerV2.questionChanged(state, event.question)

        is ComposeEventV2.PollOptionChanged -> ComposePollReducerV2.optionChanged(state, event)
        ComposeEventV2.PollOptionAdded -> ComposePollReducerV2.optionAdded(state)
        is ComposeEventV2.PollOptionRemoved ->
            ComposePollReducerV2.optionRemoved(state, event.index)

        is ComposeEventV2.PollMultipleChoiceChanged ->
            ComposePollReducerV2.multipleChoiceChanged(state, event.multiple)

        is ComposeEventV2.PollDurationChanged ->
            ComposePollReducerV2.durationChanged(state, event.days)
        is ComposeEventV2.DraftLoaded -> ComposeDraftReducerV2.loaded(state, event)
        ComposeEventV2.DraftSaveStarted -> ComposeDraftReducerV2.saveStarted(state)
        ComposeEventV2.DraftSaved -> ComposeDraftReducerV2.saved(state)
        is ComposeEventV2.DraftSaveFailed -> ComposeDraftReducerV2.saveFailed(state, event.message)

        ComposeEventV2.ClearDraft -> ComposeDraftReducerV2.clear(state)
        ComposeEventV2.DraftRestoreAccepted -> ComposeDraftReducerV2.restoreAccepted(state)
        ComposeEventV2.DraftRestoreDeclined -> ComposeDraftReducerV2.restoreDeclined(state)
        ComposeEventV2.PickAttachment -> ComposeAttachmentReducerV2.pick(state)
        is ComposeEventV2.AttachmentPicked ->
            ComposeAttachmentReducerV2.picked(state, event.attachment)

        is ComposeEventV2.AttachmentRemoved ->
            ComposeAttachmentReducerV2.removed(state, event.index)

        is ComposeEventV2.AttachmentRetried ->
            ComposeAttachmentReducerV2.retried(state, event.index)
        ComposeEventV2.AttachmentNoticeDismissed -> state.copy(attachmentNotice = null).reduction()
        is ComposeEventV2.AttachmentPickFailed -> state.copy(
            error = event.message,
        ).reduction()

        ComposeEventV2.Submit -> onSubmit(state)
        is ComposeEventV2.AttachmentUploadProgress -> onAttachmentUploadProgress(state, event)
        is ComposeEventV2.SubmitSucceeded -> onSubmitSucceeded(state, event)
        is ComposeEventV2.SubmitFailed -> onSubmitFailed(state, event)
        is ComposeEventV2.MentionsRejected -> onMentionsRejected(state, event)

        ComposeEventV2.CancelRequested -> onCancelRequested(state)
        ComposeEventV2.DiscardConfirmed -> state.copy(
            confirmDiscard = false,
        ).reduction(ComposeEffectV2.Cancelled)

        ComposeEventV2.DiscardDismissed -> state.copy(
            confirmDiscard = false,
        ).reduction()

        ComposeEventV2.Retry -> onRetry(state)
    }

    private fun onSourcesLoaded(
        state: ComposeStateV2,
        event: ComposeEventV2.SourcesLoaded,
    ): ComposeReductionV2 {
        val availableIds = event.sources.mapTo(HashSet()) { it.id }
        val chosen = event.preferredSourceId?.takeIf { it in availableIds }
            ?: state.selectedSourceId?.takeIf { it in availableIds }
            ?: event.sources.firstOrNull()?.id
        val next = if (chosen != state.selectedSourceId) {
            state.copy(
                sources = event.sources,
                selectedSourceId = chosen,
                channelGroups = emptyList(),
                selectedChannelId = null,
                channelsPhase = if (chosen == null) {
                    ComposeChannelsPhaseV2.Idle
                } else {
                    ComposeChannelsPhaseV2.Loading
                },
                channelsError = null,
                validation = ComposeValidationV2(),
                preferredChannelId = event.preferredChannelId,
            )
        } else {
            state.copy(
                sources = event.sources,
                // A preselection only applies while the source is still the same.
                preferredChannelId = state.preferredChannelId ?: event.preferredChannelId,
                channelsPhase = if (chosen != null && state.channelGroups.isEmpty()) {
                    ComposeChannelsPhaseV2.Loading
                } else {
                    state.channelsPhase
                },
            )
        }
        if (chosen == null) {
            return next.copy(channelsPhase = ComposeChannelsPhaseV2.Idle).reduction()
        }
        return next.reduction(ComposeEffectV2.LoadChannels(chosen))
    }

    private fun onSelectSource(state: ComposeStateV2, sourceId: String): ComposeReductionV2 {
        if (sourceId == state.selectedSourceId) return state.reduction()
        val source = state.sources.firstOrNull { it.id == sourceId } ?: return state.reduction()
        // Typed text survives a source switch; a poll does not when the new source cannot
        // create one (submitting it would be silently ignored), and the attachment list is
        // clamped to the new source's real limit with a visible notice.
        val limit = source.attachmentLimit
        val kept = state.attachments.take(limit).map { it.copy(failed = false) }
        val dropped = state.attachments.size - kept.size
        return state.copy(
            selectedSourceId = sourceId,
            channelGroups = emptyList(),
            selectedChannelId = null,
            channelsPhase = ComposeChannelsPhaseV2.Loading,
            channelsError = null,
            preferredChannelId = null,
            validation = ComposeValidationV2(),
            poll = state.poll.takeIf { source.supportsPollCreation },
            attachments = kept,
            attachmentNotice = when {
                dropped <= 0 -> state.attachmentNotice
                limit <= 0 -> "「${source.name}」不支持附件，已移除 $dropped 个附件"
                else -> "「${source.name}」最多附加 $limit 个文件，已移除 $dropped 个附件"
            },
            error = null,
        ).reduction(ComposeEffectV2.LoadChannels(sourceId))
    }

    private fun onChannelsLoaded(
        state: ComposeStateV2,
        event: ComposeEventV2.ChannelsLoaded,
    ): ComposeReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()

        // `canCreateTopic = false` is a real per-channel gate; null means unrestricted.
        val groups = event.groups.mapNotNull { group ->
            val channels = group.channels.filter { it.canCreateTopic != false }
            if (channels.isEmpty()) null else group.copy(channels = channels)
        }
        val available = groups.flatMap { it.channels }
        val existing = state.selectedChannelId?.takeIf { id -> available.any { it.id == id } }
        val preferred = state.preferredChannelId?.takeIf { id -> available.any { it.id == id } }
        val chosen = existing
            ?: preferred
            ?: available.singleOrNull()?.id

        return state.copy(
            channelGroups = groups,
            selectedChannelId = chosen,
            channelsPhase = ComposeChannelsPhaseV2.Ready,
            channelsError = null,
            preferredChannelId = null,
            validation = state.validation.copy(
                channel = if (chosen != null) null else state.validation.channel,
            ),
        ).reduction()
    }

    private fun onChannelsFailed(
        state: ComposeStateV2,
        event: ComposeEventV2.ChannelsFailed,
    ): ComposeReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return if (state.channelGroups.isEmpty()) {
            state.copy(
                channelsPhase = ComposeChannelsPhaseV2.Error,
                channelsError = event.message,
            ).reduction()
        } else {
            // A failed refresh is never destructive: cached channels stay selectable.
            state.copy(
                channelsPhase = ComposeChannelsPhaseV2.Ready,
                channelsError = event.message,
            ).reduction()
        }
    }

    private fun onSelectChannel(state: ComposeStateV2, channelId: String): ComposeReductionV2 {
        if (state.channel(channelId) == null) return state.reduction()
        return state.copy(
            selectedChannelId = channelId,
            validation = state.validation.copy(channel = null),
        ).reduction()
    }

    private fun onRefreshChannels(state: ComposeStateV2): ComposeReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (state.channelsPhase == ComposeChannelsPhaseV2.Refreshing) return state.reduction()
        return state.copy(
            channelsPhase = ComposeChannelsPhaseV2.Refreshing,
            channelsError = null,
        ).reduction(ComposeEffectV2.RefreshChannels(sourceId))
    }

    private fun onTitleChanged(state: ComposeStateV2, title: String): ComposeReductionV2 {
        val next = state.copy(
            title = title,
            error = null,
            draftError = null,
            validation = state.validation.copy(title = null),
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    private fun onBodyChanged(state: ComposeStateV2, body: String): ComposeReductionV2 {
        val next = state.copy(
            body = body,
            error = null,
            draftError = null,
            validation = state.validation.copy(body = null),
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    private fun onTogglePreview(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting) return state.reduction()
        return state.copy(previewMode = !state.previewMode).reduction()
    }


    private fun onSubmit(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting || state.success != null) return state.reduction()
        // Preview is a read-only render; the page hides the action and the reducer
        // refuses a keyboard submit so Ctrl+Enter can never post from preview.
        if (state.previewMode) return state.reduction()

        val source = state.selectedSource
        val validation = validate(state)
        if (!validation.isValid || source == null) {
            return state.copy(validation = validation).reduction()
        }
        val channelId = state.selectedChannelId ?: return state.reduction()
        val attemptId = state.submitAttempt + 1
        val files = state.attachments.map { it.attachment }
        val next = state.copy(
            submitting = true,
            uploading = files.isNotEmpty(),
            uploadedBytes = null,
            uploadTotalBytes = null,
            submitAttempt = attemptId,
            previewMode = false,
            error = null,
            draftError = null,
            attachmentNotice = null,
            validation = ComposeValidationV2(),
            draftStatus = ComposeDraftStatusV2.Submitting,
            confirmDiscard = false,
        )
        return next.reduction(
            ComposeEffectV2.Submit(
                sourceId = source.id,
                channelId = channelId,
                title = state.title.trim(),
                body = state.body,
                attachments = files,
                poll = state.poll?.toDraft(),
            ),
        )
    }

    private fun onAttachmentUploadProgress(
        state: ComposeStateV2,
        event: ComposeEventV2.AttachmentUploadProgress,
    ): ComposeReductionV2 {
        // A late event from a cancelled/previous submission never overwrites the
        // current attempt's state.
        if (!state.uploading || state.success != null) return state.reduction()
        if (event.attemptId != state.submitAttempt) return state.reduction()
        return state.copy(
            uploadedBytes = event.uploadedBytes.coerceAtLeast(0),
            uploadTotalBytes = event.totalBytes.takeIf { it > 0 },
        ).reduction()
    }

    private fun validate(state: ComposeStateV2): ComposeValidationV2 {
        val source = state.selectedSource
        return ComposeValidationV2(
            source = when {
                source == null -> "请选择来源"
                !source.supportsTopicCreation -> "该来源不支持发帖"
                else -> null
            },
            channel = if (state.selectedChannelId == null) "请选择版块" else null,
            title = when {
                !state.requiresTitle -> null
                state.title.isBlank() -> "请输入标题"
                state.title.length > ComposeLimitsV2.TITLE_MAX_LENGTH ->
                    "标题超出 ${ComposeLimitsV2.TITLE_MAX_LENGTH} 字"

                else -> null
            },
            body = when {
                state.body.isBlank() -> "请输入正文"
                state.body.length > ComposeLimitsV2.BODY_MAX_LENGTH ->
                    "正文超出 ${ComposeLimitsV2.BODY_MAX_LENGTH} 字"

                else -> null
            },
            poll = ComposePollReducerV2.validate(state.poll, state.supportsPollCreation),
        )
    }

    private fun onSubmitSucceeded(
        state: ComposeStateV2,
        event: ComposeEventV2.SubmitSucceeded,
    ): ComposeReductionV2 {
        if (event.attemptId != 0L && event.attemptId != state.submitAttempt) {
            return state.reduction()
        }
        return state.copy(
            submitting = false,
            uploading = false,
            uploadedBytes = null,
            uploadTotalBytes = null,
            error = null,
            success = event.result,
            draftStatus = ComposeDraftStatusV2.Submitted,
            draftError = null,
            confirmDiscard = false,
        ).reduction(ComposeEffectV2.Finished(event.result))
    }

    /**
     * Stops a submit that mention validation rejected.
     *
     * Nothing was uploaded or posted, so the chips stay untouched; only the attempt is
     * rolled back and the unknown handles are named.
     */
    private fun onMentionsRejected(
        state: ComposeStateV2,
        event: ComposeEventV2.MentionsRejected,
    ): ComposeReductionV2 {
        if (event.attemptId != 0L && event.attemptId != state.submitAttempt) {
            return state.reduction()
        }
        return state.copy(
            submitting = false,
            uploading = false,
            uploadedBytes = null,
            uploadTotalBytes = null,
            error = "以下 @用户 不存在：" + event.names.joinToString("、"),
            draftStatus = ComposeDraftStatusV2.Unsaved,
        ).reduction()
    }

    private fun onSubmitFailed(
        state: ComposeStateV2,
        event: ComposeEventV2.SubmitFailed,
    ): ComposeReductionV2 {
        if (event.attemptId != 0L && event.attemptId != state.submitAttempt) {
            return state.reduction()
        }
        // The chip whose byte range contains the last reported offset is the file the
        // attempt stopped in; when the transport reports no bytes the file cannot be
        // attributed and no chip is blamed (the error line still names it).
        val failedIndex = state.failedAttachmentIndex()
        return state.copy(
            submitting = false,
            uploading = false,
            uploadedBytes = null,
            uploadTotalBytes = null,
            attachments = if (failedIndex >= 0) {
                state.attachments.mapIndexed { index, chip ->
                    if (index == failedIndex) chip.copy(failed = true) else chip
                }
            } else {
                state.attachments
            },
            error = event.message,
            draftStatus = ComposeDraftStatusV2.Unsaved,
        ).reduction()
    }

    private fun onRetry(state: ComposeStateV2): ComposeReductionV2 {
        if (state.sources.isEmpty()) {
            return state.copy(error = null).reduction(ComposeEffectV2.LoadSources)
        }
        return onRefreshChannels(state.copy(channelsError = null))
    }

    private fun onCancelRequested(state: ComposeStateV2): ComposeReductionV2 = when {
        state.submitting -> state.reduction()
        state.hasUnsavedInput -> state.copy(confirmDiscard = true).reduction()
        else -> state.reduction(ComposeEffectV2.Cancelled)
    }
}

internal fun ComposeStateV2.reduction(vararg effects: ComposeEffectV2): ComposeReductionV2 =
    ComposeReductionV2(this, effects.toList())

internal fun ComposeStateV2.reduction(effects: List<ComposeEffectV2>): ComposeReductionV2 =
    ComposeReductionV2(this, effects)

internal fun ComposeStateV2.draftStatusAfterEdit(): ComposeDraftStatusV2 = when {
    submitting -> ComposeDraftStatusV2.Submitting
    success != null -> ComposeDraftStatusV2.Submitted
    hasDraftContent -> ComposeDraftStatusV2.Unsaved
    else -> ComposeDraftStatusV2.Untouched
}

/** Only a selected source+channel names a storage key; an incomplete form has none. */
internal fun ComposeStateV2.persistEffects(): List<ComposeEffectV2> {
    if (success != null || submitting) return emptyList()
    val sourceId = selectedSourceId ?: return emptyList()
    val channelId = selectedChannelId ?: return emptyList()
    return listOf(
        ComposeEffectV2.PersistDraft(
            sourceId = sourceId,
            channelId = channelId,
            draft = ComposeDraftV2(
                title = title,
                body = body,
                attachments = attachments.map { it.attachment },
                poll = poll?.toDraft(),
            ),
        ),
    )
}


internal fun ComposeStateV2.discardEffects(): List<ComposeEffectV2> {
    val sourceId = selectedSourceId ?: return emptyList()
    val channelId = selectedChannelId ?: return emptyList()
    return listOf(ComposeEffectV2.DiscardDraft(sourceId, channelId))
}
