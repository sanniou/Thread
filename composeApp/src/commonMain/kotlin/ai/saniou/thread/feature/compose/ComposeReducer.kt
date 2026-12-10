package ai.saniou.thread.feature.compose


/**
 * Pure Compose reducer. Performs no I/O: channel reads and submit calls are returned
 * as [ComposeEffect] so tests assert the state and the request together.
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
object ComposeReducer {

    fun reduce(state: ComposeState, event: ComposeEvent): ComposeReduction =
        reduceEvent(state, event).supersedePendingDraftOnEdit(event)

    private fun reduceEvent(state: ComposeState, event: ComposeEvent): ComposeReduction = when (event) {
        is ComposeEvent.SourcesLoaded -> onSourcesLoaded(state, event)
        is ComposeEvent.SourcesFailed -> state.copy(
            channelsPhase = ComposeChannelsPhase.Idle,
            error = event.message,
        ).reduction()

        is ComposeEvent.SelectSource -> onSelectSource(state, event.sourceId)
        is ComposeEvent.ChannelsLoaded -> onChannelsLoaded(state, event)
        is ComposeEvent.ChannelsFailed -> onChannelsFailed(state, event)
        is ComposeEvent.SelectChannel -> onSelectChannel(state, event.channelId)
        ComposeEvent.RefreshChannels -> onRefreshChannels(state)
        is ComposeEvent.TitleChanged ->
            ComposeReducerExtras.onTitleChanged(state, event.title)
        is ComposeEvent.BodyChanged ->
            ComposeReducerExtras.onBodyChanged(state, event.body)
        is ComposeEvent.OriginalChanged ->
            ComposeReducerExtras.onOriginalChanged(state, event.original)

        is ComposeEvent.WaterChanged ->
            ComposeReducerExtras.onWaterChanged(state, event.water)
        is ComposeEvent.AuthorChanged ->
            ComposeReducerExtras.onAuthorChanged(state, event.name)
        ComposeEvent.ToggleFullscreen -> state.copy(fullscreen = !state.fullscreen).reduction()
        ComposeEvent.WarningConfirmed -> onWarningConfirmed(state)
        ComposeEvent.WarningDismissed -> state.copy(warningOpen = false).reduction()
        is ComposeEvent.PhrasesLoaded -> state.copy(phrases = event.library).reduction()
        is ComposeEvent.PhrasesChanged -> state.copy(phrases = event.library)
            .reduction(ComposeEffect.SavePhrases(event.library))

        is ComposeEvent.PeopleQueryChanged ->
            ComposeReducerExtras.onPeopleQueryChanged(state, event.query)
        is ComposeEvent.PeopleLoaded -> ComposeReducerExtras.onPeopleLoaded(state, event)
        is ComposeEvent.TagQueryChanged ->
            ComposeReducerExtras.onTagQueryChanged(state, event.query)
        is ComposeEvent.TagSuggestionsLoaded ->
            ComposeReducerExtras.onTagSuggestionsLoaded(state, event)
        ComposeEvent.OpenDraftList -> ComposeReducerExtras.onOpenDraftList(state)
        ComposeEvent.CloseDraftList -> state.copy(draftListOpen = false).reduction()
        is ComposeEvent.DraftListLoaded -> state.copy(
            draftRecords = event.records,
            draftListLoading = false,
            draftListError = null,
        ).reduction()

        is ComposeEvent.DraftListFailed -> state.copy(
            draftListLoading = false,
            draftListError = event.message,
        ).reduction()

        is ComposeEvent.DraftRestored ->
            ComposeReducerExtras.onDraftRestored(state, event.record)
        is ComposeEvent.DraftDeleted -> ComposeReducerExtras.onDraftDeleted(state, event)
        ComposeEvent.TogglePreview -> ComposeReducerExtras.onTogglePreview(state)
        ComposeEvent.TogglePoll -> ComposePollReducer.toggle(state)
        is ComposeEvent.PollQuestionChanged ->
            ComposePollReducer.questionChanged(state, event.question)

        is ComposeEvent.PollOptionChanged -> ComposePollReducer.optionChanged(state, event)
        ComposeEvent.PollOptionAdded -> ComposePollReducer.optionAdded(state)
        is ComposeEvent.PollOptionRemoved ->
            ComposePollReducer.optionRemoved(state, event.index)

        is ComposeEvent.PollMultipleChoiceChanged ->
            ComposePollReducer.multipleChoiceChanged(state, event.multiple)

        is ComposeEvent.PollDurationChanged ->
            ComposePollReducer.durationChanged(state, event.days)

        is ComposeEvent.PollMinChanged -> ComposePollReducer.minChanged(state, event.min)
        is ComposeEvent.PollMaxChanged -> ComposePollReducer.maxChanged(state, event.max)
        is ComposeEvent.PollChartChanged ->
            ComposePollReducer.chartChanged(state, event.chartType)
        is ComposeEvent.DraftLoaded -> ComposeDraftReducer.loaded(state, event)
        ComposeEvent.DraftSaveStarted -> ComposeDraftReducer.saveStarted(state)
        ComposeEvent.DraftSaved -> ComposeDraftReducer.saved(state)
        is ComposeEvent.DraftSaveFailed -> ComposeDraftReducer.saveFailed(state, event.message)
        is ComposeEvent.DraftConflictDetected ->
            conflictDetected(state, event.conflict)
        ComposeEvent.DraftConflictKeepLocal -> conflictKeepLocal(state)
        ComposeEvent.DraftConflictUseServer -> conflictUseServer(state)
        ComposeEvent.DraftConflictMerge -> conflictMerge(state)
        ComposeEvent.DraftConflictDismissed -> conflictDismissed(state)

        ComposeEvent.ClearDraft -> ComposeDraftReducer.clear(state)
        ComposeEvent.DraftRestoreAccepted -> ComposeDraftReducer.restoreAccepted(state)
        ComposeEvent.DraftRestoreDeclined -> ComposeDraftReducer.restoreDeclined(state)
        ComposeEvent.PickAttachment -> ComposeAttachmentReducer.pick(state)
        ComposeEvent.PickMedia -> ComposeAttachmentReducer.pickMedia(state)
        is ComposeEvent.AttachmentPicked ->
            ComposeAttachmentReducer.picked(state, event.attachment)

        is ComposeEvent.AttachmentRemoved ->
            ComposeAttachmentReducer.removed(state, event.index)

        is ComposeEvent.AttachmentRetried ->
            ComposeAttachmentReducer.retried(state, event.index)
        ComposeEvent.AttachmentNoticeDismissed -> state.copy(attachmentNotice = null).reduction()
        is ComposeEvent.AttachmentPickFailed -> state.copy(
            error = event.message,
        ).reduction()

        ComposeEvent.Submit -> onSubmit(state)
        is ComposeEvent.AttachmentUploadProgress -> onAttachmentUploadProgress(state, event)
        is ComposeEvent.SubmitSucceeded -> onSubmitSucceeded(state, event)
        is ComposeEvent.SubmitFailed ->
            ComposeReducerExtras.onSubmitFailed(state, event)
        is ComposeEvent.MentionsRejected ->
            ComposeReducerExtras.onMentionsRejected(state, event)

        ComposeEvent.CancelRequested -> ComposeReducerExtras.onCancelRequested(state)
        ComposeEvent.DiscardConfirmed -> state.copy(
            confirmDiscard = false,
        ).reduction(ComposeEffect.Cancelled)

        ComposeEvent.DiscardDismissed -> state.copy(
            confirmDiscard = false,
        ).reduction()

        ComposeEvent.Retry -> onRetry(state)
    }

    private fun onSourcesLoaded(
        state: ComposeState,
        event: ComposeEvent.SourcesLoaded,
    ): ComposeReduction {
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
                    ComposeChannelsPhase.Idle
                } else {
                    ComposeChannelsPhase.Loading
                },
                channelsError = null,
                validation = ComposeValidation(),
                preferredChannelId = event.preferredChannelId,
                water = event.sources.firstOrNull { it.id == chosen }?.supportsWatermark == true,
            )
        } else {
            state.copy(
                sources = event.sources,
                // A preselection only applies while the source is still the same.
                preferredChannelId = state.preferredChannelId ?: event.preferredChannelId,
                channelsPhase = if (chosen != null && state.channelGroups.isEmpty()) {
                    ComposeChannelsPhase.Loading
                } else {
                    state.channelsPhase
                },
            )
        }
        if (chosen == null) {
            return next.copy(channelsPhase = ComposeChannelsPhase.Idle).reduction()
        }
        return next.reduction(ComposeEffect.LoadChannels(chosen))
    }

    private fun onSelectSource(state: ComposeState, sourceId: String): ComposeReduction {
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
            channelsPhase = ComposeChannelsPhase.Loading,
            channelsError = null,
            preferredChannelId = null,
            validation = ComposeValidation(),
            poll = state.poll.takeIf { source.supportsPollCreation },
            // The reference default for both watermark-capable sources is "stamp".
            water = source.supportsWatermark,
            attachments = kept,
            attachmentNotice = when {
                dropped <= 0 -> state.attachmentNotice
                limit <= 0 -> "「${source.name}」不支持附件，已移除 $dropped 个附件"
                else -> "「${source.name}」最多附加 $limit 个文件，已移除 $dropped 个附件"
            },
            error = null,
        ).reduction(ComposeEffect.LoadChannels(sourceId))
    }

    private fun onChannelsLoaded(
        state: ComposeState,
        event: ComposeEvent.ChannelsLoaded,
    ): ComposeReduction {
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
            channelsPhase = ComposeChannelsPhase.Ready,
            channelsError = null,
            preferredChannelId = null,
            validation = state.validation.copy(
                channel = if (chosen != null) null else state.validation.channel,
            ),
        ).reduction()
    }

    private fun onChannelsFailed(
        state: ComposeState,
        event: ComposeEvent.ChannelsFailed,
    ): ComposeReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return if (state.channelGroups.isEmpty()) {
            state.copy(
                channelsPhase = ComposeChannelsPhase.Error,
                channelsError = event.message,
            ).reduction()
        } else {
            // A failed refresh is never destructive: cached channels stay selectable.
            state.copy(
                channelsPhase = ComposeChannelsPhase.Ready,
                channelsError = event.message,
            ).reduction()
        }
    }

    private fun onSelectChannel(state: ComposeState, channelId: String): ComposeReduction {
        if (state.channel(channelId) == null) return state.reduction()
        return state.copy(
            selectedChannelId = channelId,
            validation = state.validation.copy(channel = null),
        ).reduction()
    }

    private fun onRefreshChannels(state: ComposeState): ComposeReduction {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (state.channelsPhase == ComposeChannelsPhase.Refreshing) return state.reduction()
        return state.copy(
            channelsPhase = ComposeChannelsPhase.Refreshing,
            channelsError = null,
        ).reduction(ComposeEffect.RefreshChannels(sourceId))
    }

    private fun onWarningConfirmed(state: ComposeState): ComposeReduction {
        if (!state.warningOpen) return state.reduction()
        return onSubmit(state.copy(warningOpen = false, warningAcknowledged = true))
    }

    private fun onSubmit(state: ComposeState): ComposeReduction {
        if (state.submitting || state.success != null) return state.reduction()
        // Preview is a read-only render; the page hides the action and the reducer
        // refuses a keyboard submit so Ctrl+Enter can never post from preview.
        if (state.previewMode) return state.reduction()
        // The risk notice is a gate, not a warning banner: nothing is sent until confirmed.
        if (state.requiresPostWarning && !state.warningAcknowledged) {
            return state.copy(warningOpen = true, validation = ComposeValidation()).reduction()
        }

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
            validation = ComposeValidation(),
            draftStatus = ComposeDraftStatus.Submitting,
            confirmDiscard = false,
        )
        return next.reduction(
            ComposeEffect.Submit(
                sourceId = source.id,
                channelId = channelId,
                title = state.title.trim(),
                body = state.body,
                attachments = files,
                poll = state.poll?.toDraft(),
                water = state.water,
                original = state.original,
                authorName = state.authorName.trim(),
            ),
        )
    }

    private fun onAttachmentUploadProgress(
        state: ComposeState,
        event: ComposeEvent.AttachmentUploadProgress,
    ): ComposeReduction {
        // A late event from a cancelled/previous submission never overwrites the
        // current attempt's state.
        if (!state.uploading || state.success != null) return state.reduction()
        if (event.attemptId != state.submitAttempt) return state.reduction()
        return state.copy(
            uploadedBytes = event.uploadedBytes.coerceAtLeast(0),
            uploadTotalBytes = event.totalBytes.takeIf { it > 0 },
        ).reduction()
    }

    private fun validate(state: ComposeState): ComposeValidation {
        val source = state.selectedSource
        return ComposeValidation(
            source = when {
                source == null -> "请选择来源"
                !source.supportsTopicCreation -> "该来源不支持发帖"
                else -> null
            },
            channel = if (state.selectedChannelId == null) "请选择版块" else null,
            title = when {
                !state.requiresTitle -> null
                state.title.isBlank() -> "请输入标题"
                state.title.length > ComposeLimits.TITLE_MAX_LENGTH ->
                    "标题超出 ${ComposeLimits.TITLE_MAX_LENGTH} 字"

                else -> null
            },
            body = when {
                state.body.isBlank() -> "请输入正文"
                state.body.length < state.bodyMinLength -> "正文至少 ${state.bodyMinLength} 字"
                state.bodyLimit?.let { state.body.length > it } == true ->
                    "正文超出 ${state.bodyLimit} 字"

                else -> null
            },
            poll = ComposePollReducer.validate(state.poll, state.supportsPollCreation),
        )
    }

    private fun onSubmitSucceeded(
        state: ComposeState,
        event: ComposeEvent.SubmitSucceeded,
    ): ComposeReduction {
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
            draftStatus = ComposeDraftStatus.Submitted,
            draftError = null,
            confirmDiscard = false,
        ).reduction(ComposeEffect.Finished(event.result))
    }

    /**
     * Stops a submit that mention validation rejected.
     *
     * Nothing was uploaded or posted, so the chips stay untouched; only the attempt is
     * rolled back and the unknown handles are named.
     */
    private fun onRetry(state: ComposeState): ComposeReduction {
        if (state.sources.isEmpty()) {
            return state.copy(error = null).reduction(ComposeEffect.LoadSources)
        }
        return onRefreshChannels(state.copy(channelsError = null))
    }


}

internal fun ComposeState.reduction(vararg effects: ComposeEffect): ComposeReduction =
    ComposeReduction(this, effects.toList())

internal fun ComposeState.reduction(effects: List<ComposeEffect>): ComposeReduction =
    ComposeReduction(this, effects)

internal fun ComposeState.draftStatusAfterEdit(): ComposeDraftStatus = when {
    submitting -> ComposeDraftStatus.Submitting
    success != null -> ComposeDraftStatus.Submitted
    hasDraftContent -> ComposeDraftStatus.Unsaved
    else -> ComposeDraftStatus.Untouched
}

/** Only a selected source+channel names a storage key; an incomplete form has none. */
internal fun ComposeState.persistEffects(): List<ComposeEffect> {
    if (success != null || submitting) return emptyList()
    val sourceId = selectedSourceId ?: return emptyList()
    val channelId = selectedChannelId ?: return emptyList()
    return listOf(
        ComposeEffect.PersistDraft(
            sourceId = sourceId,
            channelId = channelId,
            draft = ComposeDraft(
                title = title,
                body = body,
                attachments = attachments.map { it.attachment },
                poll = poll?.toDraft(),
                water = water,
                original = original,
                authorName = authorName,
            ),
        ),
    )
}


internal fun ComposeState.discardEffects(): List<ComposeEffect> {
    val sourceId = selectedSourceId ?: return emptyList()
    val channelId = selectedChannelId ?: return emptyList()
    return listOf(ComposeEffect.DiscardDraft(sourceId, channelId))
}
