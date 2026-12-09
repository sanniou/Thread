package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure social-timeline reducer. Every transition is one call; effects are
 * returned instead of executed, so a test can assert both halves.
 *
 * Rules that are deliberately not negotiable here:
 * - an interaction only starts when the post *permits* it and the adapter can
 *   execute it ([SocialPostV2.actions]); the reducer never posts on its own;
 * - a sync failure never hides rows that were already loaded — it becomes a
 *   banner (or the error pane when nothing is loaded);
 * - "load older" is a real cache page; only an exhausted cache asks the
 *   connector for one more older page (the store does that part).
 */
object SocialReducer {

    fun reduce(state: SocialState, event: SocialEvent): SocialReduction = when (event) {
        is SocialEvent.SourcesLoaded ->
            onSourcesLoaded(state, event.sources, event.reloadTimeline)

        SocialEvent.ReloadSources ->
            state.reduction(SocialEffect.LoadSources(reloadTimeline = true))

        is SocialEvent.SelectSource -> onSelectSource(state, event.sourceId)
        SocialEvent.Refresh -> onSyncStart(state)
        SocialEvent.Retry -> onSyncStart(state)
        SocialEvent.LoadMore -> onLoadMore(state)
        is SocialEvent.Loaded -> onLoaded(state, event)
        is SocialEvent.LoadFailed -> onLoadFailed(state, event)
        is SocialEvent.Synced -> onSynced(state, event)
        is SocialEvent.SyncFailed -> onSyncFailed(state, event)
        is SocialEvent.ToggleInteraction -> onToggleInteraction(state, event)
        is SocialEvent.InteractionSucceeded -> onInteractionSucceeded(state, event.item)
        is SocialEvent.InteractionFailed -> onInteractionFailed(state, event)
        is SocialEvent.OpenItem -> state.item(event.id)
            ?.let { state.reduction(SocialEffect.OpenItem(it)) }
            ?: state.reduction()

        is SocialEvent.OpenOriginal -> state.item(event.id)?.let { item ->
            val url = item.canonicalUrl
            if (url != null && item.canOpenOriginal) {
                state.reduction(SocialEffect.OpenExternal(url))
            } else {
                state.copy(notice = "该动态没有可打开的原文链接").reduction()
            }
        } ?: state.reduction()

        is SocialEvent.CopyLink -> state.item(event.id)?.let { item ->
            val url = item.canonicalUrl
            if (url != null) {
                state.reduction(SocialEffect.CopyToClipboard(url))
            } else {
                state.copy(notice = "该动态没有可复制的链接").reduction()
            }
        } ?: state.reduction()

        is SocialEvent.ShareItem -> state.item(event.id)?.let { item ->
            val url = item.canonicalUrl
            if (url != null) {
                state.reduction(SocialEffect.ShareItem(item.authorName, url))
            } else {
                state.copy(notice = "该动态没有可分享的链接").reduction()
            }
        } ?: state.reduction()

        SocialEvent.DismissNotice -> state.copy(notice = null).reduction()
        SocialEvent.DismissBanner -> state.copy(
            bannerMessage = null,
            loadMoreError = null,
            notice = null,
            failuresDismissed = true,
        ).reduction()
    }

    private fun onSourcesLoaded(
        state: SocialState,
        sources: List<SocialSource>,
        reloadTimeline: Boolean,
    ): SocialReduction {
        val selected = state.selectedSourceId?.takeIf { id -> sources.any { it.id == id } }
        val scopeLost = state.selectedSourceId != null && selected == null
        val next = state.copy(sources = sources, selectedSourceId = selected)
        return when {
            sources.isEmpty() -> next.copy(
                phase = SocialLoadPhase.Ready,
                items = emptyList(),
                nextToken = null,
                hasMore = false,
                totalItems = null,
                errorMessage = null,
                bannerMessage = null,
                loadMoreError = null,
                sourceFailures = emptyList(),
                lastSyncLabel = null,
                offline = false,
                pendingInteractions = emptySet(),
                interactionBackup = emptyMap(),
            ).reduction()

            // A source was added, edited, removed or disabled: the old window may
            // contain rows from a scope that no longer exists, so read it again
            // from the first page instead of reusing the previous token.
            reloadTimeline || scopeLost -> next.copy(
                items = emptyList(),
                phase = SocialLoadPhase.Loading,
                nextToken = null,
                hasMore = false,
                totalItems = null,
                errorMessage = null,
                bannerMessage = null,
                loadMoreError = null,
                sourceFailures = emptyList(),
                failuresDismissed = false,
                lastSyncLabel = null,
                offline = false,
                pendingInteractions = emptySet(),
                interactionBackup = emptyMap(),
            ).reduction(SocialEffect.Load(next.query(), append = false))

            // First frame: read the cache immediately. A cold cache is a real empty
            // state; the reader asks for the network with 刷新.
            state.phase == SocialLoadPhase.Loading && state.items.isEmpty() ->
                next.reduction(SocialEffect.Load(next.query(), append = false))

            else -> next.reduction()
        }
    }

    private fun onSelectSource(state: SocialState, sourceId: String?): SocialReduction {
        if (sourceId == state.selectedSourceId) return state.reduction()
        val next = state.copy(
            selectedSourceId = sourceId,
            items = emptyList(),
            phase = SocialLoadPhase.Loading,
            nextToken = null,
            hasMore = false,
            totalItems = null,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
            notice = null,
            sourceFailures = emptyList(),
            failuresDismissed = false,
            lastSyncLabel = null,
            offline = false,
            pendingInteractions = emptySet(),
            interactionBackup = emptyMap(),
        )
        return next.reduction(SocialEffect.Load(next.query(), append = false))
    }

    private fun onSyncStart(state: SocialState): SocialReduction {
        val next = state.copy(
            phase = if (state.items.isEmpty()) {
                SocialLoadPhase.Loading
            } else {
                SocialLoadPhase.Refreshing
            },
            // Refresh starts at the first page: the old token described the
            // previous window and must not be reused for the new scope.
            nextToken = null,
            hasMore = false,
            totalItems = null,
            errorMessage = null,
            bannerMessage = null,
            loadMoreError = null,
            notice = null,
            sourceFailures = emptyList(),
            failuresDismissed = false,
        )
        return next.reduction(SocialEffect.Sync(next.query(), older = false, append = false))
    }

    private fun onLoadMore(state: SocialState): SocialReduction {
        val token = state.nextToken ?: return state.reduction()
        val busy = state.phase == SocialLoadPhase.Loading ||
            state.phase == SocialLoadPhase.Refreshing ||
            state.phase == SocialLoadPhase.LoadingMore
        if (busy) return state.reduction()
        val next = state.copy(
            phase = SocialLoadPhase.LoadingMore,
            loadMoreError = null,
            notice = null,
        )
        // Continue exactly after the loaded rows; the connector's older sync runs
        // first, then the repository reads the cache at this same anchor. Page one
        // is never re-read and loaded rows are not re-emitted.
        return next.reduction(
            SocialEffect.Sync(
                next.query(PageAnchor.After(token)),
                older = true,
                append = true,
            ),
        )
    }

    private fun onLoaded(state: SocialState, event: SocialEvent.Loaded): SocialReduction {
        // hasMore is derived from the token, never from a full page or a separate
        // boolean that could disagree with it.
        val hasMore = event.nextToken != null
        if (event.append) {
            val known = state.items.mapTo(HashSet()) { it.id }
            val merged = state.items + event.items.filter { known.add(it.id) }
            return state.copy(
                items = merged,
                nextToken = event.nextToken,
                hasMore = hasMore,
                totalItems = event.totalItems,
                phase = SocialLoadPhase.Ready,
                loadMoreError = null,
                offline = false,
            ).reduction()
        }
        return state.copy(
            items = event.items,
            nextToken = event.nextToken,
            hasMore = hasMore,
            totalItems = event.totalItems,
            phase = SocialLoadPhase.Ready,
            errorMessage = null,
            offline = false,
            pendingInteractions = emptySet(),
            interactionBackup = emptyMap(),
        ).reduction()
    }

    private fun onLoadFailed(
        state: SocialState,
        event: SocialEvent.LoadFailed,
    ): SocialReduction {
        // A stale append token can only restart the first page once: the restarted
        // request is non-append, so a second stale answer is a normal failure and
        // cannot loop.
        if (event.append && event.staleToken) {
            val restarted = state.copy(
                phase = if (state.items.isEmpty()) {
                    SocialLoadPhase.Loading
                } else {
                    SocialLoadPhase.Refreshing
                },
                nextToken = null,
                hasMore = false,
                totalItems = null,
                loadMoreError = null,
            )
            return restarted.reduction(SocialEffect.Load(restarted.query(), append = false))
        }
        if (event.append) {
            // Keep nextToken so a footer retry requests exactly the same page.
            return state.copy(
                phase = SocialLoadPhase.Ready,
                loadMoreError = event.message,
            ).reduction()
        }
        return if (state.items.isEmpty()) {
            state.copy(
                phase = SocialLoadPhase.Ready,
                nextToken = null,
                hasMore = false,
                errorMessage = event.message,
                offline = event.offline,
            ).reduction()
        } else {
            state.copy(
                phase = SocialLoadPhase.Ready,
                nextToken = null,
                hasMore = false,
                bannerMessage = event.message,
                offline = event.offline,
            ).reduction()
        }
    }

    private fun onSynced(state: SocialState, event: SocialEvent.Synced): SocialReduction {
        val updatedCount = event.refreshedSourceIds.size
        val failureCount = event.failures.size
        val label = when {
            updatedCount > 0 && failureCount > 0 -> "$updatedCount 个来源已更新 · $failureCount 个失败"
            updatedCount > 0 -> "$updatedCount 个来源已更新"
            else -> state.lastSyncLabel
        }
        return state.copy(
            sourceFailures = event.failures,
            failuresDismissed = false,
            lastSyncLabel = label,
            offline = updatedCount == 0 && failureCount > 0,
        ).reduction()
    }

    private fun onSyncFailed(
        state: SocialState,
        event: SocialEvent.SyncFailed,
    ): SocialReduction = if (state.items.isEmpty()) {
        state.copy(
            phase = SocialLoadPhase.Ready,
            errorMessage = event.message,
            offline = event.offline,
        ).reduction()
    } else {
        state.copy(
            phase = SocialLoadPhase.Ready,
            bannerMessage = event.message,
            offline = event.offline,
        ).reduction()
    }

    private fun onToggleInteraction(
        state: SocialState,
        event: SocialEvent.ToggleInteraction,
    ): SocialReduction {
        val item = state.item(event.id) ?: return state.reduction()
        // Only what the post permits *and* the repository can execute. A stale
        // button cannot start a request the connector would reject.
        if (event.interaction !in item.actions) return state.reduction()
        if (state.isPending(event.id, event.interaction)) return state.reduction()
        if (event.id in state.interactionBackup) return state.reduction()

        val enabled = !item.active(event.interaction)
        val optimistic = item.toggled(event.interaction, enabled)
        val next = state.copy(
            items = state.items.map { if (it.id == item.id) optimistic else it },
            pendingInteractions = state.pendingInteractions + "${item.id}:${event.interaction.name}",
            interactionBackup = state.interactionBackup + (item.id to item),
            notice = null,
        )
        return next.reduction(
            SocialEffect.PersistInteraction(optimistic, event.interaction, enabled),
        )
    }

    private fun onInteractionSucceeded(
        state: SocialState,
        serverPost: SocialPostV2,
    ): SocialReduction = state.copy(
        items = state.items.map { if (it.id == serverPost.id) serverPost else it },
        pendingInteractions = state.pendingInteractions
            .filterNot { it.startsWith("${serverPost.id}:") }
            .toSet(),
        interactionBackup = state.interactionBackup - serverPost.id,
    ).reduction()

    private fun onInteractionFailed(
        state: SocialState,
        event: SocialEvent.InteractionFailed,
    ): SocialReduction {
        val backup = state.interactionBackup[event.id]
        return state.copy(
            items = if (backup == null) {
                state.items
            } else {
                state.items.map { if (it.id == backup.id) backup else it }
            },
            pendingInteractions = state.pendingInteractions - "${event.id}:${event.interaction.name}",
            interactionBackup = state.interactionBackup - event.id,
            notice = event.message.ifBlank { "操作失败" },
        ).reduction()
    }
}
