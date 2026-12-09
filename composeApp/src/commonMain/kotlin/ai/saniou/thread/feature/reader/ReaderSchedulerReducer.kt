package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Refresh-scheduler and per-source refresh-settings transitions.
 *
 * Split from [ReaderReducer] so the list/paging reducer stays under one screen
 * of code; the top-level reducer delegates here before its own `when`.
 */
internal object ReaderSchedulerReducer {

    fun reduce(state: ReaderState, event: ReaderEvent): ReaderReduction? = when (event) {
        is ReaderEvent.SchedulerStateLoaded -> onSchedulerStateLoaded(state, event)
        ReaderEvent.RefreshDueNow -> onRefreshDueNow(state)
        is ReaderEvent.RefreshDueSettled -> onRefreshDueSettled(state, event)
        is ReaderEvent.RefreshDueFailed -> state.copy(
            schedulerRefreshing = false,
            schedulerError = event.message,
            bannerMessage = "到期刷新失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ReaderEvent.SetSourceAutoRefresh -> onSetSourceRefresh(
            state = state,
            sourceId = event.sourceId,
            autoRefresh = event.enabled,
            intervalMs = null,
        )

        is ReaderEvent.SetSourceRefreshInterval -> onSetSourceRefresh(
            state = state,
            sourceId = event.sourceId,
            autoRefresh = null,
            intervalMs = event.intervalMs,
        )

        is ReaderEvent.SourceRefreshSaved -> onSourceRefreshSaved(state, event)
        is ReaderEvent.SourceRefreshSaveFailed -> state.copy(
            savingRefreshSourceIds = state.savingRefreshSourceIds - event.sourceId,
            bannerMessage = "保存自动刷新设置失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        else -> null
    }

    private fun onSchedulerStateLoaded(
        state: ReaderState,
        event: ReaderEvent.SchedulerStateLoaded,
    ): ReaderReduction {
        val previous = state.scheduler
        val next = event.scheduler
        // A run the sheet did not trigger (scheduler loop) landed: the stored
        // article window is stale, so reload the active query in place.
        val backgroundRunLanded = previous != null &&
            next != null &&
            next.lastRunEpochMillis != null &&
            next.lastRunEpochMillis != previous.lastRunEpochMillis &&
            !state.schedulerRefreshing
        val effects = if (backgroundRunLanded && state.articles.isNotEmpty()) {
            arrayOf(
                ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
                ReaderEffect.ReloadSources,
            )
        } else {
            emptyArray()
        }
        return state.copy(scheduler = next).reduction(*effects)
    }

    private fun onRefreshDueNow(state: ReaderState): ReaderReduction {
        if (state.scheduler?.isRunning != true) return state.reduction()
        if (state.schedulerRefreshing) return state.reduction()
        return state.copy(
            schedulerRefreshing = true,
            schedulerError = null,
        ).reduction(ReaderEffect.RefreshDue)
    }

    private fun onRefreshDueSettled(
        state: ReaderState,
        event: ReaderEvent.RefreshDueSettled,
    ): ReaderReduction {
        val report = event.report
        val message = when {
            report.failures.isEmpty() && report.refreshedSourceIds.isEmpty() ->
                "没有到期的订阅源"

            report.failures.isEmpty() ->
                "已刷新 ${report.refreshedSourceIds.size} 个到期订阅源"

            report.refreshedSourceIds.isEmpty() ->
                "到期刷新失败：${report.failures.size} 个订阅源"

            else ->
                "已刷新 ${report.refreshedSourceIds.size} 个，" +
                    "${report.failures.size} 个失败"
        }
        val effects = buildList {
            if (report.refreshedSourceIds.isNotEmpty()) {
                add(ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
                add(ReaderEffect.ReloadSources)
            }
        }
        return state.copy(
            schedulerRefreshing = false,
            schedulerError = null,
            bannerMessage = message,
            bannerIsError = report.failures.isNotEmpty(),
        ).reduction(*effects.toTypedArray())
    }

    private fun onSetSourceRefresh(
        state: ReaderState,
        sourceId: String,
        autoRefresh: Boolean?,
        intervalMs: Long?,
    ): ReaderReduction {
        val source = state.sources.firstOrNull { it.id == sourceId }
            ?: return state.reduction()
        if (sourceId in state.savingRefreshSourceIds) return state.reduction()
        if (intervalMs != null && intervalMs < 60_000L) return state.reduction()
        val nextAutoRefresh = autoRefresh ?: source.autoRefresh
        val nextInterval = intervalMs ?: source.refreshIntervalMs
        if (nextAutoRefresh == source.autoRefresh && nextInterval == source.refreshIntervalMs) {
            return state.reduction()
        }
        return state.copy(
            savingRefreshSourceIds = state.savingRefreshSourceIds + sourceId,
        ).reduction(
            ReaderEffect.UpdateSourceRefresh(
                sourceId = sourceId,
                autoRefresh = nextAutoRefresh,
                intervalMs = nextInterval,
            ),
        )
    }

    private fun onSourceRefreshSaved(
        state: ReaderState,
        event: ReaderEvent.SourceRefreshSaved,
    ): ReaderReduction {
        val sources = state.sources.map { source ->
            if (source.id == event.source.id) {
                source.copy(
                    autoRefresh = event.source.autoRefresh,
                    refreshIntervalMs = event.source.refreshIntervalMs,
                )
            } else {
                source
            }
        }
        return state.copy(
            sources = sources,
            savingRefreshSourceIds = state.savingRefreshSourceIds - event.source.id,
            bannerMessage = "已保存「${event.source.name}」的自动刷新设置",
            bannerIsError = false,
        ).reduction()
    }
}
