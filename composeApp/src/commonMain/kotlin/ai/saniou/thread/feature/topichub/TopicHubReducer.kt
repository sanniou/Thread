package ai.saniou.thread.feature.topichub

/** Pure topic-hub reducer; all reads are returned as effects. */
object TopicHubReducer {

    fun reduce(state: TopicHubState, event: TopicHubEvent): TopicHubReduction = when (event) {
        TopicHubEvent.Load -> load(state)
        TopicHubEvent.Retry -> load(state)
        is TopicHubEvent.Loaded -> state.copy(
            phase = TopicHubPhase.Ready,
            hub = event.hub,
            error = null,
        ).reduction()

        is TopicHubEvent.Failed -> if (state.hub != null) {
            // A refresh failure keeps the real payload and reports it as a banner-like error.
            state.copy(error = event.message).reduction()
        } else {
            state.copy(
                phase = TopicHubPhase.Error,
                error = event.message,
            ).reduction()
        }

        TopicHubEvent.Unsupported -> state.copy(
            phase = TopicHubPhase.Unsupported,
            hub = null,
            error = null,
        ).reduction()

        is TopicHubEvent.OpenThread -> {
            val thread = state.hub?.relatedThreads?.firstOrNull { it.topicId == event.topicId }
                ?: return state.reduction()
            state.reduction(
                TopicHubEffect.OpenThread(state.sourceId, thread.topicId),
            )
        }

        is TopicHubEvent.OpenForum -> {
            val forum = state.hub?.relatedForums?.firstOrNull { it.channelId == event.channelId }
                ?: return state.reduction()
            state.reduction(
                TopicHubEffect.OpenForum(state.sourceId, forum.channelId),
            )
        }
    }

    private fun load(state: TopicHubState): TopicHubReduction = state.copy(
        phase = TopicHubPhase.Loading,
        error = null,
    ).reduction(
        TopicHubEffect.Load(
            sourceId = state.sourceId,
            topicId = state.topicId,
            topicName = state.topicName,
        ),
    )

    private fun TopicHubState.reduction(
        vararg effects: TopicHubEffect,
    ): TopicHubReduction = TopicHubReduction(this, effects.toList())
}
