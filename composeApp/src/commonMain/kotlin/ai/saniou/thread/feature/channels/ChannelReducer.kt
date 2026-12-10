package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.patterns.threadFocusEdge
import ai.saniou.coreui.components.patterns.threadFocusMove
import ai.saniou.coreui.components.patterns.threadFocusReconcile

/**
 * Pure Channels reducer. Performs no I/O: every repository read is returned as a
 * [ChannelEffect] so tests can assert the state and the request together.
 */
object ChannelReducer {

    fun reduce(state: ChannelState, event: ChannelEvent): ChannelReduction = when (event) {
        is ChannelEvent.SourcesLoaded -> onSourcesLoaded(state, event)
        is ChannelEvent.SelectSource -> onSelectSource(state, event.sourceId)
        is ChannelEvent.ChannelsObserved -> onChannelsObserved(state, event)
        is ChannelEvent.ChannelsObserveFailed -> onObserveFailed(state, event)
        ChannelEvent.Refresh -> refreshCatalog(state)
        is ChannelEvent.ChannelsRefreshFinished -> onRefreshFinished(state, event.sourceId)
        is ChannelEvent.ChannelsRefreshFailed -> onRefreshFailed(state, event)
        is ChannelEvent.ToggleGroup -> onToggleGroup(state, event.groupId)
        is ChannelEvent.ToggleChannelChildren -> onToggleChannelChildren(state, event.channelId)
        is ChannelEvent.SelectChannel -> onSelectChannel(state, event.channelId)
        is ChannelEvent.SelectChannelById -> onSelectChannelById(state, event.channelId)
        ChannelEvent.ShowChannelList -> state.copy(mobileShowsTopics = false).reduction()
        is ChannelEvent.FilterChanged -> state.copy(filter = event.query).reduction()
        ChannelEvent.RefreshTopics -> refreshTopics(state)
        ChannelEvent.LoadMore -> onLoadMore(state)
        ChannelEvent.Retry -> if (state.selectedChannelId != null) {
            refreshTopics(state)
        } else {
            refreshCatalog(state)
        }

        is ChannelEvent.TopicsLoaded -> onTopicsLoaded(state, event)
        is ChannelEvent.TopicsFailed -> onTopicsFailed(state, event)
        ChannelEvent.DismissBanner -> state.copy(
            bannerMessage = null,
            loadMoreError = null,
            followError = null,
        ).reduction()

        is ChannelEvent.OpenTopic -> onOpenTopic(state, event.topicId)
        ChannelEvent.FocusTopicNext -> state.moveTopicFocus(1)
        ChannelEvent.FocusTopicPrevious -> state.moveTopicFocus(-1)
        ChannelEvent.FocusTopicFirst -> state.copy(
            focusedTopicId = threadFocusEdge(state.topics.map { it.id }, last = false),
        ).reduction()
        ChannelEvent.FocusTopicLast -> state.copy(
            focusedTopicId = threadFocusEdge(state.topics.map { it.id }, last = true),
        ).reduction()
        ChannelEvent.OpenFocusedTopic -> {
            val topicId = state.focusedTopicId
                ?.let { id -> state.topics.firstOrNull { it.id == id }?.topicId }
            if (topicId == null) state.reduction() else onOpenTopic(state, topicId)
        }
        is ChannelEvent.OpenChannelDetail ->
            ChannelDetailReducer.open(state, event.channelId)
        ChannelEvent.CloseChannelDetail -> state.withoutDetail().reduction()

        ChannelEvent.RetryChannelDetail -> ChannelDetailReducer.retry(state)
        is ChannelEvent.ChannelDetailLoaded -> ChannelDetailReducer.loaded(state, event)
        is ChannelEvent.ChannelDetailFailed -> ChannelDetailReducer.failed(state, event)
        is ChannelEvent.OpenChannelDetailThread ->
            ChannelDetailReducer.openThread(state, event)

        is ChannelEvent.ToggleChannelFollow -> ChannelFollowReducer.toggle(state, event.channelId)
        is ChannelEvent.MoveChannelFavorite ->
            ChannelFollowReducer.moveFavorite(state, event.channelId, event.up)
        ChannelEvent.ConfirmChannelFollow -> ChannelFollowReducer.confirm(state)
        ChannelEvent.CancelChannelFollow -> ChannelFollowReducer.cancel(state)
        is ChannelEvent.ChannelFollowSucceeded -> ChannelFollowReducer.succeeded(state, event)
        is ChannelEvent.ChannelFollowFailed -> ChannelFollowReducer.failed(state, event)

        is ChannelEvent.ShareChannel -> onShareChannel(state, event.channelId)
        is ChannelEvent.ShareChannelFinished -> state.copy(
            bannerMessage = event.message,
        ).reduction()

        ChannelEvent.OpenTopicHubs -> ChannelTopicHubReducer.open(state)
        ChannelEvent.CloseTopicHubs -> state.copy(topicHubPicker = null).reduction()
        is ChannelEvent.TopicHubsLoaded -> ChannelTopicHubReducer.loaded(state, event)
        is ChannelEvent.TopicHubsFailed -> ChannelTopicHubReducer.failed(state, event)
        is ChannelEvent.OpenTopicHub -> ChannelTopicHubReducer.openHub(state, event)

        is ChannelEvent.SearchQueryChanged -> ChannelSearchReducer.onQueryChanged(state, event)
        ChannelEvent.SubmitSearch -> ChannelSearchReducer.onSubmit(state)
        ChannelEvent.ClearSearch -> ChannelSearchReducer.onClear(state)
        ChannelEvent.LoadMoreSearch -> ChannelSearchReducer.onLoadMore(state)
        is ChannelEvent.SearchLoaded -> ChannelSearchReducer.onLoaded(state, event)
        is ChannelEvent.SearchFailed -> ChannelSearchReducer.onFailed(state, event)

        is ChannelForumEvent -> ChannelForumReducer.reduce(state, event)
    }

    private fun onSourcesLoaded(
        state: ChannelState,
        event: ChannelEvent.SourcesLoaded,
    ): ChannelReduction {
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
                catalogPhase = ChannelCatalogPhase.Ready,
                catalogError = null,
            ).reduction()
        }
        val needsObserve = sourceChanged ||
            (next.groups.isEmpty() && next.catalogPhase == ChannelCatalogPhase.Loading)
        return next.reduction(needsObserve.thenObserve(chosen))
    }

    private fun onSelectSource(state: ChannelState, sourceId: String): ChannelReduction {
        if (sourceId == state.selectedSourceId) return state.reduction()
        if (state.sources.none { it.id == sourceId }) return state.reduction()
        return state.resetForSource(sourceId)
            .reduction(ChannelEffect.ObserveChannels(sourceId))
    }

    private fun onChannelsObserved(
        state: ChannelState,
        event: ChannelEvent.ChannelsObserved,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()

        val groups = event.channels.toChannelGroups()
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
                ChannelTopicsPhase.Idle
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
            catalogPhase = ChannelCatalogPhase.Ready,
            catalogError = null,
            autoRefreshTried = state.autoRefreshTried || event.channels.isEmpty(),
        )
        val sourceId = event.sourceId
        // The linked board is now known: load its topics here, because the selection
        // arrived without a `SelectChannel` event to trigger the read.
        val linked = pending?.let { channelId ->
            next.copy(topicsPhase = ChannelTopicsPhase.Loading)
                .reduction(
                    ChannelEffect.LoadTopics(
                        sourceId = sourceId,
                        channelId = channelId,
                        token = null,
                        append = false,
                    ),
                )
        }
        return when {
            linked != null -> linked
            autoRefresh -> next.reduction(ChannelEffect.RefreshChannels(sourceId))
            else -> next.reduction()
        }
    }

    private fun onObserveFailed(
        state: ChannelState,
        event: ChannelEvent.ChannelsObserveFailed,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return if (state.groups.isEmpty()) {
            state.copy(
                catalogPhase = ChannelCatalogPhase.Error,
                catalogError = event.message,
            ).reduction()
        } else {
            state.copy(
                catalogPhase = ChannelCatalogPhase.Ready,
                bannerMessage = event.message,
            ).reduction()
        }
    }

    private fun refreshCatalog(state: ChannelState): ChannelReduction {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            catalogPhase = ChannelCatalogPhase.Refreshing,
            catalogError = null,
            bannerMessage = null,
            autoRefreshTried = true,
        )
        return next.reduction(ChannelEffect.RefreshChannels(sourceId))
    }

    private fun onRefreshFinished(state: ChannelState, sourceId: String): ChannelReduction {
        if (sourceId != state.selectedSourceId) return state.reduction()
        if (state.catalogPhase != ChannelCatalogPhase.Refreshing) return state.reduction()
        return state.copy(catalogPhase = ChannelCatalogPhase.Ready).reduction()
    }

    private fun onRefreshFailed(
        state: ChannelState,
        event: ChannelEvent.ChannelsRefreshFailed,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        return if (state.groups.isEmpty()) {
            state.copy(
                catalogPhase = ChannelCatalogPhase.Error,
                catalogError = event.message,
            ).reduction()
        } else {
            // Refresh failure is never destructive: cached groups stay on screen.
            state.copy(
                catalogPhase = ChannelCatalogPhase.Ready,
                bannerMessage = event.message,
            ).reduction()
        }
    }

    private fun onToggleGroup(state: ChannelState, groupId: String): ChannelReduction {
        if (state.group(groupId) == null) return state.reduction()
        val expanded = state.expandedGroupIds.toggle(groupId)
        return state.copy(expandedGroupIds = expanded).reduction()
    }

    /**
     * Shares the board's canonical URL, refusing a board the source cannot address.
     *
     * The refusal is silent on purpose: the header never renders the entry for such a board
     * ([ChannelState.selectedChannelShareUrl] is null), so reaching here means a stale
     * event, and a banner about a control that is not on screen would be noise.
     */
    private fun onShareChannel(state: ChannelState, channelId: String): ChannelReduction {
        val channel = state.channel(channelId) ?: return state.reduction()
        val link = state.shareUrlFor(channel) ?: return state.reduction()
        return state.reduction(
            ChannelEffect.ShareChannel(title = channel.title, link = link),
        )
    }

    private fun onToggleChannelChildren(
        state: ChannelState,
        channelId: String,
    ): ChannelReduction {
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
    private fun onSelectChannelById(state: ChannelState, channelId: String): ChannelReduction {
        if (channelId.isBlank()) return state.reduction()
        if (state.channel(channelId) == null) {
            return state.copy(pendingChannelId = channelId).reduction()
        }
        return onSelectChannel(state, channelId).let { reduction ->
            // Clear the pending id either way: the route's request is now satisfied.
            reduction.copy(state = reduction.state.copy(pendingChannelId = null))
        }
    }

    private fun onSelectChannel(state: ChannelState, channelId: String): ChannelReduction {
        val channel = state.channel(channelId) ?: return state.reduction()
        val same = state.selectedChannelId == channel.id
        val alreadyLoading = state.topicsPhase == ChannelTopicsPhase.Loading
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
                ChannelTopicsPhase.Loading
            },
            topicsError = null,
            loadMoreError = null,
            nextToken = if (same) state.nextToken else null,
            hasMore = if (same) state.hasMore else false,
            totalItems = if (same) state.totalItems else null,
            totalPages = if (same) state.totalPages else null,
            blockedCount = if (same) state.blockedCount else 0,
        )
        val sourceId = state.selectedSourceId ?: return next.reduction()
        return next.reduction(
            ChannelEffect.LoadTopics(
                sourceId = sourceId,
                channelId = channel.id,
                token = null,
                append = false,
            ),
        )
    }

    private fun refreshTopics(state: ChannelState): ChannelReduction {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val next = state.copy(
            topicsPhase = if (state.topics.isEmpty()) {
                ChannelTopicsPhase.Loading
            } else {
                ChannelTopicsPhase.Refreshing
            },
            topicsError = null,
            loadMoreError = null,
            bannerMessage = null,
            blockedCount = 0,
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

    private fun onLoadMore(state: ChannelState): ChannelReduction {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val token = state.nextToken ?: return state.reduction()
        if (!state.hasMore || state.topics.isEmpty()) return state.reduction()
        if (state.topicsPhase == ChannelTopicsPhase.Loading ||
            state.topicsPhase == ChannelTopicsPhase.Refreshing ||
            state.topicsPhase == ChannelTopicsPhase.LoadingMore
        ) {
            return state.reduction()
        }
        val next = state.copy(
            topicsPhase = ChannelTopicsPhase.LoadingMore,
            loadMoreError = null,
        )
        return next.reduction(
            ChannelEffect.LoadTopics(
                sourceId = sourceId,
                channelId = channelId,
                token = token,
                append = true,
            ),
        )
    }

    private fun ChannelState.moveTopicFocus(delta: Int): ChannelReduction = copy(
        focusedTopicId = threadFocusMove(topics.map { it.id }, focusedTopicId, delta),
    ).reduction()

    private fun onTopicsLoaded(
        state: ChannelState,
        event: ChannelEvent.TopicsLoaded,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()

        if (event.append) {
            val known = state.topics.mapTo(HashSet()) { it.id }
            val merged = state.topics + event.page.items.filter { known.add(it.id) }
            return state.copy(
                topics = merged,
                focusedTopicId = threadFocusReconcile(
                    merged.map { it.id },
                    state.focusedTopicId,
                    state.topics.indexOfFirst { it.id == state.focusedTopicId },
                ),
                nextToken = event.page.nextToken,
                hasMore = event.page.hasMore,
                totalItems = event.page.totalItems,
                totalPages = event.page.totalPages,
                topicsPhase = ChannelTopicsPhase.Ready,
                loadMoreError = null,
                blockedCount = state.blockedCount + event.page.hiddenBlocked,
            ).reduction()
        }

        return state.copy(
            topics = event.page.items,
            focusedTopicId = threadFocusReconcile(
                event.page.items.map { it.id },
                state.focusedTopicId,
                state.topics.indexOfFirst { it.id == state.focusedTopicId },
            ),
            nextToken = event.page.nextToken,
            hasMore = event.page.hasMore,
            totalItems = event.page.totalItems,
            totalPages = event.page.totalPages,
            topicsPhase = ChannelTopicsPhase.Ready,
            topicsError = null,
            loadMoreError = null,
            bannerMessage = null,
            blockedCount = event.page.hiddenBlocked,
        ).reduction()
    }

    private fun onTopicsFailed(
        state: ChannelState,
        event: ChannelEvent.TopicsFailed,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()

        if (event.append && event.staleToken) {
            val reset = state.copy(
                topics = emptyList(),
                nextToken = null,
                hasMore = true,
                totalItems = null,
                totalPages = null,
                topicsPhase = ChannelTopicsPhase.Loading,
                loadMoreError = null,
                bannerMessage = "分页已过期，正在从第一页重新加载",
            )
            val sourceId = state.selectedSourceId
            return reset.reduction(
                ChannelEffect.LoadTopics(
                    sourceId = sourceId,
                    channelId = event.channelId,
                    token = null,
                    append = false,
                ),
            )
        }

        val next = when {
            event.append -> state.copy(
                topicsPhase = ChannelTopicsPhase.Ready,
                loadMoreError = event.message,
            )

            state.topics.isEmpty() -> state.copy(
                topicsPhase = ChannelTopicsPhase.Ready,
                topicsError = event.message,
            )

            else -> state.copy(
                topicsPhase = ChannelTopicsPhase.Ready,
                bannerMessage = event.message,
            )
        }
        return next.reduction()
    }

    private fun onOpenTopic(state: ChannelState, topicId: String): ChannelReduction {
        val topic = state.topic(topicId) ?: return state.reduction()
        return state.reduction(ChannelEffect.OpenThread(topic))
    }

    private fun ChannelState.resetForSource(sourceId: String?): ChannelState =
        withoutDetail().copy(
            selectedSourceId = sourceId,
            groups = emptyList(),
            expandedGroupIds = emptySet(),
            expandedChannelIds = emptySet(),
            selectedChannelId = null,
            filter = "",
            catalogPhase = if (sourceId == null) {
                ChannelCatalogPhase.Ready
            } else {
                ChannelCatalogPhase.Loading
            },
            catalogError = null,
            topics = emptyList(),
            topicsPhase = ChannelTopicsPhase.Idle,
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
            forums = ChannelForumsState(),
        )
}

internal fun ChannelState.reduction(vararg effects: ChannelEffect): ChannelReduction =
    ChannelReduction(this, effects.toList())

private fun Set<String>.toggle(id: String): Set<String> =
    if (id in this) this - id else this + id

/** Closes the forum-detail sheet without touching catalog or topic state. */
private fun ChannelState.withoutDetail(): ChannelState = copy(
    detailChannelId = null,
    detail = null,
    detailPhase = ChannelDetailPhase.Idle,
    detailError = null,
    followConfirmChannelId = null,
    followError = null,
)

private fun Boolean.thenObserve(sourceId: String): List<ChannelEffect> =
    if (this) listOf(ChannelEffect.ObserveChannels(sourceId)) else emptyList()

internal fun ChannelState.reduction(effects: List<ChannelEffect>): ChannelReduction =
    ChannelReduction(this, effects)
