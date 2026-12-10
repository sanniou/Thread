package ai.saniou.thread.feature.channels

import ai.saniou.thread.domain.source.ChannelTopicSort

/**
 * Core (non-sheet) forum transitions: browse axes, first-page meta, local preferences and pins.
 *
 * Extracted from [ChannelForumReducer] so the dispatcher stays readable and each file keeps a
 * single concern; the public entry point remains [ChannelForumReducer.reduce].
 */
internal object ChannelForumCoreReducer {

    fun setSort(state: ChannelState, sort: ChannelTopicSort): ChannelReduction {
        if (state.selectedSource?.supportsChannelSort != true) return state.reduction()
        if (state.forums.sort == sort) return state.reduction()
        val channelId = state.selectedChannelId
        val next = state.copy(
            forums = state.forums.copy(
                sort = sort,
                sorts = channelId?.let { state.forums.sorts + (it to sort) } ?: state.forums.sorts,
            ),
        )
        val sourceId = state.selectedSourceId ?: return next.reduction()
        val effects = buildList {
            if (channelId != null) {
                add(ChannelForumEffect.PersistSort(sourceId, channelId, sort))
                add(
                    ChannelEffect.LoadTopics(
                        sourceId = sourceId,
                        channelId = channelId,
                        token = null,
                        append = false,
                    ),
                )
            }
        }
        return next.copy(
            topicsPhase = if (channelId == null) next.topicsPhase else {
                if (next.topics.isEmpty()) ChannelTopicsPhase.Loading
                else ChannelTopicsPhase.Refreshing
            },
            topicsError = null,
            loadMoreError = null,
        ).reduction(effects)
    }

    /**
     * The auto-sign toggle is source-wide and only exists where a sign connector is real.
     * The state flips optimistically; a failed write is reported through the preferences
     * banner and the persisted set is re-read, so the chip never keeps a value nobody stored.
     */
    fun toggleAutoSign(state: ChannelState): ChannelReduction {
        if (state.selectedSource?.supportsChannelSign != true) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val enabled = !state.forums.autoSignEnabled
        return state.copy(forums = state.forums.copy(autoSignEnabled = enabled))
            .reduction(ChannelForumEffect.PersistAutoSign(sourceId, enabled))
    }

    fun setClassify(state: ChannelState, classifyId: String?): ChannelReduction {
        if (state.selectedSource?.supportsChannelSort != true) return state.reduction()
        if (classifyId != null && state.forums.classifies.none { it.id == classifyId }) {
            return state.reduction()
        }
        if (state.forums.classifyId == classifyId) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.copy(
            forums = state.forums.copy(classifyId = classifyId),
        ).reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(classifyId = classifyId),
            topicsPhase = if (state.topics.isEmpty()) {
                ChannelTopicsPhase.Loading
            } else {
                ChannelTopicsPhase.Refreshing
            },
            topicsError = null,
            loadMoreError = null,
        )
        return next.reduction(
            ChannelEffect.LoadTopics(
                sourceId = sourceId,
                channelId = channelId,
                token = null,
                append = false,
            ),
        )
    }

    fun metaLoaded(
        state: ChannelState,
        event: ChannelForumEvent.MetaLoaded,
    ): ChannelReduction {
        if (event.channelId != state.selectedChannelId) return state.reduction()
        val ids = event.meta.classifies.mapTo(HashSet()) { it.id }
        return state.copy(
            forums = state.forums.copy(
                classifies = event.meta.classifies,
                classifyId = state.forums.classifyId?.takeIf { it in ids },
                signedIn = event.meta.signedIn ?: state.forums.signedIn,
                signStreakDays = event.meta.signStreakDays ?: state.forums.signStreakDays,
            ),
        ).reduction()
    }

    fun preferencesLoaded(
        state: ChannelState,
        event: ChannelForumEvent.PreferencesLoaded,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        val channelId = state.selectedChannelId
        val previousSort = state.forums.sort
        val next = state.forums.withPreferences(event.sourceId, event.preferences)
        val resolved = if (channelId == null) next else next.copy(sort = next.sortFor(channelId))
        val updated = state.copy(forums = resolved)
        val sourceId = state.selectedSourceId
        // Preferences can land after the first page was fetched with the default order; re-read
        // instead of showing a sort chip that disagrees with the rows below it.
        val stale = channelId != null &&
            sourceId != null &&
            resolved.sort != previousSort &&
            state.topicsPhase == ChannelTopicsPhase.Ready
        return if (stale && channelId != null && sourceId != null) {
            updated.reduction(
                ChannelEffect.LoadTopics(sourceId, channelId, token = null, append = false),
            )
        } else {
            updated.reduction()
        }
    }

    /**
     * A pin/sort write failed.
     *
     * The chip on screen is an optimistic local edit that never reached the store, so the
     * message goes to the page banner **and** the persisted preferences are re-read: the page
     * must stop claiming a pin that is not stored. No retry loop — the reader can simply tap
     * again once the cause (usually a missing store) is fixed.
     */
    fun preferencesSaveFailed(state: ChannelState, message: String): ChannelReduction {
        val sourceId = state.selectedSourceId
        val next = state.copy(preferencesError = message)
        return if (sourceId == null) {
            next.reduction()
        } else {
            next.reduction(ChannelForumEffect.ReloadPreferences(sourceId))
        }
    }

    /** Dismiss of the preference banner; the reload already happened when the write failed. */
    fun dismissPreferencesError(state: ChannelState): ChannelReduction =
        state.copy(preferencesError = null).reduction()

    fun togglePin(state: ChannelState, channelId: String): ChannelReduction {
        if (state.channel(channelId) == null) return state.reduction()
        val pinned = channelId !in state.forums.pinnedChannelIds
        val next = state.copy(
            forums = state.forums.copy(
                pinnedChannelIds = if (pinned) {
                    state.forums.pinnedChannelIds + channelId
                } else {
                    state.forums.pinnedChannelIds - channelId
                },
            ),
        )
        val sourceId = state.selectedSourceId ?: return next.reduction()
        // Pin is a local preference; a source without a settings store keeps it for the session.
        return next.reduction(ChannelForumEffect.PersistPin(sourceId, channelId, pinned))
    }
}
