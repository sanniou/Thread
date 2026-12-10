package ai.saniou.thread.feature.thread

/**
 * Composer option and autocomplete transitions, split from the send/draft core.
 *
 * Every function is a capability gate first: a source that does not declare the field keeps
 * the old state instead of accepting a value it cannot send.
 */
internal object ThreadReducerComposerExtras {

    internal fun onWaterChanged(state: ThreadState, water: Boolean): ThreadReduction {
        if (!state.dialect.supportsWatermark) return state.reduction()
        return state.copy(composer = state.composer.copy(water = water)).reduction()
    }

    internal fun onOriginalChanged(state: ThreadState, original: Boolean): ThreadReduction {
        if (!state.dialect.supportsOriginalImage) return state.reduction()
        return state.copy(composer = state.composer.copy(original = original)).reduction()
    }

    internal fun onAuthorChanged(state: ThreadState, name: String): ThreadReduction {
        if (!state.dialect.supportsAnonymousAuthor) return state.reduction()
        return state.copy(composer = state.composer.copy(authorName = name)).reduction()
    }

    /** 悄悄话：dialect 只在该账号被服务端确认为员工时才打开这项。 */
    internal fun onWhisperChanged(state: ThreadState, whisper: Boolean): ThreadReduction {
        if (!state.dialect.supportsWhisper) return state.reduction()
        return state.copy(composer = state.composer.copy(whisper = whisper)).reduction()
    }

    internal fun onPollChanged(
        state: ThreadState,
        event: ThreadEvent.ComposerPollChanged,
    ): ThreadReduction {
        if (!state.dialect.supportsPoll) return state.reduction()
        return state.copy(
            composer = state.composer.copy(poll = event.poll, error = null),
        ).reduction()
    }

    internal fun onTogglePreview(state: ThreadState): ThreadReduction {
        if (state.composer.sending) return state.reduction()
        return state.copy(
            composer = state.composer.copy(previewOpen = !state.composer.previewOpen),
        ).reduction()
    }

    internal fun onToggleFullscreen(state: ThreadState): ThreadReduction {
        if (state.composer.sending) return state.reduction()
        return state.copy(
            composer = state.composer.copy(fullscreen = !state.composer.fullscreen),
        ).reduction()
    }

    internal fun onPeopleQueryChanged(state: ThreadState, query: String): ThreadReduction {
        if (!state.dialect.supportsMentions) return state.reduction()
        val sourceId = state.header?.sourceId ?: return state.reduction()
        if (query.isBlank()) {
            return state.copy(
                composer = state.composer.copy(people = emptyList(), peopleQuery = ""),
            ).reduction()
        }
        return state.copy(composer = state.composer.copy(peopleQuery = query))
            .reduction(ThreadEffect.SearchComposerPeople(sourceId, query))
    }

    internal fun onPeopleLoaded(
        state: ThreadState,
        event: ThreadEvent.ComposerPeopleLoaded,
    ): ThreadReduction {
        if (event.query != state.composer.peopleQuery) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                people = event.people,
                error = event.failure ?: state.composer.error,
            ),
        ).reduction()
    }

    internal fun onTagQueryChanged(state: ThreadState, query: String): ThreadReduction {
        if (!state.dialect.supportsHashtags) return state.reduction()
        val sourceId = state.header?.sourceId ?: return state.reduction()
        if (query.isBlank()) {
            return state.copy(
                composer = state.composer.copy(tagSuggestions = emptyList(), tagQuery = ""),
            ).reduction()
        }
        return state.copy(composer = state.composer.copy(tagQuery = query))
            .reduction(ThreadEffect.SearchComposerTags(sourceId, query))
    }

    internal fun onTagsLoaded(
        state: ThreadState,
        event: ThreadEvent.ComposerTagSuggestionsLoaded,
    ): ThreadReduction {
        if (event.query != state.composer.tagQuery) return state.reduction()
        return state.copy(
            composer = state.composer.copy(
                tagSuggestions = event.tags,
                error = event.failure ?: state.composer.error,
            ),
        ).reduction()
    }

}
