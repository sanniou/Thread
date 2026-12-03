package ai.saniou.thread.v2.channels

/**
 * Pure Channels reducer. Performs no I/O: every repository read is returned as a
 * [ChannelEffectV2] so tests can assert the state and the request together.
 */
object ChannelReducerV2 {

    fun reduce(state: ChannelStateV2, event: ChannelEventV2): ChannelReductionV2 = when (event) {
        is ChannelEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is ChannelEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        is ChannelEventV2.ChannelsObserved -> onChannelsObserved(state, event)
        is ChannelEventV2.ChannelsObserveFailed -> onObserveFailed(state, event)
        ChannelEventV2.Refresh -> refreshCatalog(state)
        is ChannelEventV2.ChannelsRefreshFinished -> onRefreshFinished(state, event.sourceId)
        is ChannelEventV2.ChannelsRefreshFailed -> onRefreshFailed(state, event)
        is ChannelEventV2.ToggleGroup -> onToggleGroup(state, event.groupId)
        is ChannelEventV2.ToggleChannelChildren -> onToggleChannelChildren(state, event.channelId)
        is ChannelEventV2.SelectChannel -> onSelectChannel(state, event.channelId)
        ChannelEventV2.ShowChannelList -> state.copy(mobileShowsTopics = false).reduction()
        is ChannelEventV2.FilterChanged -> state.copy(filter = event.query).reduction()
        ChannelEventV2.RefreshTopics -> refreshTopics(state)
        ChannelEventV2.LoadMore -> onLoadMore(state)
        ChannelEventV2.Retry -> if (state.selectedChannelId != null) {
            refreshTopics(state)
        } else {
            refreshCatalog(state)
        }

        is ChannelEventV2.TopicsLoaded -> onTopicsLoaded(state, event)
        is ChannelEventV2.TopicsFailed -> onTopicsFailed(state, event)
        ChannelEventV2.DismissBanner -> state.copy(
            bannerMessage = null,
            loadMoreError = null,
        ).reduction()

        is ChannelEventV2.OpenTopic -> onOpenTopic(state, event.topicId)
        is ChannelEventV2.OpenChannelDetail -> onOpenChannelDetail(state, event.channelId)
        ChannelEventV2.CloseChannelDetail -> state.withoutDetail().reduction()

        ChannelEventV2.RetryChannelDetail -> onRetryChannelDetail(state)
        is ChannelEventV2.ChannelDetailLoaded -> onChannelDetailLoaded(state, event)
        is ChannelEventV2.ChannelDetailFailed -> onChannelDetailFailed(state, event)
        is ChannelEventV2.OpenChannelDetailThread -> onOpenChannelDetailThread(state, event)
    }

    private fun onSourcesLoaded(
        state: ChannelStateV2,
        event: ChannelEventV2.SourcesLoaded,
    ): ChannelReductionV2 {
        val availableIds = event.sources.mapTo(HashSet()) { it.id }
        val chosen = event.preferredSourceId?.takeIf { it in availableIds }
            ?: state.selectedSourceId?.takeIf { it in availableIds }
            ?: event.sources.firstOrNull()?.id
        val sourceChanged = chosen != state.selectedSourceId
        val next = if (sourceChanged) {
            state.resetForSource(chosen).copy(sources = event.sources)
        } else {
            state.copy(sources = event.sources)
        }
        if (chosen == null) {
            return next.copy(
                catalogPhase = ChannelCatalogPhaseV2.Ready,
                catalogError = null,
            ).reduction()
        }
        val needsObserve = sourceChanged ||
            (next.groups.isEmpty() && next.catalogPhase == ChannelCatalogPhaseV2.Loading)
        return next.reduction(needsObserve.thenObserve(chosen))
    }

    private fun onSelectSource(state: ChannelStateV2, sourceId: String): ChannelReductionV2 {
        if (sourceId == state.selectedSourceId) return state.reduction()
        if (state.sources.none { it.id == sourceId }) return state.reduction()
        return state.resetForSource(sourceId)
            .reduction(ChannelEffectV2.ObserveChannels(sourceId))
    }

    private fun onChannelsObserved(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelsObserved,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()

        val groups = event.channels.toChannelGroupsV2()
        val withGroups = state.copy(groups = groups)
        val knownGroupIds = state.groups.mapTo(HashSet()) { it.id }
        val expandedGroups = if (knownGroupIds.isEmpty()) {
            groups.mapTo(HashSet()) { it.id }
        } else {
            // Keep user choices, but a group seen for the first time starts expanded.
            state.expandedGroupIds + groups.map { it.id }.filterNot { it in knownGroupIds }
        }
        val selected = state.selectedChannelId?.let(withGroups::channel)
        val lostSelection = state.selectedChannelId != null && selected == null
        val autoRefresh = event.channels.isEmpty() && !state.autoRefreshTried

        val base = if (lostSelection) state.withoutDetail() else state
        val next = base.copy(
            groups = groups,
            expandedGroupIds = expandedGroups,
            expandedChannelIds = state.expandedChannelIds
                .filterTo(HashSet()) { id -> withGroups.channel(id) != null },
            selectedChannelId = selected?.id,
            topics = if (lostSelection) emptyList() else base.topics,
            topicsPhase = if (lostSelection) ChannelTopicsPhaseV2.Idle else base.topicsPhase,
            topicsError = if (lostSelection) null else base.topicsError,
            cursor = if (lostSelection) null else base.cursor,
            hasMore = if (lostSelection) false else base.hasMore,
            mobileShowsTopics = base.mobileShowsTopics && selected != null,
            catalogPhase = ChannelCatalogPhaseV2.Ready,
            catalogError = null,
            autoRefreshTried = state.autoRefreshTried || event.channels.isEmpty(),
        )
        val sourceId = event.sourceId
        return if (autoRefresh) {
            next.reduction(ChannelEffectV2.RefreshChannels(sourceId))
        } else {
            next.reduction()
        }
    }

    private fun onObserveFailed(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelsObserveFailed,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return if (state.groups.isEmpty()) {
            state.copy(
                catalogPhase = ChannelCatalogPhaseV2.Error,
                catalogError = event.message,
            ).reduction()
        } else {
            state.copy(
                catalogPhase = ChannelCatalogPhaseV2.Ready,
                bannerMessage = event.message,
            ).reduction()
        }
    }

    private fun refreshCatalog(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            catalogPhase = ChannelCatalogPhaseV2.Refreshing,
            catalogError = null,
            bannerMessage = null,
            autoRefreshTried = true,
        )
        return next.reduction(ChannelEffectV2.RefreshChannels(sourceId))
    }

    private fun onRefreshFinished(state: ChannelStateV2, sourceId: String): ChannelReductionV2 {
        if (sourceId != state.selectedSourceId) return state.reduction()
        if (state.catalogPhase != ChannelCatalogPhaseV2.Refreshing) return state.reduction()
        return state.copy(catalogPhase = ChannelCatalogPhaseV2.Ready).reduction()
    }

    private fun onRefreshFailed(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelsRefreshFailed,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return if (state.groups.isEmpty()) {
            state.copy(
                catalogPhase = ChannelCatalogPhaseV2.Error,
                catalogError = event.message,
            ).reduction()
        } else {
            // Refresh failure is never destructive: cached groups stay on screen.
            state.copy(
                catalogPhase = ChannelCatalogPhaseV2.Ready,
                bannerMessage = event.message,
            ).reduction()
        }
    }

    private fun onToggleGroup(state: ChannelStateV2, groupId: String): ChannelReductionV2 {
        if (state.group(groupId) == null) return state.reduction()
        val expanded = state.expandedGroupIds.toggle(groupId)
        return state.copy(expandedGroupIds = expanded).reduction()
    }

    private fun onToggleChannelChildren(
        state: ChannelStateV2,
        channelId: String,
    ): ChannelReductionV2 {
        val channel = state.channel(channelId) ?: return state.reduction()
        if (!channel.hasChildren) return state.reduction()
        return state.copy(
            expandedChannelIds = state.expandedChannelIds.toggle(channelId),
        ).reduction()
    }

    private fun onSelectChannel(state: ChannelStateV2, channelId: String): ChannelReductionV2 {
        val channel = state.channel(channelId) ?: return state.reduction()
        val same = state.selectedChannelId == channel.id
        val alreadyLoading = state.topicsPhase == ChannelTopicsPhaseV2.Loading
        val shouldLoad = !same || (state.topics.isEmpty() && !alreadyLoading)
        // Moving the selection closes the previous channel's detail sheet; a
        // same-channel reload keeps it, because its payload still belongs here.
        val base = if (same) state else state.withoutDetail()
        if (!shouldLoad) {
            return base.copy(
                selectedChannelId = channel.id,
                mobileShowsTopics = true,
            ).reduction()
        }
        val next = base.copy(
            selectedChannelId = channel.id,
            mobileShowsTopics = true,
            topics = if (same) state.topics else emptyList(),
            topicsPhase = if (same && state.topics.isNotEmpty()) {
                state.topicsPhase
            } else {
                ChannelTopicsPhaseV2.Loading
            },
            topicsError = null,
            loadMoreError = null,
            cursor = if (same) state.cursor else null,
            hasMore = if (same) state.hasMore else false,
        )
        val sourceId = state.selectedSourceId ?: return next.reduction()
        return next.reduction(
            ChannelEffectV2.LoadTopics(
                sourceId = sourceId,
                channelId = channel.id,
                cursor = null,
                append = false,
            ),
        )
    }

    private fun refreshTopics(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val next = state.copy(
            topicsPhase = if (state.topics.isEmpty()) {
                ChannelTopicsPhaseV2.Loading
            } else {
                ChannelTopicsPhaseV2.Refreshing
            },
            topicsError = null,
            loadMoreError = null,
            bannerMessage = null,
        )
        return next.reduction(
            ChannelEffectV2.LoadTopics(
                sourceId = sourceId,
                channelId = channelId,
                cursor = null,
                append = false,
            ),
        )
    }

    private fun onLoadMore(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val cursor = state.cursor ?: return state.reduction()
        if (!state.hasMore || state.topics.isEmpty()) return state.reduction()
        if (state.topicsPhase == ChannelTopicsPhaseV2.Loading ||
            state.topicsPhase == ChannelTopicsPhaseV2.Refreshing ||
            state.topicsPhase == ChannelTopicsPhaseV2.LoadingMore
        ) {
            return state.reduction()
        }
        val next = state.copy(
            topicsPhase = ChannelTopicsPhaseV2.LoadingMore,
            loadMoreError = null,
        )
        return next.reduction(
            ChannelEffectV2.LoadTopics(
                sourceId = sourceId,
                channelId = channelId,
                cursor = cursor,
                append = true,
            ),
        )
    }

    private fun onTopicsLoaded(
        state: ChannelStateV2,
        event: ChannelEventV2.TopicsLoaded,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()

        if (event.append) {
            val known = state.topics.mapTo(HashSet()) { it.id }
            val merged = state.topics + event.page.items.filter { known.add(it.id) }
            return state.copy(
                topics = merged,
                cursor = event.page.nextCursor,
                hasMore = event.page.nextCursor != null,
                topicsPhase = ChannelTopicsPhaseV2.Ready,
                loadMoreError = null,
            ).reduction()
        }

        return state.copy(
            topics = event.page.items,
            cursor = event.page.nextCursor,
            hasMore = event.page.nextCursor != null,
            topicsPhase = ChannelTopicsPhaseV2.Ready,
            topicsError = null,
            loadMoreError = null,
            bannerMessage = null,
        ).reduction()
    }

    private fun onTopicsFailed(
        state: ChannelStateV2,
        event: ChannelEventV2.TopicsFailed,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()

        val next = when {
            event.append -> state.copy(
                topicsPhase = ChannelTopicsPhaseV2.Ready,
                loadMoreError = event.message,
            )

            state.topics.isEmpty() -> state.copy(
                topicsPhase = ChannelTopicsPhaseV2.Ready,
                topicsError = event.message,
            )

            else -> state.copy(
                topicsPhase = ChannelTopicsPhaseV2.Ready,
                bannerMessage = event.message,
            )
        }
        return next.reduction()
    }

    private fun onOpenTopic(state: ChannelStateV2, topicId: String): ChannelReductionV2 {
        val topic = state.topic(topicId) ?: return state.reduction()
        return state.reduction(ChannelEffectV2.OpenThread(topic))
    }

    private fun onOpenChannelDetail(
        state: ChannelStateV2,
        channelId: String,
    ): ChannelReductionV2 {
        val channel = state.channel(channelId) ?: return state.reduction()
        if (state.selectedChannelId != channel.id) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (state.selectedSource?.supportsForumDetail != true) return state.reduction()
        // Reopening the ready sheet for the same channel must not refetch.
        if (state.detailChannelId == channel.id &&
            state.detailPhase == ChannelDetailPhaseV2.Ready
        ) {
            return state.reduction()
        }
        val next = state.copy(
            detailChannelId = channel.id,
            detail = null,
            detailPhase = ChannelDetailPhaseV2.Loading,
            detailError = null,
        )
        return next.reduction(ChannelEffectV2.LoadChannelDetail(sourceId, channel.id))
    }

    private fun onRetryChannelDetail(state: ChannelStateV2): ChannelReductionV2 {
        val channelId = state.detailChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (state.detailPhase == ChannelDetailPhaseV2.Loading) return state.reduction()
        val next = state.copy(
            detail = null,
            detailPhase = ChannelDetailPhaseV2.Loading,
            detailError = null,
        )
        return next.reduction(ChannelEffectV2.LoadChannelDetail(sourceId, channelId))
    }

    private fun onChannelDetailLoaded(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelDetailLoaded,
    ): ChannelReductionV2 {
        if (event.channelId != state.detailChannelId) return state.reduction()
        return state.copy(
            detail = event.detail,
            detailPhase = ChannelDetailPhaseV2.Ready,
            detailError = null,
        ).reduction()
    }

    private fun onChannelDetailFailed(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelDetailFailed,
    ): ChannelReductionV2 {
        if (event.channelId != state.detailChannelId) return state.reduction()
        if (state.detailPhase != ChannelDetailPhaseV2.Loading) return state.reduction()
        return state.copy(
            detail = null,
            detailPhase = ChannelDetailPhaseV2.Error,
            detailError = event.message,
        ).reduction()
    }

    private fun onOpenChannelDetailThread(
        state: ChannelStateV2,
        event: ChannelEventV2.OpenChannelDetailThread,
    ): ChannelReductionV2 {
        val topic = state.detailTopic(event.topicId) ?: return state.reduction()
        return state.reduction(ChannelEffectV2.OpenThread(topic))
    }

    private fun ChannelStateV2.resetForSource(sourceId: String?): ChannelStateV2 =
        withoutDetail().copy(
            selectedSourceId = sourceId,
            groups = emptyList(),
            expandedGroupIds = emptySet(),
            expandedChannelIds = emptySet(),
            selectedChannelId = null,
            filter = "",
            catalogPhase = if (sourceId == null) {
                ChannelCatalogPhaseV2.Ready
            } else {
                ChannelCatalogPhaseV2.Loading
            },
            catalogError = null,
            topics = emptyList(),
            topicsPhase = ChannelTopicsPhaseV2.Idle,
            topicsError = null,
            loadMoreError = null,
            bannerMessage = null,
            cursor = null,
            hasMore = false,
            mobileShowsTopics = false,
            autoRefreshTried = false,
        )
}

private fun ChannelStateV2.reduction(vararg effects: ChannelEffectV2): ChannelReductionV2 =
    ChannelReductionV2(this, effects.toList())

private fun Set<String>.toggle(id: String): Set<String> =
    if (id in this) this - id else this + id

/** Closes the forum-detail sheet without touching catalog or topic state. */
private fun ChannelStateV2.withoutDetail(): ChannelStateV2 = copy(
    detailChannelId = null,
    detail = null,
    detailPhase = ChannelDetailPhaseV2.Idle,
    detailError = null,
)

private fun Boolean.thenObserve(sourceId: String): List<ChannelEffectV2> =
    if (this) listOf(ChannelEffectV2.ObserveChannels(sourceId)) else emptyList()

private fun ChannelStateV2.reduction(effects: List<ChannelEffectV2>): ChannelReductionV2 =
    ChannelReductionV2(this, effects)
