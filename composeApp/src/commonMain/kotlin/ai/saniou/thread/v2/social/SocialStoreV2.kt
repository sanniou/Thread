package ai.saniou.thread.v2.social

import ai.saniou.thread.data.paging.StalePageToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [SocialEffectV2]s and owns the timeline state.
 *
 * The reducer stays pure; this holder only performs I/O and drops a page that
 * lands after the reader changed the source scope (generation token). A cold
 * cache triggers exactly one automatic sync, so opening the surface does not
 * perform a hidden network read on a populated cache and does not leave a
 * first-run reader in an empty pane either.
 */
class SocialStoreV2(
    private val dependencies: SocialDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SocialStateV2 = SocialStateV2(),
    private val pageSize: Int = SocialPageSizeV2,
    /** Shared with the reading pane so an interaction made there updates this row. */
    private val interactionBus: SocialInteractionBusV2 = SocialInteractionBusV2.detached(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SocialStateV2> = mutableState.asStateFlow()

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
            dispatch(SocialEventV2.SourcesLoaded(sources))
        }
        // Another surface (the reading pane) already wrote the server's answer to
        // the repository; adopt it so the row does not show a stale count.
        busJob?.cancel()
        busJob = scope.launch {
            interactionBus.updates.collect { updated ->
                val current = mutableState.value.item(updated.id) ?: return@collect
                if (current.post == updated.post) return@collect
                dispatch(SocialEventV2.InteractionSucceeded(updated))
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

    fun dispatch(event: SocialEventV2) {
        val reduction = SocialReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    /** Re-read the enabled sources after the management sheet mutated one. */
    fun reloadSources() {
        dispatch(SocialEventV2.ReloadSources)
    }

    private fun execute(effect: SocialEffectV2) {
        when (effect) {
            is SocialEffectV2.LoadSources -> loadSources(effect)
            is SocialEffectV2.Load -> load(effect)
            is SocialEffectV2.Sync -> sync(effect)
            is SocialEffectV2.PersistInteraction -> persistInteraction(effect)
            is SocialEffectV2.OpenItem -> dependencies.openItem(effect.item)
            is SocialEffectV2.OpenExternal -> dependencies.openExternal(effect.url)
            is SocialEffectV2.CopyToClipboard -> dependencies.copyText(effect.text)
            is SocialEffectV2.ShareItem -> dependencies.share(effect.title, effect.link)
        }
    }

    private fun loadSources(effect: SocialEffectV2.LoadSources) {
        sourcesJob?.cancel()
        sourcesJob = scope.launch {
            runCatching { dependencies.sources() }.fold(
                onSuccess = { sources ->
                    dispatch(
                        SocialEventV2.SourcesLoaded(
                            sources = sources,
                            reloadTimeline = effect.reloadTimeline,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        SocialEventV2.LoadFailed(
                            message = error.message ?: "加载社交来源失败",
                            offline = socialLooksOffline(error),
                        ),
                    )
                },
            )
        }
    }

    private fun load(effect: SocialEffectV2.Load) {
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
                        SocialEventV2.Loaded(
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
                        SocialEventV2.LoadFailed(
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

    private fun sync(effect: SocialEffectV2.Sync) {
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
                        SocialEventV2.Synced(
                            refreshedSourceIds = outcome.refreshedSourceIds,
                            failures = outcome.failures,
                        ),
                    )
                    dispatch(
                        SocialEventV2.Loaded(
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
                            SocialEventV2.LoadFailed(
                                message = error.message ?: "加载更早的动态失败",
                                append = true,
                                offline = socialLooksOffline(error),
                                staleToken = error is StalePageToken,
                            ),
                        )
                    } else {
                        dispatch(
                            SocialEventV2.SyncFailed(
                                message = error.message ?: "刷新失败",
                                offline = socialLooksOffline(error),
                            ),
                        )
                    }
                },
            )
        }
    }

    private fun persistInteraction(effect: SocialEffectV2.PersistInteraction) {
        scope.launch {
            dependencies.interact(effect.item, effect.interaction, effect.enabled).fold(
                onSuccess = { updated ->
                    dispatch(SocialEventV2.InteractionSucceeded(updated))
                    interactionBus.publish(updated)
                },
                onFailure = { error ->
                    dispatch(
                        SocialEventV2.InteractionFailed(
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
        dispatch(SocialEventV2.Refresh)
    }
}

/** Adapters may signal a connectivity failure with this marker in the message. */
internal fun socialLooksOffline(error: Throwable): Boolean =
    error.message?.contains("offline", ignoreCase = true) == true ||
        error.message?.contains("连通", ignoreCase = true) == true ||
        error.message?.contains("connect", ignoreCase = true) == true

/** Executes [SocialDetailEffectV2]s and owns one post's detail state. */
class SocialDetailStoreV2(
    private val dependencies: SocialDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SocialDetailStateV2,
    /** Shared with the timeline so a toggle made here updates the list row. */
    private val interactionBus: SocialInteractionBusV2 = SocialInteractionBusV2.detached(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SocialDetailStateV2> = mutableState.asStateFlow()

    private var job: Job? = null
    private var repliesJob: Job? = null
    private var busJob: Job? = null
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        dispatch(SocialDetailEventV2.Retry)
        // The timeline is a separate store on a separate route; adopting its
        // confirmed interaction keeps the open pane in step with the list row.
        busJob?.cancel()
        busJob = scope.launch {
            interactionBus.updates.collect { updated ->
                val current = mutableState.value
                if (updated.id != current.postId) return@collect
                if (current.post == updated) return@collect
                dispatch(SocialDetailEventV2.InteractionSucceeded(updated))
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

    fun dispatch(event: SocialDetailEventV2) {
        val reduction = SocialDetailReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SocialDetailEffectV2) {
        when (effect) {
            is SocialDetailEffectV2.Load -> load(effect)
            is SocialDetailEffectV2.LoadReplies -> loadReplies(effect)
            is SocialDetailEffectV2.PersistInteraction -> persistInteraction(effect)
            is SocialDetailEffectV2.OpenItem -> dependencies.openItem(effect.item)
            is SocialDetailEffectV2.OpenExternal -> dependencies.openExternal(effect.url)
            is SocialDetailEffectV2.CopyToClipboard -> dependencies.copyText(effect.text)
            is SocialDetailEffectV2.ShareItem -> dependencies.share(effect.title, effect.link)
            is SocialDetailEffectV2.SendReply -> sendReply(effect)
        }
    }

    private fun load(effect: SocialDetailEffectV2.Load) {
        job?.cancel()
        repliesJob?.cancel()
        repliesJob = null
        job = scope.launch {
            dependencies.detail(effect.sourceId, effect.postId).fold(
                onSuccess = { detail ->
                    dispatchReplySupport(effect.sourceId)
                    if (detail == null) {
                        dispatch(SocialDetailEventV2.Missing)
                    } else {
                        dispatch(SocialDetailEventV2.Loaded(detail))
                    }
                },
                onFailure = { error ->
                    dispatchReplySupport(effect.sourceId)
                    dispatch(
                        SocialDetailEventV2.LoadFailed(error.message ?: "加载动态失败"),
                    )
                },
            )
        }
    }

    /** The conversation read is independent of the post read, so its failure keeps the post. */
    private fun loadReplies(effect: SocialDetailEffectV2.LoadReplies) {
        repliesJob?.cancel()
        repliesJob = scope.launch {
            dependencies.loadConversation(effect.sourceId, effect.postId).fold(
                onSuccess = { replies ->
                    dispatchReplySupport(effect.sourceId)
                    dispatch(SocialDetailEventV2.RepliesLoaded(replies))
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailEventV2.RepliesFailed(error.message ?: "加载回复失败"),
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
    private fun sendReply(effect: SocialDetailEffectV2.SendReply) {
        scope.launch {
            dependencies.reply(effect.target, effect.body, effect.contentWarning).fold(
                onSuccess = { published ->
                    dispatch(SocialDetailEventV2.ReplySucceeded(published))
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailEventV2.ReplyFailed(error.message ?: "回复发送失败"),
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
            SocialDetailEventV2.ReplySupportResolved(
                replySupported = dependencies.supportsReply(sourceId),
                contentWarningsSupported = dependencies.supportsContentWarnings(sourceId),
            ),
        )
    }

    private fun persistInteraction(effect: SocialDetailEffectV2.PersistInteraction) {
        scope.launch {
            dependencies.interact(effect.item, effect.interaction, effect.enabled).fold(
                onSuccess = { updated ->
                    dispatch(SocialDetailEventV2.InteractionSucceeded(updated))
                    interactionBus.publish(updated)
                },
                onFailure = { error ->
                    dispatch(
                        SocialDetailEventV2.InteractionFailed(
                            interaction = effect.interaction,
                            message = error.message ?: "操作失败",
                        ),
                    )
                },
            )
        }
    }
}
