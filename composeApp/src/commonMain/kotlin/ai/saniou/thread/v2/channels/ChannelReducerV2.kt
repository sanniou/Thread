package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
import ai.saniou.coreui.v2.patterns.threadFocusReconcileV2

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
        is ChannelEventV2.SelectChannelById -> onSelectChannelById(state, event.channelId)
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
            followError = null,
        ).reduction()

        is ChannelEventV2.OpenTopic -> onOpenTopic(state, event.topicId)
        ChannelEventV2.FocusTopicNext -> state.moveTopicFocus(1)
        ChannelEventV2.FocusTopicPrevious -> state.moveTopicFocus(-1)
        ChannelEventV2.FocusTopicFirst -> state.copy(
            focusedTopicId = threadFocusEdgeV2(state.topics.map { it.id }, last = false),
        ).reduction()
        ChannelEventV2.FocusTopicLast -> state.copy(
            focusedTopicId = threadFocusEdgeV2(state.topics.map { it.id }, last = true),
        ).reduction()
        ChannelEventV2.OpenFocusedTopic -> {
            val topicId = state.focusedTopicId
                ?.let { id -> state.topics.firstOrNull { it.id == id }?.topicId }
            if (topicId == null) state.reduction() else onOpenTopic(state, topicId)
        }
        is ChannelEventV2.OpenChannelDetail ->
            ChannelDetailReducerV2.open(state, event.channelId)
        ChannelEventV2.CloseChannelDetail -> state.withoutDetail().reduction()

        ChannelEventV2.RetryChannelDetail -> ChannelDetailReducerV2.retry(state)
        is ChannelEventV2.ChannelDetailLoaded -> ChannelDetailReducerV2.loaded(state, event)
        is ChannelEventV2.ChannelDetailFailed -> ChannelDetailReducerV2.failed(state, event)
        is ChannelEventV2.OpenChannelDetailThread ->
            ChannelDetailReducerV2.openThread(state, event)

        is ChannelEventV2.ToggleChannelFollow -> ChannelFollowReducerV2.toggle(state, event.channelId)
        ChannelEventV2.ConfirmChannelFollow -> ChannelFollowReducerV2.confirm(state)
        ChannelEventV2.CancelChannelFollow -> ChannelFollowReducerV2.cancel(state)
        is ChannelEventV2.ChannelFollowSucceeded -> ChannelFollowReducerV2.succeeded(state, event)
        is ChannelEventV2.ChannelFollowFailed -> ChannelFollowReducerV2.failed(state, event)

        is ChannelEventV2.ShareChannel -> onShareChannel(state, event.channelId)
        is ChannelEventV2.ShareChannelFinished -> state.copy(
            bannerMessage = event.message,
        ).reduction()

        ChannelEventV2.OpenTopicHubs -> ChannelTopicHubReducerV2.open(state)
        ChannelEventV2.CloseTopicHubs -> state.copy(topicHubPicker = null).reduction()
        is ChannelEventV2.TopicHubsLoaded -> ChannelTopicHubReducerV2.loaded(state, event)
        is ChannelEventV2.TopicHubsFailed -> ChannelTopicHubReducerV2.failed(state, event)
        is ChannelEventV2.OpenTopicHub -> ChannelTopicHubReducerV2.openHub(state, event)

        is ChannelEventV2.SearchQueryChanged -> ChannelSearchReducerV2.onQueryChanged(state, event)
        ChannelEventV2.SubmitSearch -> ChannelSearchReducerV2.onSubmit(state)
        ChannelEventV2.ClearSearch -> ChannelSearchReducerV2.onClear(state)
        ChannelEventV2.LoadMoreSearch -> ChannelSearchReducerV2.onLoadMore(state)
        is ChannelEventV2.SearchLoaded -> ChannelSearchReducerV2.onLoaded(state, event)
        is ChannelEventV2.SearchFailed -> ChannelSearchReducerV2.onFailed(state, event)

        is ChannelForumEventV2 -> ChannelForumReducerV2.reduce(state, event)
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
        // A route named a channel before the catalog existed; now that the catalog is
        // here, honour it. `pendingChannelId` is consumed once so a later catalog
        // refresh does not drag the reader back to the linked board.
        val pending = state.pendingChannelId?.takeIf { withGroups.channel(it) != null }
        val next = base.copy(
            pendingChannelId = if (pending == null) state.pendingChannelId else null,
            groups = groups,
            expandedGroupIds = expandedGroups,
            expandedChannelIds = state.expandedChannelIds
                .filterTo(HashSet()) { id -> withGroups.channel(id) != null },
            selectedChannelId = pending ?: selected?.id,
            topics = if (lostSelection || pending != null) emptyList() else base.topics,
            topicsPhase = if (lostSelection || pending != null) {
                ChannelTopicsPhaseV2.Idle
            } else {
                base.topicsPhase
            },
            topicsError = if (lostSelection) null else base.topicsError,
            nextToken = if (lostSelection) null else base.nextToken,
            hasMore = if (lostSelection) false else base.hasMore,
            totalItems = if (lostSelection) null else base.totalItems,
            totalPages = if (lostSelection) null else base.totalPages,
            mobileShowsTopics = (base.mobileShowsTopics && selected != null) ||
                (pending != null && base.mobileShowsTopics),
            catalogPhase = ChannelCatalogPhaseV2.Ready,
            catalogError = null,
            autoRefreshTried = state.autoRefreshTried || event.channels.isEmpty(),
        )
        val sourceId = event.sourceId
        // The linked board is now known: load its topics here, because the selection
        // arrived without a `SelectChannel` event to trigger the read.
        val linked = pending?.let { channelId ->
            next.copy(topicsPhase = ChannelTopicsPhaseV2.Loading)
                .reduction(
                    ChannelEffectV2.LoadTopics(
                        sourceId = sourceId,
                        channelId = channelId,
                        token = null,
                        append = false,
                    ),
                )
        }
        return when {
            linked != null -> linked
            autoRefresh -> next.reduction(ChannelEffectV2.RefreshChannels(sourceId))
            else -> next.reduction()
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

    /**
     * Shares the board's canonical URL, refusing a board the source cannot address.
     *
     * The refusal is silent on purpose: the header never renders the entry for such a board
     * ([ChannelStateV2.selectedChannelShareUrl] is null), so reaching here means a stale
     * event, and a banner about a control that is not on screen would be noise.
     */
    private fun onShareChannel(state: ChannelStateV2, channelId: String): ChannelReductionV2 {
        val channel = state.channel(channelId) ?: return state.reduction()
        val link = state.shareUrlFor(channel) ?: return state.reduction()
        return state.reduction(
            ChannelEffectV2.ShareChannel(title = channel.title, link = link),
        )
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

    /**
     * Route-driven selection.
     *
     * The id may arrive before the catalog does, so an unknown id is *remembered*, not
     * dropped: dropping it would open a deep link on a board-less page and the reader
     * would have to find the board by hand. When the catalog later proves the id exists,
     * [onChannelsObserved] selects it.
     */
    private fun onSelectChannelById(state: ChannelStateV2, channelId: String): ChannelReductionV2 {
        if (channelId.isBlank()) return state.reduction()
        if (state.channel(channelId) == null) {
            return state.copy(pendingChannelId = channelId).reduction()
        }
        return onSelectChannel(state, channelId).let { reduction ->
            // Clear the pending id either way: the route's request is now satisfied.
            reduction.copy(state = reduction.state.copy(pendingChannelId = null))
        }
    }

    private fun onSelectChannel(state: ChannelStateV2, channelId: String): ChannelReductionV2 {
        val channel = state.channel(channelId) ?: return state.reduction()
        val same = state.selectedChannelId == channel.id
        val alreadyLoading = state.topicsPhase == ChannelTopicsPhaseV2.Loading
        val shouldLoad = !same || (state.topics.isEmpty() && !alreadyLoading)
        // Moving the selection closes the previous channel's detail sheet; a
        // same-channel reload keeps it, because its payload still belongs here.
        val base = if (same) {
            state
        } else {
            state.withoutDetail().copy(forums = state.forums.forChannelSelection(channelId))
        }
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
            nextToken = if (same) state.nextToken else null,
            hasMore = if (same) state.hasMore else false,
            totalItems = if (same) state.totalItems else null,
            totalPages = if (same) state.totalPages else null,
        )
        val sourceId = state.selectedSourceId ?: return next.reduction()
        return next.reduction(
            ChannelEffectV2.LoadTopics(
                sourceId = sourceId,
                channelId = channel.id,
                token = null,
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
                token = null,
                append = false,
            ),
        )
    }

    private fun onLoadMore(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val token = state.nextToken ?: return state.reduction()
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
                token = token,
                append = true,
            ),
        )
    }

    private fun ChannelStateV2.moveTopicFocus(delta: Int): ChannelReductionV2 = copy(
        focusedTopicId = threadFocusMoveV2(topics.map { it.id }, focusedTopicId, delta),
    ).reduction()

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
                focusedTopicId = threadFocusReconcileV2(
                    merged.map { it.id },
                    state.focusedTopicId,
                    state.topics.indexOfFirst { it.id == state.focusedTopicId },
                ),
                nextToken = event.page.nextToken,
                hasMore = event.page.hasMore,
                totalItems = event.page.totalItems,
                totalPages = event.page.totalPages,
                topicsPhase = ChannelTopicsPhaseV2.Ready,
                loadMoreError = null,
            ).reduction()
        }

        return state.copy(
            topics = event.page.items,
            focusedTopicId = threadFocusReconcileV2(
                event.page.items.map { it.id },
                state.focusedTopicId,
                state.topics.indexOfFirst { it.id == state.focusedTopicId },
            ),
            nextToken = event.page.nextToken,
            hasMore = event.page.hasMore,
            totalItems = event.page.totalItems,
            totalPages = event.page.totalPages,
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

        if (event.append && event.staleToken) {
            val reset = state.copy(
                topics = emptyList(),
                nextToken = null,
                hasMore = true,
                totalItems = null,
                totalPages = null,
                topicsPhase = ChannelTopicsPhaseV2.Loading,
                loadMoreError = null,
                bannerMessage = "分页已过期，正在从第一页重新加载",
            )
            val sourceId = state.selectedSourceId
            return reset.reduction(
                ChannelEffectV2.LoadTopics(
                    sourceId = sourceId,
                    channelId = event.channelId,
                    token = null,
                    append = false,
                ),
            )
        }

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
            nextToken = null,
            hasMore = false,
            totalItems = null,
            totalPages = null,
            mobileShowsTopics = false,
            autoRefreshTried = false,
            followPendingChannelId = null,
            followConfirmChannelId = null,
            followError = null,
            topicHubPicker = null,
            forums = ChannelForumsStateV2(),
        )
}

internal fun ChannelStateV2.reduction(vararg effects: ChannelEffectV2): ChannelReductionV2 =
    ChannelReductionV2(this, effects.toList())

private fun Set<String>.toggle(id: String): Set<String> =
    if (id in this) this - id else this + id

/** Closes the forum-detail sheet without touching catalog or topic state. */
private fun ChannelStateV2.withoutDetail(): ChannelStateV2 = copy(
    detailChannelId = null,
    detail = null,
    detailPhase = ChannelDetailPhaseV2.Idle,
    detailError = null,
    followConfirmChannelId = null,
    followError = null,
)

private fun Boolean.thenObserve(sourceId: String): List<ChannelEffectV2> =
    if (this) listOf(ChannelEffectV2.ObserveChannels(sourceId)) else emptyList()

internal fun ChannelStateV2.reduction(effects: List<ChannelEffectV2>): ChannelReductionV2 =
    ChannelReductionV2(this, effects)
