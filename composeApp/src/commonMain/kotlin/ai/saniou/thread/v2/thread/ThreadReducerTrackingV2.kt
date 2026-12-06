package ai.saniou.thread.v2.thread

/**
 * 关注级别与「标记未读」的 reducer。
 *
 * 两个动作共用 `TopicTrackingConnector`，所以放在同一个文件里：它们的可用性来自同一个
 * 能力位（[ThreadDialectV2.supportsTracking]），界面入口也一起出现/消失。
 *
 * 诚实规则：来源没声明 tracking 时事件被忽略，不发请求；服务器失败时 sheet 不关闭，
 * 把服务器的原话留在状态里，而不是先假装成功再弹一个“失败”的 toast。
 */
object ThreadReducerTrackingV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        ThreadEventV2.OpenWatchSheet -> onOpen(state)
        ThreadEventV2.DismissWatchSheet -> state.copy(
            watchSheetOpen = false,
            watchPending = null,
        ).reduction()
        is ThreadEventV2.SetWatchLevel -> onSubmit(state, event.level)
        is ThreadEventV2.WatchLevelSettled -> onSettled(state, event.level)
        is ThreadEventV2.WatchLevelFailed -> state.copy(watchPending = null).reduction(
            ThreadEffectV2.Notify(event.message ?: "关注级别没有改成"),
        )
        ThreadEventV2.MarkTopicUnread -> onMarkUnread(state)
        is ThreadEventV2.MarkTopicUnreadSettled -> state.reduction(
            ThreadEffectV2.Notify("已标记为未读"),
        )
        is ThreadEventV2.MarkTopicUnreadFailed -> state.reduction(
            ThreadEffectV2.Notify(event.message ?: "标记未读失败"),
        )
        else -> state.reduction()
    }

    private fun onOpen(state: ThreadStateV2): ThreadReductionV2 {
        if (!state.dialect.supportsTracking) return state.reduction()
        if (state.header == null) return state.reduction()
        return state.copy(watchSheetOpen = true, watchPending = null).reduction()
    }

    private fun onSubmit(
        state: ThreadStateV2,
        level: ThreadWatchLevelV2,
    ): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        if (!state.dialect.supportsTracking) return state.reduction()
        // A second tap on the same row while the first is in flight must not queue a
        // duplicate request; the sheet disables the rows, and the reducer refuses too.
        if (state.watchPending != null) return state.reduction()
        if (header.watchLevel == level) {
            return state.copy(watchSheetOpen = false).reduction()
        }
        return state.copy(watchPending = level).reduction(
            ThreadEffectV2.SetWatchLevel(
                sourceId = header.sourceId,
                topicId = header.topicId,
                level = level,
            ),
        )
    }

    private fun onSettled(
        state: ThreadStateV2,
        level: ThreadWatchLevelV2,
    ): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        return state.copy(
            header = header.copy(watchLevel = level),
            watchSheetOpen = false,
            watchPending = null,
        ).reduction(ThreadEffectV2.Notify("关注级别：${level.label}"))
    }

    private fun onMarkUnread(state: ThreadStateV2): ThreadReductionV2 {
        val header = state.header ?: return state.reduction()
        if (!state.dialect.supportsTracking) return state.reduction()
        return state.reduction(
            ThreadEffectV2.MarkTopicUnread(
                sourceId = header.sourceId,
                topicId = header.topicId,
            ),
        )
    }
}
