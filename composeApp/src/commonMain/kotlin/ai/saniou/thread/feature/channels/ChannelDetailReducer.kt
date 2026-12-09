package ai.saniou.thread.feature.channels

/** Pure forum-detail sheet transitions for the Channels page. */
internal object ChannelDetailReducer {

    fun open(state: ChannelState, channelId: String): ChannelReduction {
        val channel = state.channel(channelId) ?: return state.reductionOf()
        if (state.selectedChannelId != channel.id) return state.reductionOf()
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (state.selectedSource?.supportsForumDetail != true) return state.reductionOf()
        // Reopening the ready sheet for the same channel must not refetch.
        if (state.detailChannelId == channel.id &&
            state.detailPhase == ChannelDetailPhase.Ready
        ) {
            return state.reductionOf()
        }
        val next = state.copy(
            detailChannelId = channel.id,
            detail = null,
            detailPhase = ChannelDetailPhase.Loading,
            detailError = null,
            followError = null,
        )
        return next.reductionOf(ChannelEffect.LoadChannelDetail(sourceId, channel.id))
    }

    fun retry(state: ChannelState): ChannelReduction {
        val channelId = state.detailChannelId ?: return state.reductionOf()
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (state.detailPhase == ChannelDetailPhase.Loading) return state.reductionOf()
        val next = state.copy(
            detail = null,
            detailPhase = ChannelDetailPhase.Loading,
            detailError = null,
        )
        return next.reductionOf(ChannelEffect.LoadChannelDetail(sourceId, channelId))
    }

    fun loaded(
        state: ChannelState,
        event: ChannelEvent.ChannelDetailLoaded,
    ): ChannelReduction {
        if (event.channelId != state.detailChannelId) return state.reductionOf()
        return state.copy(
            detail = event.detail,
            detailPhase = ChannelDetailPhase.Ready,
            detailError = null,
        ).reductionOf()
    }

    fun failed(
        state: ChannelState,
        event: ChannelEvent.ChannelDetailFailed,
    ): ChannelReduction {
        if (event.channelId != state.detailChannelId) return state.reductionOf()
        if (state.detailPhase != ChannelDetailPhase.Loading) return state.reductionOf()
        return state.copy(
            detail = null,
            detailPhase = ChannelDetailPhase.Error,
            detailError = event.message,
        ).reductionOf()
    }

    fun openThread(
        state: ChannelState,
        event: ChannelEvent.OpenChannelDetailThread,
    ): ChannelReduction {
        val topic = state.detailTopic(event.topicId) ?: return state.reductionOf()
        return state.reductionOf(ChannelEffect.OpenThread(topic))
    }

    private fun ChannelState.reductionOf(
        vararg effects: ChannelEffect,
    ): ChannelReduction = ChannelReduction(this, effects.toList())
}
