package ai.saniou.thread.feature.thread

/**
 * 关注级别与「标记未读」的 reducer。
 *
 * 两个动作共用 `TopicTrackingConnector`，所以放在同一个文件里：它们的可用性来自同一个
 * 能力位（[ThreadDialect.supportsTracking]），界面入口也一起出现/消失。
 *
 * 诚实规则：来源没声明 tracking 时事件被忽略，不发请求；服务器失败时 sheet 不关闭，
 * 把服务器的原话留在状态里，而不是先假装成功再弹一个“失败”的 toast。
 */
object ThreadReducerTracking {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        ThreadEvent.OpenWatchSheet -> onOpen(state)
        ThreadEvent.DismissWatchSheet -> state.copy(
            watchSheetOpen = false,
            watchPending = null,
        ).reduction()
        is ThreadEvent.SetWatchLevel -> onSubmit(state, event.level)
        is ThreadEvent.WatchLevelSettled -> onSettled(state, event.level)
        is ThreadEvent.WatchLevelFailed -> state.copy(watchPending = null).reduction(
            ThreadEffect.Notify(event.message ?: "关注级别没有改成"),
        )
        ThreadEvent.MarkTopicUnread -> onMarkUnread(state)
        is ThreadEvent.MarkTopicUnreadSettled -> state.reduction(
            ThreadEffect.Notify("已标记为未读"),
        )
        is ThreadEvent.MarkTopicUnreadFailed -> state.reduction(
            ThreadEffect.Notify(event.message ?: "标记未读失败"),
        )
        else -> state.reduction()
    }

    private fun onOpen(state: ThreadState): ThreadReduction {
        if (!state.dialect.supportsTracking) return state.reduction()
        if (state.header == null) return state.reduction()
        return state.copy(watchSheetOpen = true, watchPending = null).reduction()
    }

    private fun onSubmit(
        state: ThreadState,
        level: ThreadWatchLevel,
    ): ThreadReduction {
        val header = state.header ?: return state.reduction()
        if (!state.dialect.supportsTracking) return state.reduction()
        // A second tap on the same row while the first is in flight must not queue a
        // duplicate request; the sheet disables the rows, and the reducer refuses too.
        if (state.watchPending != null) return state.reduction()
        if (header.watchLevel == level) {
            return state.copy(watchSheetOpen = false).reduction()
        }
        return state.copy(watchPending = level).reduction(
            ThreadEffect.SetWatchLevel(
                sourceId = header.sourceId,
                topicId = header.topicId,
                level = level,
            ),
        )
    }

    private fun onSettled(
        state: ThreadState,
        level: ThreadWatchLevel,
    ): ThreadReduction {
        val header = state.header ?: return state.reduction()
        return state.copy(
            header = header.copy(watchLevel = level),
            watchSheetOpen = false,
            watchPending = null,
        ).reduction(ThreadEffect.Notify("关注级别：${level.label}"))
    }

    private fun onMarkUnread(state: ThreadState): ThreadReduction {
        val header = state.header ?: return state.reduction()
        if (!state.dialect.supportsTracking) return state.reduction()
        return state.reduction(
            ThreadEffect.MarkTopicUnread(
                sourceId = header.sourceId,
                topicId = header.topicId,
            ),
        )
    }
}
