package ai.saniou.thread.feature.channels

/**
 * Pure follow/unfollow transitions for the Channels page. Kept out of the main
 * reducer so the forum-follow rules (confirm unfollow, pending guard, rollback
 * through the connector's result event) are readable in one place.
 */
internal object ChannelFollowReducer {

    fun toggle(state: ChannelState, channelId: String): ChannelReduction {
        val channel = state.channel(channelId) ?: return state.reductionOf()
        if (state.selectedSource?.supportsChannelFollow != true) return state.reductionOf()
        if (state.followPendingChannelId != null) return state.reductionOf()
        val followed = state.isChannelFollowed(channelId) ?: false
        if (followed) {
            return state.copy(
                followConfirmChannelId = channelId,
                followError = null,
            ).reductionOf()
        }
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        return state.copy(
            followPendingChannelId = channelId,
            followConfirmChannelId = null,
            followError = null,
        ).reductionOf(
            ChannelEffect.SetChannelFollow(
                sourceId = sourceId,
                channelId = channelId,
                channelName = channel.name,
                follow = true,
            ),
        )
    }

    fun confirm(state: ChannelState): ChannelReduction {
        val channelId = state.followConfirmChannelId ?: return state.reductionOf()
        val channel = state.channel(channelId) ?: return state.reductionOf()
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        return state.copy(
            followConfirmChannelId = null,
            followPendingChannelId = channelId,
            followError = null,
        ).reductionOf(
            ChannelEffect.SetChannelFollow(
                sourceId = sourceId,
                channelId = channelId,
                channelName = channel.name,
                follow = false,
            ),
        )
    }

    fun cancel(state: ChannelState): ChannelReduction =
        state.copy(followConfirmChannelId = null).reductionOf()

    fun succeeded(
        state: ChannelState,
        event: ChannelEvent.ChannelFollowSucceeded,
    ): ChannelReduction {
        if (event.channelId != state.followPendingChannelId) return state.reductionOf()
        val next = state.withChannelFollow(event.channelId, event.followed).copy(
            followPendingChannelId = null,
            followConfirmChannelId = null,
            followError = null,
            bannerMessage = event.message?.takeIf { it.isNotBlank() }
                ?: if (event.followed) "已关注该板块" else "已取消关注",
        )
        return next.reductionOf()
    }

    fun failed(
        state: ChannelState,
        event: ChannelEvent.ChannelFollowFailed,
    ): ChannelReduction {
        if (event.channelId != state.followPendingChannelId) return state.reductionOf()
        val message = event.message.ifBlank { "关注操作失败" }
        return state.copy(
            followPendingChannelId = null,
            followConfirmChannelId = null,
            followError = message,
            bannerMessage = message,
        ).reductionOf()
    }
}

/** Updates both the open detail payload and any catalog row for [channelId]. */
internal fun ChannelState.withChannelFollow(
    channelId: String,
    followed: Boolean,
): ChannelState = copy(
    detail = if (detailChannelId == channelId) {
        detail?.copy(isFollowed = followed)
    } else {
        detail
    },
    groups = groups.map { group ->
        group.copy(channels = group.channels.mapChannelTree { channel ->
            if (channel.id == channelId) channel.copy(isFollowed = followed) else channel
        })
    },
)

private fun List<ChannelItem>.mapChannelTree(
    transform: (ChannelItem) -> ChannelItem,
): List<ChannelItem> = map { channel ->
    transform(channel).copy(children = channel.children.mapChannelTree(transform))
}

private fun ChannelState.reductionOf(
    vararg effects: ChannelEffect,
): ChannelReduction = ChannelReduction(this, effects.toList())
