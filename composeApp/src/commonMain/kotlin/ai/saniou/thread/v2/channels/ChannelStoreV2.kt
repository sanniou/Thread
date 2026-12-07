package ai.saniou.thread.v2.channels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Executes [ChannelEffectV2]s and owns the Channels state.
 *
 * The reducer stays pure; this holder only performs I/O. Topic reads carry a
 * generation token so a page for a channel the reader already left can never land in
 * the new channel's list.
 */
class ChannelStoreV2(
    private val dependencies: ChannelDependenciesV2,
    private val scope: CoroutineScope,
    initialState: ChannelStateV2 = ChannelStateV2(),
) {
    private val startSourceId: String? = initialState.selectedSourceId

    private val forumEffects = ChannelForumEffectsV2(dependencies, scope) { dispatch(it) }

    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<ChannelStateV2> = mutableState.asStateFlow()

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
                ChannelEventV2.SourcesLoaded(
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

    fun dispatch(event: ChannelEventV2) {
        // Closing the one-key sheet is also the job's cancel gesture: a dismissed sheet must
        // not keep firing server requests the reader can no longer see.
        if (event == ChannelForumEventV2.CloseBatchSign) forumEffects.cancelBatch()
        val reduction = ChannelReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: ChannelEffectV2) {
        when (effect) {
            is ChannelEffectV2.ObserveChannels -> observe(effect.sourceId)
            is ChannelEffectV2.RefreshChannels -> refreshChannels(effect.sourceId)
            is ChannelEffectV2.LoadTopics -> loadTopics(effect)
            is ChannelEffectV2.OpenThread -> dependencies.openThread(effect.topic)
            is ChannelEffectV2.LoadChannelDetail -> loadChannelDetail(effect)
            is ChannelEffectV2.SetChannelFollow -> setChannelFollow(effect)
            is ChannelEffectV2.ShareChannel -> shareChannel(effect)
            is ChannelEffectV2.LoadTopicHubs -> loadTopicHubs(effect)
            is ChannelEffectV2.OpenTopicHub -> dependencies.openTopicHub(effect.hub)
            is ChannelEffectV2.SearchChannel -> searchChannel(effect)
            is ChannelForumEffectV2 -> executeForum(effect)
        }
    }

    private fun executeForum(effect: ChannelForumEffectV2) = forumEffects.execute(effect)

    private fun observe(sourceId: String) {
        forumEffects.loadPreferences(sourceId)
        observeJob?.cancel()
        observeJob = scope.launch {
            dependencies.observeChannels(sourceId)
                .catch { error ->
                    dispatch(
                        ChannelEventV2.ChannelsObserveFailed(
                            sourceId = sourceId,
                            message = error.message ?: "板块读取失败",
                        ),
                    )
                }
                .collect { channels ->
                    dispatch(ChannelEventV2.ChannelsObserved(sourceId, channels))
                }
        }
    }

    private fun refreshChannels(sourceId: String) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            dependencies.refreshChannels(sourceId).fold(
                onSuccess = {
                    dispatch(ChannelEventV2.ChannelsRefreshFinished(sourceId))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEventV2.ChannelsRefreshFailed(
                            sourceId = sourceId,
                            message = error.message ?: "刷新板块失败",
                        ),
                    )
                },
            )
        }
    }

    private fun loadTopics(effect: ChannelEffectV2.LoadTopics) {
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
                        ChannelEventV2.TopicsLoaded(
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
                            ChannelForumEventV2.MetaLoaded(
                                channelId = effect.channelId,
                                meta = meta,
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEventV2.TopicsFailed(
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

    private fun setChannelFollow(effect: ChannelEffectV2.SetChannelFollow) {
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
                        ChannelEventV2.ChannelFollowSucceeded(
                            channelId = effect.channelId,
                            followed = effect.follow,
                        ),
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEventV2.ChannelFollowFailed(
                            channelId = effect.channelId,
                            message = error.message ?: if (effect.follow) "关注失败" else "取消关注失败",
                        ),
                    )
                },
            )
        }
    }

    /**
     * Share result, reported on the page's existing notice strip.
     *
     * The port owns the verdict: 「已分享」 is only claimed after the platform surface
     * accepted the link, and a refusal is rendered with its own message instead of a
     * silent no-op.
     */
    private fun shareChannel(effect: ChannelEffectV2.ShareChannel) {
        dependencies.share(effect.title, effect.link).fold(
            onSuccess = { dispatch(ChannelEventV2.ShareChannelFinished("已分享")) },
            onFailure = { error ->
                dispatch(
                    ChannelEventV2.ShareChannelFinished(
                        error.message?.let { "分享失败：$it" } ?: "分享失败",
                    ),
                )
            },
        )
    }

    private fun loadTopicHubs(effect: ChannelEffectV2.LoadTopicHubs) {
        topicHubsJob?.cancel()
        topicHubsJob = scope.launch {
            dependencies.topicHubs(effect.sourceId).fold(
                onSuccess = { hubs ->
                    dispatch(ChannelEventV2.TopicHubsLoaded(effect.sourceId, hubs))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelEventV2.TopicHubsFailed(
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
    private fun searchChannel(effect: ChannelEffectV2.SearchChannel) {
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
                        ChannelEventV2.SearchLoaded(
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
                        ChannelEventV2.SearchFailed(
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

    private fun loadChannelDetail(effect: ChannelEffectV2.LoadChannelDetail) {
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
                        ChannelEventV2.ChannelDetailLoaded(
                            channelId = effect.channelId,
                            detail = detail,
                        ),
                    )
                },
                onFailure = { error ->
                    if (token != detailGeneration) return@launch
                    dispatch(
                        ChannelEventV2.ChannelDetailFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取板块详情失败",
                        ),
                    )
                },
            )
        }
    }
}
