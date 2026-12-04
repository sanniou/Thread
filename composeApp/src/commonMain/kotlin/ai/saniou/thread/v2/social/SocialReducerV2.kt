package ai.saniou.thread.v2.social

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
object SocialReducerV2 {

    fun reduce(state: SocialStateV2, event: SocialEventV2): SocialReductionV2 = when (event) {
        is SocialEventV2.SourcesLoaded ->
            onSourcesLoaded(state, event.sources, event.reloadTimeline)

        SocialEventV2.ReloadSources ->
            state.reduction(SocialEffectV2.LoadSources(reloadTimeline = true))

        is SocialEventV2.SelectSource -> onSelectSource(state, event.sourceId)
        SocialEventV2.Refresh -> onSyncStart(state)
        SocialEventV2.Retry -> onSyncStart(state)
        SocialEventV2.LoadMore -> onLoadMore(state)
        is SocialEventV2.Loaded -> onLoaded(state, event)
        is SocialEventV2.LoadFailed -> onLoadFailed(state, event)
        is SocialEventV2.Synced -> onSynced(state, event)
        is SocialEventV2.SyncFailed -> onSyncFailed(state, event)
        is SocialEventV2.ToggleInteraction -> onToggleInteraction(state, event)
        is SocialEventV2.InteractionSucceeded -> onInteractionSucceeded(state, event.item)
        is SocialEventV2.InteractionFailed -> onInteractionFailed(state, event)
        is SocialEventV2.OpenItem -> state.item(event.id)
            ?.let { state.reduction(SocialEffectV2.OpenItem(it)) }
            ?: state.reduction()

        is SocialEventV2.OpenOriginal -> state.item(event.id)?.let { item ->
            val url = item.canonicalUrl
            if (url != null && item.canOpenOriginal) {
                state.reduction(SocialEffectV2.OpenExternal(url))
            } else {
                state.copy(notice = "该动态没有可打开的原文链接").reduction()
            }
        } ?: state.reduction()

        is SocialEventV2.CopyLink -> state.item(event.id)?.let { item ->
            val url = item.canonicalUrl
            if (url != null) {
                state.reduction(SocialEffectV2.CopyToClipboard(url))
            } else {
                state.copy(notice = "该动态没有可复制的链接").reduction()
            }
        } ?: state.reduction()

        is SocialEventV2.ShareItem -> state.item(event.id)?.let { item ->
            val url = item.canonicalUrl
            if (url != null) {
                state.reduction(SocialEffectV2.ShareItem(item.authorName, url))
            } else {
                state.copy(notice = "该动态没有可分享的链接").reduction()
            }
        } ?: state.reduction()

        SocialEventV2.DismissNotice -> state.copy(notice = null).reduction()
        SocialEventV2.DismissBanner -> state.copy(
            bannerMessage = null,
            loadMoreError = null,
            notice = null,
            failuresDismissed = true,
        ).reduction()
    }

    private fun onSourcesLoaded(
        state: SocialStateV2,
        sources: List<SocialSourceV2>,
        reloadTimeline: Boolean,
    ): SocialReductionV2 {
        val selected = state.selectedSourceId?.takeIf { id -> sources.any { it.id == id } }
        val scopeLost = state.selectedSourceId != null && selected == null
        val next = state.copy(sources = sources, selectedSourceId = selected)
        return when {
            sources.isEmpty() -> next.copy(
                phase = SocialLoadPhaseV2.Ready,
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
                phase = SocialLoadPhaseV2.Loading,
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
            ).reduction(SocialEffectV2.Load(next.query(), append = false))

            // First frame: read the cache immediately. A cold cache is a real empty
            // state; the reader asks for the network with 刷新.
            state.phase == SocialLoadPhaseV2.Loading && state.items.isEmpty() ->
                next.reduction(SocialEffectV2.Load(next.query(), append = false))

            else -> next.reduction()
        }
    }

    private fun onSelectSource(state: SocialStateV2, sourceId: String?): SocialReductionV2 {
        if (sourceId == state.selectedSourceId) return state.reduction()
        val next = state.copy(
            selectedSourceId = sourceId,
            items = emptyList(),
            phase = SocialLoadPhaseV2.Loading,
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
        return next.reduction(SocialEffectV2.Load(next.query(), append = false))
    }

    private fun onSyncStart(state: SocialStateV2): SocialReductionV2 {
        val next = state.copy(
            phase = if (state.items.isEmpty()) {
                SocialLoadPhaseV2.Loading
            } else {
                SocialLoadPhaseV2.Refreshing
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
        return next.reduction(SocialEffectV2.Sync(next.query(), older = false, append = false))
    }

    private fun onLoadMore(state: SocialStateV2): SocialReductionV2 {
        val token = state.nextToken ?: return state.reduction()
        val busy = state.phase == SocialLoadPhaseV2.Loading ||
            state.phase == SocialLoadPhaseV2.Refreshing ||
            state.phase == SocialLoadPhaseV2.LoadingMore
        if (busy) return state.reduction()
        val next = state.copy(
            phase = SocialLoadPhaseV2.LoadingMore,
            loadMoreError = null,
            notice = null,
        )
        // Continue exactly after the loaded rows; the connector's older sync runs
        // first, then the repository reads the cache at this same anchor. Page one
        // is never re-read and loaded rows are not re-emitted.
        return next.reduction(
            SocialEffectV2.Sync(
                next.query(PageAnchor.After(token)),
                older = true,
                append = true,
            ),
        )
    }

    private fun onLoaded(state: SocialStateV2, event: SocialEventV2.Loaded): SocialReductionV2 {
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
                phase = SocialLoadPhaseV2.Ready,
                loadMoreError = null,
                offline = false,
            ).reduction()
        }
        return state.copy(
            items = event.items,
            nextToken = event.nextToken,
            hasMore = hasMore,
            totalItems = event.totalItems,
            phase = SocialLoadPhaseV2.Ready,
            errorMessage = null,
            offline = false,
            pendingInteractions = emptySet(),
            interactionBackup = emptyMap(),
        ).reduction()
    }

    private fun onLoadFailed(
        state: SocialStateV2,
        event: SocialEventV2.LoadFailed,
    ): SocialReductionV2 {
        // A stale append token can only restart the first page once: the restarted
        // request is non-append, so a second stale answer is a normal failure and
        // cannot loop.
        if (event.append && event.staleToken) {
            val restarted = state.copy(
                phase = if (state.items.isEmpty()) {
                    SocialLoadPhaseV2.Loading
                } else {
                    SocialLoadPhaseV2.Refreshing
                },
                nextToken = null,
                hasMore = false,
                totalItems = null,
                loadMoreError = null,
            )
            return restarted.reduction(SocialEffectV2.Load(restarted.query(), append = false))
        }
        if (event.append) {
            // Keep nextToken so a footer retry requests exactly the same page.
            return state.copy(
                phase = SocialLoadPhaseV2.Ready,
                loadMoreError = event.message,
            ).reduction()
        }
        return if (state.items.isEmpty()) {
            state.copy(
                phase = SocialLoadPhaseV2.Ready,
                nextToken = null,
                hasMore = false,
                errorMessage = event.message,
                offline = event.offline,
            ).reduction()
        } else {
            state.copy(
                phase = SocialLoadPhaseV2.Ready,
                nextToken = null,
                hasMore = false,
                bannerMessage = event.message,
                offline = event.offline,
            ).reduction()
        }
    }

    private fun onSynced(state: SocialStateV2, event: SocialEventV2.Synced): SocialReductionV2 {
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
        state: SocialStateV2,
        event: SocialEventV2.SyncFailed,
    ): SocialReductionV2 = if (state.items.isEmpty()) {
        state.copy(
            phase = SocialLoadPhaseV2.Ready,
            errorMessage = event.message,
            offline = event.offline,
        ).reduction()
    } else {
        state.copy(
            phase = SocialLoadPhaseV2.Ready,
            bannerMessage = event.message,
            offline = event.offline,
        ).reduction()
    }

    private fun onToggleInteraction(
        state: SocialStateV2,
        event: SocialEventV2.ToggleInteraction,
    ): SocialReductionV2 {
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
            SocialEffectV2.PersistInteraction(optimistic, event.interaction, enabled),
        )
    }

    private fun onInteractionSucceeded(
        state: SocialStateV2,
        serverPost: SocialPostV2,
    ): SocialReductionV2 = state.copy(
        items = state.items.map { if (it.id == serverPost.id) serverPost else it },
        pendingInteractions = state.pendingInteractions
            .filterNot { it.startsWith("${serverPost.id}:") }
            .toSet(),
        interactionBackup = state.interactionBackup - serverPost.id,
    ).reduction()

    private fun onInteractionFailed(
        state: SocialStateV2,
        event: SocialEventV2.InteractionFailed,
    ): SocialReductionV2 {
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
