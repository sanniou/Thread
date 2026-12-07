package ai.saniou.thread.v2.compose

/**
 * Composer option, autocomplete and draft-manager transitions.
 *
 * Split from the submit/draft core so each file stays readable; the capability gates and the
 * effects are the same ones the page binds to.
 */
internal object ComposeReducerExtrasV2 {

    internal fun onOriginalChanged(
        state: ComposeStateV2,
        original: Boolean,
    ): ComposeReductionV2 {
        // A source without the field cannot honour the choice, so the event is inert instead
        // of storing a flag the submit path would silently drop.
        if (!state.supportsOriginalImage) return state.reduction()
        return state.copy(original = original).reduction()
    }

    internal fun onWaterChanged(state: ComposeStateV2, water: Boolean): ComposeReductionV2 {
        if (!state.supportsWatermark) return state.reduction()
        val next = state.copy(water = water, error = null, draftError = null)
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    internal fun onAuthorChanged(state: ComposeStateV2, name: String): ComposeReductionV2 {
        if (!state.supportsAnonymousAuthor) return state.reduction()
        val next = state.copy(authorName = name, error = null, draftError = null)
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    internal fun onPeopleQueryChanged(state: ComposeStateV2, query: String): ComposeReductionV2 {
        if (state.selectedSource?.supportsMentions != true) {
            return state.reduction()
        }
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (query.isBlank()) {
            return state.copy(people = emptyList(), peopleQuery = "").reduction()
        }
        return state.copy(peopleQuery = query)
            .reduction(ComposeEffectV2.SearchPeople(sourceId, query))
    }

    internal fun onPeopleLoaded(
        state: ComposeStateV2,
        event: ComposeEventV2.PeopleLoaded,
    ): ComposeReductionV2 {
        if (event.query != state.peopleQuery) return state.reduction()
        return state.copy(
            people = event.people,
            error = event.failure ?: state.error,
        ).reduction()
    }

    internal fun onTagQueryChanged(state: ComposeStateV2, query: String): ComposeReductionV2 {
        if (state.selectedSource?.supportsHashtags != true) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (query.isBlank()) {
            return state.copy(tagSuggestions = emptyList(), tagQuery = "").reduction()
        }
        return state.copy(tagQuery = query)
            .reduction(ComposeEffectV2.SearchTags(sourceId, query))
    }

    internal fun onTagSuggestionsLoaded(
        state: ComposeStateV2,
        event: ComposeEventV2.TagSuggestionsLoaded,
    ): ComposeReductionV2 {
        if (event.query != state.tagQuery) return state.reduction()
        return state.copy(
            tagSuggestions = event.tags,
            error = event.failure ?: state.error,
        ).reduction()
    }

    internal fun onOpenDraftList(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting) return state.reduction()
        return state.copy(
            draftListOpen = true,
            draftListLoading = true,
            draftListError = null,
        ).reduction(ComposeEffectV2.LoadDraftList)
    }

    /**
     * Restores one stored draft into this form.
     *
     * The source must still be composable; the channel is preselected through the same
     * [ComposeStateV2.preferredChannelId] path a shell deep link uses, so a channel that is
     * not in the snapshot yet is still chosen once the catalog loads.
     */
    internal fun onDraftRestored(
        state: ComposeStateV2,
        record: ComposeDraftRecordV2,
    ): ComposeReductionV2 {
        if (state.submitting) return state.reduction()
        val source = state.sources.firstOrNull { it.id == record.sourceId }
        if (source == null) {
            return state.copy(
                draftListError = "草稿的来源「${record.sourceName}」已不在可用列表",
            ).reduction()
        }
        if (!source.supportsTopicCreation) {
            return state.copy(
                draftListError = "来源「${source.name}」不支持发帖",
            ).reduction()
        }
        return state.copy(
            selectedSourceId = source.id,
            channelGroups = emptyList(),
            selectedChannelId = null,
            channelsPhase = ComposeChannelsPhaseV2.Loading,
            channelsError = null,
            preferredChannelId = record.channelId,
            title = record.draft.title,
            body = record.draft.body,
            attachments = record.draft.attachments.map { ComposeAttachmentV2(it) },
            poll = record.draft.poll?.let { it.toComposerPollV2() },
            water = record.draft.water,
            authorName = record.draft.authorName,
            draftListOpen = false,
            draftListLoading = false,
            draftListError = null,
            pendingDraft = null,
            draftDecision = null,
            validation = ComposeValidationV2(),
            error = null,
        ).reduction(ComposeEffectV2.LoadChannels(source.id))
    }

    internal fun onDraftDeleted(
        state: ComposeStateV2,
        event: ComposeEventV2.DraftDeleted,
    ): ComposeReductionV2 = state.copy(
        draftRecords = state.draftRecords.filterNot {
            it.sourceId == event.sourceId && it.channelId == event.channelId
        },
    ).reduction(ComposeEffectV2.DeleteDraftRecord(event.sourceId, event.channelId))

    internal fun onTogglePreview(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting) return state.reduction()
        return state.copy(previewMode = !state.previewMode).reduction()
    }



    internal fun onMentionsRejected(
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

    internal fun onSubmitFailed(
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

    internal fun onCancelRequested(state: ComposeStateV2): ComposeReductionV2 = when {
        state.submitting -> state.reduction()
        state.hasUnsavedInput -> state.copy(confirmDiscard = true).reduction()
        else -> state.reduction(ComposeEffectV2.Cancelled)
    }
    internal fun onTitleChanged(state: ComposeStateV2, title: String): ComposeReductionV2 {
        val next = state.copy(
            title = title,
            error = null,
            draftError = null,
            validation = state.validation.copy(title = null),
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    internal fun onBodyChanged(state: ComposeStateV2, body: String): ComposeReductionV2 {
        val next = state.copy(
            body = body,
            error = null,
            draftError = null,
            validation = state.validation.copy(body = null),
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    /**
     * The first send opens the risk notice instead of posting. Confirming re-enters
     * [onSubmit] with the acknowledgement recorded, so there is exactly one submit path.
     */
}
