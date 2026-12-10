package ai.saniou.thread.feature.channels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Executes [ChannelEffect]s and owns the Channels state.
 *
 * The reducer stays pure; this holder only performs I/O. Topic reads carry a
 * generation token so a page for a channel the reader already left can never land in
 * the new channel's list.
 */
class ChannelStore(
    private val dependencies: ChannelDependencies,
    private val scope: CoroutineScope,
    initialState: ChannelState = ChannelState(),
) {
    private val startSourceId: String? = initialState.selectedSourceId

    private val forumEffects = ChannelForumEffects(dependencies, scope) { dispatch(it) }

    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ChannelState> = mutableState.asStateFlow()

    private var observeJob: Job? = null
    private var refreshJob: Job? = null
    private var topicsJob: Job? = null
    private var detailJob: Job? = null
    private var followJob: Job? = null
    private var topicHubsJob: Job? = null
    private var topicsGeneration: Int = 0
    private var detailGeneration: Int = 0
    private var searchJob: Job? = null
    private var searchGeneration: Int = 0

    fun start() {
        scope.launch {
            val sources = dependencies.sources()
            dispatch(
                ChannelEvent.SourcesLoaded(
                    sources = sources,
                    preferredSourceId = startSourceId,
                ),
            )
        }
    }

    fun stop() {
        observeJob?.cancel()
        refreshJob?.cancel()
        topicsJob?.cancel()
        detailJob?.cancel()
        followJob?.cancel()
        topicHubsJob?.cancel()
        searchJob?.cancel()
    }

    fun dispatch(event: ChannelEvent) {
        // Closing the one-key sheet is also the job's cancel gesture: a dismissed sheet must
        // not keep firing server requests the reader can no longer see.
        if (event == ChannelForumEvent.CloseBatchSign) forumEffects.cancelBatch()
        val reduction = ChannelReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ChannelEffect) {
        when (effect) {
            is ChannelEffect.ObserveChannels -> observe(effect.sourceId)
            is ChannelEffect.RefreshChannels -> refreshChannels(effect.sourceId)
            is ChannelEffect.LoadTopics -> loadTopics(effect)
            is ChannelEffect.OpenThread -> dependencies.openThread(effect.topic)
            is ChannelEffect.LoadChannelDetail -> loadChannelDetail(effect)
            is ChannelEffect.SetChannelFollow -> setChannelFollow(effect)
            is ChannelEffect.SetChannelFavorite -> setChannelFavorite(effect)
            is ChannelEffect.MoveChannelFavoriteEffect -> moveChannelFavorite(effect)
            is ChannelEffect.ShareChannel -> shareChannel(effect)
            is ChannelEffect.LoadTopicHubs -> loadTopicHubs(effect)
            is ChannelEffect.OpenTopicHub -> dependencies.openTopicHub(effect.hub)
            is ChannelEffect.SearchChannel -> searchChannel(effect)
            is ChannelForumEffect -> executeForum(effect)
        }
    }

    private fun executeForum(effect: ChannelForumEffect) = forumEffects.execute(effect)

    private fun observe(sourceId: String) {
        forumEffects.loadPreferences(sourceId)
        observeJob?.cancel()
        observeJob = scope.launch {
            dependencies.observeChannels(sourceId)
                .catch { error ->
                    dispatch(
                        ChannelEvent.ChannelsObserveFailed(
                            sourceId = sourceId,
                            message = error.message ?: "板块读取失败",
                        ),
                    )
                }
                .collect { channels ->
                    dispatch(ChannelEvent.ChannelsObserved(sourceId, channels))
                }
        }
    }

    private fun refreshChannels(sourceId: String) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            dependencies.refreshChannels(sourceId).fold(
                onSuccess = {
                    dispatch(ChannelEvent.ChannelsRefreshFinished(sourceId))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEvent.ChannelsRefreshFailed(
                            sourceId = sourceId,
                            message = error.message ?: "刷新板块失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadTopics(effect: ChannelEffect.LoadTopics) {
        if (!effect.append) {
            topicsJob?.cancel()
            topicsGeneration += 1
        }
        val token = topicsGeneration
        topicsJob = scope.launch {
            val state = mutableState.value
            val result = dependencies.loadTopics(
                sourceId = effect.sourceId,
                channelId = effect.channelId,
                token = effect.token,
                sort = state.forums.sort,
                classifyId = state.forums.classifyId,
            )
            if (!effect.append && token != topicsGeneration) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        ChannelEvent.TopicsLoaded(
                            sourceId = effect.sourceId,
                            channelId = effect.channelId,
                            token = effect.token,
                            append = effect.append,
                            page = page,
                        ),
                    )
                    val meta = page.meta
                    if (!effect.append && meta != null) {
                        dispatch(
                            ChannelForumEvent.MetaLoaded(
                                channelId = effect.channelId,
                                meta = meta,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEvent.TopicsFailed(
                            sourceId = effect.sourceId,
                            channelId = effect.channelId,
                            append = effect.append,
                            message = error.message ?: "加载主题失败",
                            staleToken = error is ai.saniou.thread.data.paging.StalePageToken ||
                                error is ai.saniou.thread.data.paging.InvalidPageToken,
                        ),
                    )
                },
            )
        }
    }

    private fun setChannelFollow(effect: ChannelEffect.SetChannelFollow) {
        followJob?.cancel()
        followJob = scope.launch {
            val result = dependencies.setChannelFollow(
                sourceId = effect.sourceId,
                channelId = effect.channelId,
                channelName = effect.channelName,
                follow = effect.follow,
            )
            result.fold(
                onSuccess = {
                    dispatch(
                        ChannelEvent.ChannelFollowSucceeded(
                            channelId = effect.channelId,
                            followed = effect.follow,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEvent.ChannelFollowFailed(
                            channelId = effect.channelId,
                            message = error.message ?: if (effect.follow) "关注失败" else "取消关注失败",
                        ),
                    )
                },
            )
        }
    }

    private fun setChannelFavorite(effect: ChannelEffect.SetChannelFavorite) {
        followJob?.cancel()
        followJob = scope.launch {
            dependencies.saveChannelFavorite(effect.sourceId, effect.channelId, effect.follow)
                .fold(
                    onSuccess = {
                        dispatch(
                            ChannelEvent.ChannelFollowSucceeded(
                                channelId = effect.channelId,
                                followed = effect.follow,
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            ChannelEvent.ChannelFollowFailed(
                                channelId = effect.channelId,
                                message = error.message
                                    ?: if (effect.follow) "关注未保存" else "取消关注未保存",
                            ),
                        )
                    },
                )
        }
    }

    private fun moveChannelFavorite(effect: ChannelEffect.MoveChannelFavoriteEffect) {
        scope.launch {
            dependencies.moveChannelFavorite(effect.sourceId, effect.channelId, effect.up)
                .onFailure { error ->
                    dispatch(
                        ChannelForumEvent.PreferencesSaveFailed(
                            error.message ?: "关注顺序未保存",
                        ),
                    )
                }
        }
    }

    /**
     * Share result, reported on the page's existing notice strip.
     *
     * The port owns the verdict: 「已分享」 is only claimed after the platform surface
     * accepted the link, and a refusal is rendered with its own message instead of a
     * silent no-op.
     */
    private fun shareChannel(effect: ChannelEffect.ShareChannel) {
        dependencies.share(effect.title, effect.link).fold(
            onSuccess = { dispatch(ChannelEvent.ShareChannelFinished("已分享")) },
            onFailure = { error ->
                dispatch(
                    ChannelEvent.ShareChannelFinished(
                        error.message?.let { "分享失败：$it" } ?: "分享失败",
                    ),
                )
            },
        )
    }

    private fun loadTopicHubs(effect: ChannelEffect.LoadTopicHubs) {
        topicHubsJob?.cancel()
        topicHubsJob = scope.launch {
            dependencies.topicHubs(effect.sourceId).fold(
                onSuccess = { hubs ->
                    dispatch(ChannelEvent.TopicHubsLoaded(effect.sourceId, hubs))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEvent.TopicHubsFailed(
                            sourceId = effect.sourceId,
                            message = error.message ?: "加载话题失败",
                        ),
                    )
                },
            )
        }
    }

    /**
     * In-forum search read.
     *
     * A fresh submit bumps the generation so a slow first page for a query the reader
     * already replaced can never land; an append keeps the generation because it belongs
     * to the same query.
     */
    private fun searchChannel(effect: ChannelEffect.SearchChannel) {
        if (!effect.append) {
            searchJob?.cancel()
            searchGeneration += 1
        }
        val generation = searchGeneration
        searchJob = scope.launch {
            val result = dependencies.searchChannel(
                sourceId = effect.sourceId,
                channelId = effect.channelId,
                channelName = effect.channelName,
                query = effect.query,
                token = effect.token,
            )
            if (!effect.append && generation != searchGeneration) return@launch
            result.fold(
                onSuccess = { page ->
                    dispatch(
                        ChannelEvent.SearchLoaded(
                            sourceId = effect.sourceId,
                            channelId = effect.channelId,
                            token = effect.token,
                            append = effect.append,
                            page = page,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEvent.SearchFailed(
                            sourceId = effect.sourceId,
                            channelId = effect.channelId,
                            append = effect.append,
                            message = error.message ?: "吧内搜索失败",
                            staleToken = error is ai.saniou.thread.data.paging.StalePageToken ||
                                error is ai.saniou.thread.data.paging.InvalidPageToken,
                        ),
                    )
                },
            )
        }
    }

    private fun loadChannelDetail(effect: ChannelEffect.LoadChannelDetail) {
        detailJob?.cancel()
        detailGeneration += 1
        val token = detailGeneration
        detailJob = scope.launch {
            val result = dependencies.forumDetail(effect.sourceId, effect.channelId)
            if (token != detailGeneration) return@launch
            result.fold(
                onSuccess = { detail ->
                    if (token != detailGeneration) return@launch
                    dispatch(
                        ChannelEvent.ChannelDetailLoaded(
                            channelId = effect.channelId,
                            detail = detail,
                        ),
                    )
                },
                onFailure = { error ->
                    if (token != detailGeneration) return@launch
                    dispatch(
                        ChannelEvent.ChannelDetailFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取板块详情失败",
                        ),
                    )
                },
            )
        }
    }
}
