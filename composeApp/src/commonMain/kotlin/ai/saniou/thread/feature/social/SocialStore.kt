package ai.saniou.thread.feature.social

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [SocialEffect]s and owns the timeline state.
 *
 * The reducer stays pure; this holder only performs I/O and drops a page that
 * lands after the reader changed the source scope (generation token). A cold
 * cache triggers exactly one automatic sync, so opening the surface does not
 * perform a hidden network read on a populated cache and does not leave a
 * first-run reader in an empty pane either.
 */
class SocialStore(
    private val dependencies: SocialDependencies,
    private val scope: CoroutineScope,
    initialState: SocialState = SocialState(),
    private val pageSize: Int = SocialPageSize,
    /** Shared with the reading pane so an interaction made there updates this row. */
    private val interactionBus: SocialInteractionBus = SocialInteractionBus.detached(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SocialState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var sourcesJob: Job? = null
    private var syncJob: Job? = null
    private var busJob: Job? = null
    private var generation: Int = 0
    private var started: Boolean = false
    private var autoSynced: Boolean = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val sources = dependencies.sources()
            dispatch(SocialEvent.SourcesLoaded(sources))
        }
        // Another surface (the reading pane) already wrote the server's answer to
        // the repository; adopt it so the row does not show a stale count.
        busJob?.cancel()
        busJob = scope.launch {
            interactionBus.updates.collect { updated ->
                val current = mutableState.value.item(updated.id) ?: return@collect
                if (current.post == updated.post) return@collect
                dispatch(SocialEvent.InteractionSucceeded(updated))
            }
        }
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        sourcesJob?.cancel()
        sourcesJob = null
        syncJob?.cancel()
        syncJob = null
        busJob?.cancel()
        busJob = null
        started = false
    }

    fun dispatch(event: SocialEvent) {
        val reduction = SocialReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    /** Re-read the enabled sources after the management sheet mutated one. */
    fun reloadSources() {
        dispatch(SocialEvent.ReloadSources)
    }

    private fun execute(effect: SocialEffect) {
        when (effect) {
            is SocialEffect.LoadSources -> loadSources(effect)
            is SocialEffect.Load -> load(effect)
            is SocialEffect.Sync -> sync(effect)
            is SocialEffect.PersistInteraction -> persistInteraction(effect)
            is SocialEffect.OpenItem -> dependencies.openItem(effect.item)
            is SocialEffect.OpenExternal -> dependencies.openExternal(effect.url)
            is SocialEffect.CopyToClipboard -> dependencies.copyText(effect.text)
            is SocialEffect.ShareItem -> dependencies.share(effect.title, effect.link)
        }
    }

    private fun loadSources(effect: SocialEffect.LoadSources) {
        sourcesJob?.cancel()
        sourcesJob = scope.launch {
            runCatching { dependencies.sources() }.fold(
                onSuccess = { sources ->
                    dispatch(
                        SocialEvent.SourcesLoaded(
                            sources = sources,
                            reloadTimeline = effect.reloadTimeline,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        SocialEvent.LoadFailed(
                            message = error.message ?: "加载社交来源失败",
                            offline = socialLooksOffline(error),
                        ),
                    )
                },
            )
        }
    }

    private fun load(effect: SocialEffect.Load) {
        if (!effect.append) {
            syncJob?.cancel()
            generation += 1
        }
        val token = generation
        loadJob?.cancel()
        loadJob = scope.launch {
            val result = dependencies.load(effect.query.copy(limit = pageSize))
            if (token != generation) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        SocialEvent.Loaded(
                            items = page.items,
                            nextToken = page.nextToken,
                            totalItems = page.totalItems,
                            append = effect.append,
                        ),
                    )
                    if (!effect.append) maybeAutoSync()
                },
                onFailure = { error ->
                    dispatch(
                        SocialEvent.LoadFailed(
                            message = error.message ?: "加载失败",
                            append = effect.append,
                            offline = socialLooksOffline(error),
                            staleToken = error is StalePageToken,
                        ),
                    )
                },
            )
        }
    }

    private fun sync(effect: SocialEffect.Sync) {
        if (!effect.append) generation += 1
        val token = generation
        syncJob?.cancel()
        syncJob = scope.launch {
            val result = dependencies.sync(
                query = effect.query.copy(limit = pageSize),
                older = effect.older,
            )
            if (token != generation) return@launch
            result.fold(
                onSuccess = { outcome ->
                    dispatch(
                        SocialEvent.Synced(
                            refreshedSourceIds = outcome.refreshedSourceIds,
                            failures = outcome.failures,
                        ),
                    )
                    dispatch(
                        SocialEvent.Loaded(
                            items = outcome.page.items,
                            nextToken = outcome.page.nextToken,
                            totalItems = outcome.page.totalItems,
                            append = effect.append,
                        ),
                    )
                },
                onFailure = { error ->
                    // A load-more is a Sync effect, but its failure is an append
                    // failure: keep the token for retry, or restart once when the
                    // anchor is stale. Reporting SyncFailed here would lose both.
                    if (effect.append) {
                        dispatch(
                            SocialEvent.LoadFailed(
                                message = error.message ?: "加载更早的动态失败",
                                append = true,
                                offline = socialLooksOffline(error),
                                staleToken = error is StalePageToken,
                            ),
                        )
                    } else {
                        dispatch(
                            SocialEvent.SyncFailed(
                                message = error.message ?: "刷新失败",
                                offline = socialLooksOffline(error),
                            ),
                        )
                    }
                },
            )
        }
    }

    private fun persistInteraction(effect: SocialEffect.PersistInteraction) {
        scope.launch {
            dependencies.interact(effect.item, effect.interaction, effect.enabled).fold(
                onSuccess = { updated ->
                    dispatch(SocialEvent.InteractionSucceeded(updated))
                    interactionBus.publish(updated)
                },
                onFailure = { error ->
                    dispatch(
                        SocialEvent.InteractionFailed(
                            id = effect.item.id,
                            interaction = effect.interaction,
                            message = error.message ?: "操作失败",
                        ),
                    )
                },
            )
        }
    }

    /** One sync for a cold cache: real, once, and only when the read found nothing. */
    private fun maybeAutoSync() {
        if (autoSynced) return
        val snapshot = mutableState.value
        if (snapshot.sources.isEmpty() || snapshot.items.isNotEmpty()) return
        if (snapshot.errorMessage != null) return
        autoSynced = true
        dispatch(SocialEvent.Refresh)
    }
}

/** Adapters may signal a connectivity failure with this marker in the message. */
internal fun socialLooksOffline(error: Throwable): Boolean =
    error.message?.contains("offline", ignoreCase = true) == true ||
        error.message?.contains("连通", ignoreCase = true) == true ||
        error.message?.contains("connect", ignoreCase = true) == true

/** Executes [SocialDetailEffect]s and owns one post's detail state. */
class SocialDetailStore(
    private val dependencies: SocialDependencies,
    private val scope: CoroutineScope,
    initialState: SocialDetailState,
    /** Shared with the timeline so a toggle made here updates the list row. */
    private val interactionBus: SocialInteractionBus = SocialInteractionBus.detached(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SocialDetailState> = mutableState.asStateFlow()

    private var job: Job? = null
    private var repliesJob: Job? = null
    private var busJob: Job? = null
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        dispatch(SocialDetailEvent.Retry)
        // The timeline is a separate store on a separate route; adopting its
        // confirmed interaction keeps the open pane in step with the list row.
        busJob?.cancel()
        busJob = scope.launch {
            interactionBus.updates.collect { updated ->
                val current = mutableState.value
                if (updated.id != current.postId) return@collect
                if (current.post == updated) return@collect
                dispatch(SocialDetailEvent.InteractionSucceeded(updated))
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        repliesJob?.cancel()
        repliesJob = null
        busJob?.cancel()
        busJob = null
        started = false
    }

    fun dispatch(event: SocialDetailEvent) {
        val reduction = SocialDetailReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SocialDetailEffect) {
        when (effect) {
            is SocialDetailEffect.Load -> load(effect)
            is SocialDetailEffect.LoadReplies -> loadReplies(effect)
            is SocialDetailEffect.PersistInteraction -> persistInteraction(effect)
            is SocialDetailEffect.OpenItem -> dependencies.openItem(effect.item)
            is SocialDetailEffect.OpenExternal -> dependencies.openExternal(effect.url)
            is SocialDetailEffect.CopyToClipboard -> dependencies.copyText(effect.text)
            is SocialDetailEffect.ShareItem -> dependencies.share(effect.title, effect.link)
            is SocialDetailEffect.SendReply -> sendReply(effect)
        }
    }

    private fun load(effect: SocialDetailEffect.Load) {
        job?.cancel()
        repliesJob?.cancel()
        repliesJob = null
        job = scope.launch {
            dependencies.detail(effect.sourceId, effect.postId).fold(
                onSuccess = { detail ->
                    dispatchReplySupport(effect.sourceId)
                    if (detail == null) {
                        dispatch(SocialDetailEvent.Missing)
                    } else {
                        dispatch(SocialDetailEvent.Loaded(detail))
                    }
                },
                onFailure = { error ->
                    dispatchReplySupport(effect.sourceId)
                    dispatch(
                        SocialDetailEvent.LoadFailed(error.message ?: "加载动态失败"),
                    )
                },
            )
        }
    }

    /** The conversation read is independent of the post read, so its failure keeps the post. */
    private fun loadReplies(effect: SocialDetailEffect.LoadReplies) {
        repliesJob?.cancel()
        repliesJob = scope.launch {
            dependencies.loadConversation(effect.sourceId, effect.postId).fold(
                onSuccess = { replies ->
                    dispatchReplySupport(effect.sourceId)
                    dispatch(SocialDetailEvent.RepliesLoaded(replies))
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailEvent.RepliesFailed(error.message ?: "加载回复失败"),
                    )
                },
            )
        }
    }

    /**
     * One real publish. The reducer already validated the draft and carried the exact
     * target; here the only job is the call and the outcome. Success appends the
     * server's status (the reply is never shown before the server returns it), and a
     * failure keeps the draft and shows the server's own message.
     */
    private fun sendReply(effect: SocialDetailEffect.SendReply) {
        scope.launch {
            dependencies.reply(effect.target, effect.body, effect.contentWarning).fold(
                onSuccess = { published ->
                    dispatch(SocialDetailEvent.ReplySucceeded(published))
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailEvent.ReplyFailed(error.message ?: "回复发送失败"),
                    )
                },
            )
        }
    }

    /**
     * Capabilities are resolved by the adapter during `detail`/`loadConversation`;
     * this reads the answer once per load so the pane knows whether to offer a reply
     * action at all. A source that cannot resolve simply reports false.
     */
    private fun dispatchReplySupport(sourceId: String) {
        dispatch(
            SocialDetailEvent.ReplySupportResolved(
                replySupported = dependencies.supportsReply(sourceId),
                contentWarningsSupported = dependencies.supportsContentWarnings(sourceId),
            ),
        )
    }

    private fun persistInteraction(effect: SocialDetailEffect.PersistInteraction) {
        scope.launch {
            dependencies.interact(effect.item, effect.interaction, effect.enabled).fold(
                onSuccess = { updated ->
                    dispatch(SocialDetailEvent.InteractionSucceeded(updated))
                    interactionBus.publish(updated)
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailEvent.InteractionFailed(
                            interaction = effect.interaction,
                            message = error.message ?: "操作失败",
                        ),
                    )
                },
            )
        }
    }
}
