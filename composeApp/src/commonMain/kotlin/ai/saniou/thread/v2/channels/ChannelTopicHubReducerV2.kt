package ai.saniou.thread.v2.channels

/** Pure topic-hub picker transitions for the Channels page. */
internal object ChannelTopicHubReducerV2 {

    fun open(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (state.selectedSource?.supportsTopicHub != true) return state.reductionOf()
        return state.copy(
            topicHubPicker = ChannelTopicHubPickerV2(),
        ).reductionOf(ChannelEffectV2.LoadTopicHubs(sourceId))
    }

    fun loaded(
        state: ChannelStateV2,
        event: ChannelEventV2.TopicHubsLoaded,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reductionOf()
        val picker = state.topicHubPicker ?: return state.reductionOf()
        return state.copy(
            topicHubPicker = picker.copy(
                items = event.hubs,
                phase = ChannelTopicHubPickerPhaseV2.Ready,
                error = null,
            ),
        ).reductionOf()
    }

    fun failed(
        state: ChannelStateV2,
        event: ChannelEventV2.TopicHubsFailed,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reductionOf()
        val picker = state.topicHubPicker ?: return state.reductionOf()
        return state.copy(
            topicHubPicker = picker.copy(
                phase = ChannelTopicHubPickerPhaseV2.Error,
                error = event.message,
            ),
        ).reductionOf()
    }

    fun openHub(
        state: ChannelStateV2,
        event: ChannelEventV2.OpenTopicHub,
    ): ChannelReductionV2 {
        if (state.topicHubPicker == null) return state.reductionOf()
        return state.copy(topicHubPicker = null)
            .reductionOf(ChannelEffectV2.OpenTopicHub(event.hub))
    }

    private fun ChannelStateV2.reductionOf(
        vararg effects: ChannelEffectV2,
    ): ChannelReductionV2 = ChannelReductionV2(this, effects.toList())
}
