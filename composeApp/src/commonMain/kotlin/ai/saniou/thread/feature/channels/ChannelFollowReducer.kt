package ai.saniou.thread.feature.channels

/**
 * Pure follow/unfollow transitions for the Channels page. Kept out of the main
 * reducer so the forum-follow rules (confirm unfollow, pending guard, rollback
 * through the connector's result event) are readable in one place.
 */
internal object ChannelFollowReducer {

    fun toggle(state: ChannelState, channelId: String): ChannelReduction {
        val channel = state.channel(channelId) ?: return state.reductionOf()
        val supportsRemote = state.selectedSource?.supportsChannelFollow == true
        val supportsLocal = state.selectedSource?.supportsLocalFavorite == true
        if (!supportsRemote && !supportsLocal) return state.reductionOf()
        if (state.followPendingChannelId != null) return state.reductionOf()
        val followed = state.isChannelFollowed(channelId) ?: false
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        if (followed) {
            // A real follow connector requires confirmation before unfollowing; a local
            // favorite is only a row in the reader's own list, so it is removed directly.
            if (supportsRemote) {
                return state.copy(
                    followConfirmChannelId = channelId,
                    followError = null,
                ).reductionOf()
            }
            return state.withChannelFollow(channelId, false).copy(
                followPendingChannelId = channelId,
                followConfirmChannelId = null,
                followError = null,
            ).reductionOf(
                ChannelEffect.SetChannelFavorite(sourceId, channelId, follow = false),
            )
        }
        if (!supportsRemote) {
            return state.withChannelFollow(channelId, true).copy(
                followPendingChannelId = channelId,
                followConfirmChannelId = null,
                followError = null,
            ).reductionOf(
                ChannelEffect.SetChannelFavorite(sourceId, channelId, follow = true),
            )
        }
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

    /** Reorders one local favorite optimistically; the store reports a failed write. */
    fun moveFavorite(
        state: ChannelState,
        channelId: String,
        up: Boolean,
    ): ChannelReduction {
        if (state.selectedSource?.supportsLocalFavorite != true) return state.reductionOf()
        val current = state.forums.favoriteChannelIds
        val index = current.indexOf(channelId)
        if (index < 0) return state.reductionOf()
        val target = if (up) index - 1 else index + 1
        if (target !in current.indices) return state.reductionOf()
        val reordered = current.toMutableList().apply {
            val moved = removeAt(index)
            add(target, moved)
        }
        val sourceId = state.selectedSourceId ?: return state.reductionOf()
        return state.copy(
            forums = state.forums.copy(favoriteChannelIds = reordered),
            preferencesError = null,
        ).reductionOf(
            ChannelEffect.MoveChannelFavoriteEffect(sourceId, channelId, up),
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
        val sourceId = state.selectedSourceId
        val local = state.selectedSource?.supportsChannelFollow != true
        val next = state.withChannelFollow(event.channelId, event.followed).copy(
            followPendingChannelId = null,
            followConfirmChannelId = null,
            followError = null,
            bannerMessage = event.message?.takeIf { it.isNotBlank() }
                ?: if (event.followed) "已关注该板块" else "已取消关注",
            forums = if (local && event.followed) {
                state.forums.copy(
                    favoriteChannelIds = state.forums.favoriteChannelIds + event.channelId,
                )
            } else if (local && sourceId != null) {
                state.forums.copy(
                    favoriteChannelIds = state.forums.favoriteChannelIds - event.channelId,
                )
            } else {
                state.forums
            },
        )
        return next.reductionOf()
    }

    fun failed(
        state: ChannelState,
        event: ChannelEvent.ChannelFollowFailed,
    ): ChannelReduction {
        if (event.channelId != state.followPendingChannelId) return state.reductionOf()
        val message = event.message.ifBlank { "关注操作失败" }
        // A local favorite's write failed: the optimistic row is rolled back to the list's
        // own truth (the persisted favorites were not touched), while a remote failure is
        // already represented by the unchanged catalog flag.
        val rolledBack = if (state.selectedSource?.supportsChannelFollow != true) {
            state.withChannelFollow(
                event.channelId,
                event.channelId in state.forums.favoriteChannelIds,
            )
        } else {
            state
        }
        return rolledBack.copy(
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
