package ai.saniou.thread.v2.topichub

/** Pure topic-hub reducer; all reads are returned as effects. */
object TopicHubReducerV2 {

    fun reduce(state: TopicHubStateV2, event: TopicHubEventV2): TopicHubReductionV2 = when (event) {
        TopicHubEventV2.Load -> load(state)
        TopicHubEventV2.Retry -> load(state)
        is TopicHubEventV2.Loaded -> state.copy(
            phase = TopicHubPhaseV2.Ready,
            hub = event.hub,
            error = null,
        ).reduction()

        is TopicHubEventV2.Failed -> if (state.hub != null) {
            // A refresh failure keeps the real payload and reports it as a banner-like error.
            state.copy(error = event.message).reduction()
        } else {
            state.copy(
                phase = TopicHubPhaseV2.Error,
                error = event.message,
            ).reduction()
        }

        TopicHubEventV2.Unsupported -> state.copy(
            phase = TopicHubPhaseV2.Unsupported,
            hub = null,
            error = null,
        ).reduction()

        is TopicHubEventV2.OpenThread -> {
            val thread = state.hub?.relatedThreads?.firstOrNull { it.topicId == event.topicId }
                ?: return state.reduction()
            state.reduction(
                TopicHubEffectV2.OpenThread(state.sourceId, thread.topicId),
            )
        }

        is TopicHubEventV2.OpenForum -> {
            val forum = state.hub?.relatedForums?.firstOrNull { it.channelId == event.channelId }
                ?: return state.reduction()
            state.reduction(
                TopicHubEffectV2.OpenForum(state.sourceId, forum.channelId),
            )
        }
    }

    private fun load(state: TopicHubStateV2): TopicHubReductionV2 = state.copy(
        phase = TopicHubPhaseV2.Loading,
        error = null,
    ).reduction(
        TopicHubEffectV2.Load(
            sourceId = state.sourceId,
            topicId = state.topicId,
            topicName = state.topicName,
        ),
    )

    private fun TopicHubStateV2.reduction(
        vararg effects: TopicHubEffectV2,
    ): TopicHubReductionV2 = TopicHubReductionV2(this, effects.toList())
}
