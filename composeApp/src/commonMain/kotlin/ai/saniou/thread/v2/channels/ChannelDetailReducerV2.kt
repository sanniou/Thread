package ai.saniou.thread.v2.channels

/** Pure forum-detail sheet transitions for the Channels page. */
internal object ChannelDetailReducerV2 {

    fun open(state: ChannelStateV2, channelId: String): ChannelReductionV2 {
        val channel = state.channel(channelId) ?: return state.reductionOf()
        if (state.selectedChannelId != channel.id) return state.reductionOf()
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (state.selectedSource?.supportsForumDetail != true) return state.reductionOf()
        // Reopening the ready sheet for the same channel must not refetch.
        if (state.detailChannelId == channel.id &&
            state.detailPhase == ChannelDetailPhaseV2.Ready
        ) {
            return state.reductionOf()
        }
        val next = state.copy(
            detailChannelId = channel.id,
            detail = null,
            detailPhase = ChannelDetailPhaseV2.Loading,
            detailError = null,
            followError = null,
        )
        return next.reductionOf(ChannelEffectV2.LoadChannelDetail(sourceId, channel.id))
    }

    fun retry(state: ChannelStateV2): ChannelReductionV2 {
        val channelId = state.detailChannelId ?: return state.reductionOf()
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (state.detailPhase == ChannelDetailPhaseV2.Loading) return state.reductionOf()
        val next = state.copy(
            detail = null,
            detailPhase = ChannelDetailPhaseV2.Loading,
            detailError = null,
        )
        return next.reductionOf(ChannelEffectV2.LoadChannelDetail(sourceId, channelId))
    }

    fun loaded(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelDetailLoaded,
    ): ChannelReductionV2 {
        if (event.channelId != state.detailChannelId) return state.reductionOf()
        return state.copy(
            detail = event.detail,
            detailPhase = ChannelDetailPhaseV2.Ready,
            detailError = null,
        ).reductionOf()
    }

    fun failed(
        state: ChannelStateV2,
        event: ChannelEventV2.ChannelDetailFailed,
    ): ChannelReductionV2 {
        if (event.channelId != state.detailChannelId) return state.reductionOf()
        if (state.detailPhase != ChannelDetailPhaseV2.Loading) return state.reductionOf()
        return state.copy(
            detail = null,
            detailPhase = ChannelDetailPhaseV2.Error,
            detailError = event.message,
        ).reductionOf()
    }

    fun openThread(
        state: ChannelStateV2,
        event: ChannelEventV2.OpenChannelDetailThread,
    ): ChannelReductionV2 {
        val topic = state.detailTopic(event.topicId) ?: return state.reductionOf()
        return state.reductionOf(ChannelEffectV2.OpenThread(topic))
    }

    private fun ChannelStateV2.reductionOf(
        vararg effects: ChannelEffectV2,
    ): ChannelReductionV2 = ChannelReductionV2(this, effects.toList())
}
