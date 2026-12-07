package ai.saniou.thread.v2.channels

import ai.saniou.thread.domain.source.ChannelTopicSort

/**
 * Core (non-sheet) forum transitions: browse axes, first-page meta, local preferences and pins.
 *
 * Extracted from [ChannelForumReducerV2] so the dispatcher stays readable and each file keeps a
 * single concern; the public entry point remains [ChannelForumReducerV2.reduce].
 */
internal object ChannelForumCoreReducerV2 {

    fun setSort(state: ChannelStateV2, sort: ChannelTopicSort): ChannelReductionV2 {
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
                add(ChannelForumEffectV2.PersistSort(sourceId, channelId, sort))
                add(
                    ChannelEffectV2.LoadTopics(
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
                if (next.topics.isEmpty()) ChannelTopicsPhaseV2.Loading
                else ChannelTopicsPhaseV2.Refreshing
            },
            topicsError = null,
            loadMoreError = null,
        ).reduction(effects)
    }

    fun setClassify(state: ChannelStateV2, classifyId: String?): ChannelReductionV2 {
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
                ChannelTopicsPhaseV2.Loading
            } else {
                ChannelTopicsPhaseV2.Refreshing
            },
            topicsError = null,
            loadMoreError = null,
        )
        return next.reduction(
            ChannelEffectV2.LoadTopics(
                sourceId = sourceId,
                channelId = channelId,
                token = null,
                append = false,
            ),
        )
    }

    fun metaLoaded(
        state: ChannelStateV2,
        event: ChannelForumEventV2.MetaLoaded,
    ): ChannelReductionV2 {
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
        state: ChannelStateV2,
        event: ChannelForumEventV2.PreferencesLoaded,
    ): ChannelReductionV2 {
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
            state.topicsPhase == ChannelTopicsPhaseV2.Ready
        return if (stale && channelId != null && sourceId != null) {
            updated.reduction(
                ChannelEffectV2.LoadTopics(sourceId, channelId, token = null, append = false),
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
    fun preferencesSaveFailed(state: ChannelStateV2, message: String): ChannelReductionV2 {
        val sourceId = state.selectedSourceId
        val next = state.copy(preferencesError = message)
        return if (sourceId == null) {
            next.reduction()
        } else {
            next.reduction(ChannelForumEffectV2.ReloadPreferences(sourceId))
        }
    }

    /** Dismiss of the preference banner; the reload already happened when the write failed. */
    fun dismissPreferencesError(state: ChannelStateV2): ChannelReductionV2 =
        state.copy(preferencesError = null).reduction()

    fun togglePin(state: ChannelStateV2, channelId: String): ChannelReductionV2 {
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
        return next.reduction(ChannelForumEffectV2.PersistPin(sourceId, channelId, pinned))
    }
}
