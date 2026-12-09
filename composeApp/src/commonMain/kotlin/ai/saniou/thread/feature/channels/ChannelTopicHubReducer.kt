package ai.saniou.thread.feature.channels

/** Pure topic-hub picker transitions for the Channels page. */
internal object ChannelTopicHubReducer {

    fun open(state: ChannelState): ChannelReduction {
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (state.selectedSource?.supportsTopicHub != true) return state.reductionOf()
        return state.copy(
            topicHubPicker = ChannelTopicHubPicker(),
        ).reductionOf(ChannelEffect.LoadTopicHubs(sourceId))
    }

    fun loaded(
        state: ChannelState,
        event: ChannelEvent.TopicHubsLoaded,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reductionOf()
        val picker = state.topicHubPicker ?: return state.reductionOf()
        return state.copy(
            topicHubPicker = picker.copy(
                items = event.hubs,
                phase = ChannelTopicHubPickerPhase.Ready,
                error = null,
            ),
        ).reductionOf()
    }

    fun failed(
        state: ChannelState,
        event: ChannelEvent.TopicHubsFailed,
    ): ChannelReduction {
        if (event.sourceId != state.selectedSourceId) return state.reductionOf()
        val picker = state.topicHubPicker ?: return state.reductionOf()
        return state.copy(
            topicHubPicker = picker.copy(
                phase = ChannelTopicHubPickerPhase.Error,
                error = event.message,
            ),
        ).reductionOf()
    }

    fun openHub(
        state: ChannelState,
        event: ChannelEvent.OpenTopicHub,
    ): ChannelReduction {
        if (state.topicHubPicker == null) return state.reductionOf()
        return state.copy(topicHubPicker = null)
            .reductionOf(ChannelEffect.OpenTopicHub(event.hub))
    }

    private fun ChannelState.reductionOf(
        vararg effects: ChannelEffect,
    ): ChannelReduction = ChannelReduction(this, effects.toList())
}
