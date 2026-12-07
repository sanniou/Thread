package ai.saniou.thread.v2.thread

/**
 * Composer option and autocomplete transitions, split from the send/draft core.
 *
 * Every function is a capability gate first: a source that does not declare the field keeps
 * the old state instead of accepting a value it cannot send.
 */
internal object ThreadReducerComposerExtrasV2 {

    internal fun onWaterChanged(state: ThreadStateV2, water: Boolean): ThreadReductionV2 {
        if (!state.dialect.supportsWatermark) return state.reduction()
        return state.copy(composer = state.composer.copy(water = water)).reduction()
    }

    internal fun onAuthorChanged(state: ThreadStateV2, name: String): ThreadReductionV2 {
        if (!state.dialect.supportsAnonymousAuthor) return state.reduction()
        return state.copy(composer = state.composer.copy(authorName = name)).reduction()
    }

    internal fun onPollChanged(
        state: ThreadStateV2,
        event: ThreadEventV2.ComposerPollChanged,
    ): ThreadReductionV2 {
        if (!state.dialect.supportsPoll) return state.reduction()
        return state.copy(
            composer = state.composer.copy(poll = event.poll, error = null),
        ).reduction()
    }

    internal fun onTogglePreview(state: ThreadStateV2): ThreadReductionV2 {
        if (state.composer.sending) return state.reduction()
        return state.copy(
            composer = state.composer.copy(previewOpen = !state.composer.previewOpen),
        ).reduction()
    }

    internal fun onToggleFullscreen(state: ThreadStateV2): ThreadReductionV2 {
        if (state.composer.sending) return state.reduction()
        return state.copy(
            composer = state.composer.copy(fullscreen = !state.composer.fullscreen),
        ).reduction()
    }

    internal fun onPeopleQueryChanged(state: ThreadStateV2, query: String): ThreadReductionV2 {
        if (!state.dialect.supportsMentions) return state.reduction()
        val sourceId = state.header?.sourceId ?: return state.reduction()
        if (query.isBlank()) {
            return state.copy(
                composer = state.composer.copy(people = emptyList(), peopleQuery = ""),
            ).reduction()
        }
        return state.copy(composer = state.composer.copy(peopleQuery = query))
            .reduction(ThreadEffectV2.SearchComposerPeople(sourceId, query))
    }

    internal fun onPeopleLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.ComposerPeopleLoaded,
    ): ThreadReductionV2 {
        if (event.query != state.composer.peopleQuery) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                people = event.people,
                error = event.failure ?: state.composer.error,
            ),
        ).reduction()
    }

    internal fun onTagQueryChanged(state: ThreadStateV2, query: String): ThreadReductionV2 {
        if (!state.dialect.supportsHashtags) return state.reduction()
        val sourceId = state.header?.sourceId ?: return state.reduction()
        if (query.isBlank()) {
            return state.copy(
                composer = state.composer.copy(tagSuggestions = emptyList(), tagQuery = ""),
            ).reduction()
        }
        return state.copy(composer = state.composer.copy(tagQuery = query))
            .reduction(ThreadEffectV2.SearchComposerTags(sourceId, query))
    }

    internal fun onTagsLoaded(
        state: ThreadStateV2,
        event: ThreadEventV2.ComposerTagSuggestionsLoaded,
    ): ThreadReductionV2 {
        if (event.query != state.composer.tagQuery) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                tagSuggestions = event.tags,
                error = event.failure ?: state.composer.error,
            ),
        ).reduction()
    }

}
