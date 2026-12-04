package ai.saniou.thread.v2.reader

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Refresh-scheduler and per-source refresh-settings transitions.
 *
 * Split from [ReaderReducerV2] so the list/paging reducer stays under one screen
 * of code; the top-level reducer delegates here before its own `when`.
 */
internal object ReaderSchedulerReducerV2 {

    fun reduce(state: ReaderStateV2, event: ReaderEventV2): ReaderReductionV2? = when (event) {
        is ReaderEventV2.SchedulerStateLoaded -> onSchedulerStateLoaded(state, event)
        ReaderEventV2.RefreshDueNow -> onRefreshDueNow(state)
        is ReaderEventV2.RefreshDueSettled -> onRefreshDueSettled(state, event)
        is ReaderEventV2.RefreshDueFailed -> state.copy(
            schedulerRefreshing = false,
            schedulerError = event.message,
            bannerMessage = "到期刷新失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        is ReaderEventV2.SetSourceAutoRefresh -> onSetSourceRefresh(
            state = state,
            sourceId = event.sourceId,
            autoRefresh = event.enabled,
            intervalMs = null,
        )

        is ReaderEventV2.SetSourceRefreshInterval -> onSetSourceRefresh(
            state = state,
            sourceId = event.sourceId,
            autoRefresh = null,
            intervalMs = event.intervalMs,
        )

        is ReaderEventV2.SourceRefreshSaved -> onSourceRefreshSaved(state, event)
        is ReaderEventV2.SourceRefreshSaveFailed -> state.copy(
            savingRefreshSourceIds = state.savingRefreshSourceIds - event.sourceId,
            bannerMessage = "保存自动刷新设置失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        else -> null
    }

    private fun onSchedulerStateLoaded(
        state: ReaderStateV2,
        event: ReaderEventV2.SchedulerStateLoaded,
    ): ReaderReductionV2 {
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
                ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
                ReaderEffectV2.ReloadSources,
            )
        } else {
            emptyArray()
        }
        return state.copy(scheduler = next).reduction(*effects)
    }

    private fun onRefreshDueNow(state: ReaderStateV2): ReaderReductionV2 {
        if (state.scheduler?.isRunning != true) return state.reduction()
        if (state.schedulerRefreshing) return state.reduction()
        return state.copy(
            schedulerRefreshing = true,
            schedulerError = null,
        ).reduction(ReaderEffectV2.RefreshDue)
    }

    private fun onRefreshDueSettled(
        state: ReaderStateV2,
        event: ReaderEventV2.RefreshDueSettled,
    ): ReaderReductionV2 {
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
                add(ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
                add(ReaderEffectV2.ReloadSources)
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
        state: ReaderStateV2,
        sourceId: String,
        autoRefresh: Boolean?,
        intervalMs: Long?,
    ): ReaderReductionV2 {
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
            ReaderEffectV2.UpdateSourceRefresh(
                sourceId = sourceId,
                autoRefresh = nextAutoRefresh,
                intervalMs = nextInterval,
            ),
        )
    }

    private fun onSourceRefreshSaved(
        state: ReaderStateV2,
        event: ReaderEventV2.SourceRefreshSaved,
    ): ReaderReductionV2 {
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
