package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.patterns.threadFocusEdgeV2
import ai.saniou.coreui.v2.patterns.threadFocusMoveV2
import ai.saniou.coreui.v2.patterns.threadFocusReconcileV2
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure reader reducer. Source selection, the executed query, paging
 * bookkeeping, scheduler state, optimistic refresh flags and article actions are
 * data-only; the page and the store never mutate [ReaderStateV2] directly.
 *
 * Form state (add/edit/delete/transfer) is delegated to
 * [ReaderFormReducerV2] so both files stay reviewable.
 */
object ReaderReducerV2 {

    fun reduce(state: ReaderStateV2, event: ReaderEventV2): ReaderReductionV2 {
        ReaderFormReducerV2.reduce(state, event)?.let { return it }
        ReaderSchedulerReducerV2.reduce(state, event)?.let { return it }
        return when (event) {
            ReaderEventV2.Start -> onStart(state)
            ReaderEventV2.Retry -> onRetry(state)
            is ReaderEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
            is ReaderEventV2.SourcesFailed -> onSourcesFailed(state, event)
            is ReaderEventV2.SelectSource -> onSelectSource(state, event)
            is ReaderEventV2.SelectFilter -> onSelectFilter(state, event)
            ReaderEventV2.ClearFilters -> onClearFilters(state)
            is ReaderEventV2.SearchChanged -> onSearchChanged(state, event)
            is ReaderEventV2.SearchApplied -> onSearchApplied(state, event)
            ReaderEventV2.RefreshAll -> onRefreshAll(state)
            is ReaderEventV2.RefreshAllSettled -> onRefreshAllSettled(state, event)
            is ReaderEventV2.RefreshAllFailed -> state.copy(
                refreshingAll = false,
                bannerMessage = event.message,
                bannerIsError = true,
            ).reduction()

            is ReaderEventV2.RefreshSource -> onRefreshSource(state, event)
            is ReaderEventV2.RefreshSourceSettled -> onRefreshSourceSettled(state, event)
            ReaderEventV2.ShowScheduler -> state.copy(
                schedulerSheetVisible = true,
                schedulerError = null,
            ).reduction()

            ReaderEventV2.DismissScheduler -> state.copy(
                schedulerSheetVisible = false,
                schedulerError = null,
            ).reduction()

            ReaderEventV2.LoadMore -> onLoadMore(state)
            is ReaderEventV2.PageLoaded -> onPageLoaded(state, event)
            is ReaderEventV2.PageFailed -> onPageFailed(state, event)
            is ReaderEventV2.CountsLoaded -> onCountsLoaded(state, event)
            is ReaderEventV2.ArticleClicked -> onArticleClicked(state, event)
            ReaderEventV2.FocusNext -> state.moveFocus(1)
            ReaderEventV2.FocusPrevious -> state.moveFocus(-1)
            ReaderEventV2.FocusFirst -> state.copy(
                focusedArticleId = threadFocusEdgeV2(state.articles.map { it.id }, last = false),
            ).reduction()
            ReaderEventV2.FocusLast -> state.copy(
                focusedArticleId = threadFocusEdgeV2(state.articles.map { it.id }, last = true),
            ).reduction()
            ReaderEventV2.OpenFocused -> state.focusedArticleId
                ?.let { onArticleClicked(state, ReaderEventV2.ArticleClicked(it)) }
                ?: state.reduction()
            is ReaderEventV2.CopyArticleLink -> onCopyArticleLink(state, event)
            is ReaderEventV2.ShareArticle -> onShareArticle(state, event)
            ReaderEventV2.ArticleLinkCopied -> state.copy(
                bannerMessage = "已复制文章链接",
                bannerIsError = false,
            ).reduction()
            is ReaderEventV2.ArticleLinkCopyFailed -> state.copy(
                bannerMessage = event.message?.let { "复制失败：$it" } ?: "复制失败",
                bannerIsError = true,
            ).reduction()
            ReaderEventV2.ArticleShared -> state.copy(
                bannerMessage = "已分享",
                bannerIsError = false,
            ).reduction()
            is ReaderEventV2.ArticleShareFailed -> state.copy(
                bannerMessage = event.message?.let { "分享失败：$it" } ?: "分享失败",
                bannerIsError = true,
            ).reduction()

            ReaderEventV2.DismissBanner -> state.copy(
                bannerMessage = null,
                bannerIsError = false,
            ).reduction()

            is ReaderEventV2.SchedulerStateLoaded,
            ReaderEventV2.RefreshDueNow,
            is ReaderEventV2.RefreshDueSettled,
            is ReaderEventV2.RefreshDueFailed,
            is ReaderEventV2.SetSourceAutoRefresh,
            is ReaderEventV2.SetSourceRefreshInterval,
            is ReaderEventV2.SourceRefreshSaved,
            is ReaderEventV2.SourceRefreshSaveFailed,
            is ReaderEventV2.ShowAddSource,
            is ReaderEventV2.ShowEditSource,
            is ReaderEventV2.DialogNameChanged,
            is ReaderEventV2.DialogUrlChanged,
            is ReaderEventV2.DialogDescriptionChanged,
            is ReaderEventV2.DialogTypeChanged,
            is ReaderEventV2.DialogSelectorKeyChanged,
            is ReaderEventV2.DialogSelectorValueChanged,
            ReaderEventV2.AddSelectorRow,
            is ReaderEventV2.RemoveSelectorRow,
            ReaderEventV2.DismissSourceDialog,
            ReaderEventV2.SaveSource,
            is ReaderEventV2.SourceSaved,
            is ReaderEventV2.SourceSaveFailed,
            is ReaderEventV2.RequestDeleteSource,
            ReaderEventV2.CancelDeleteSource,
            ReaderEventV2.ConfirmDeleteSource,
            is ReaderEventV2.SourceDeleted,
            is ReaderEventV2.SourceDeleteFailed,
            ReaderEventV2.ShowExport,
            ReaderEventV2.ShowImport,
            is ReaderEventV2.TransferFormatChanged,
            is ReaderEventV2.TransferPayloadChanged,
            ReaderEventV2.TransferSubmit,
            ReaderEventV2.TransferDismiss,
            is ReaderEventV2.ExportSettled,
            is ReaderEventV2.ImportSettled,
            is ReaderEventV2.TransferFailed,
            ReaderEventV2.TransferCopy,
            ReaderEventV2.TransferCopied,
            is ReaderEventV2.TransferCopyFailed,
            -> error("Delegated reader event reached the list reducer: $event")
        }
    }

    private fun onStart(state: ReaderStateV2): ReaderReductionV2 = state.copy(
        phase = if (state.articles.isEmpty()) ReaderPhaseV2.Loading else ReaderPhaseV2.Ready,
        errorMessage = null,
        sourcesError = null,
        loadingMore = false,
    ).reduction(
        ReaderEffectV2.ReloadSources,
        ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
    )

    private fun onRetry(state: ReaderStateV2): ReaderReductionV2 {
        val effects = buildList {
            if (state.sourcesError != null || !state.sourcesLoaded) {
                add(ReaderEffectV2.ReloadSources)
            }
            add(ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
        }
        return state.copy(
            phase = if (state.articles.isEmpty()) ReaderPhaseV2.Loading else ReaderPhaseV2.Ready,
            errorMessage = null,
            sourcesError = null,
            bannerMessage = null,
            bannerIsError = false,
            loadingMore = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun onSourcesLoaded(
        state: ReaderStateV2,
        event: ReaderEventV2.SourcesLoaded,
    ): ReaderReductionV2 {
        val ids = event.sources.mapTo(HashSet()) { it.id }
        val selected = state.query.sourceId?.takeIf { it in ids }
        // A source can only disappear by deletion (articles cascade), so rows
        // without a source are stale and must not survive the emission.
        val articles = state.articles.filter { it.sourceId in ids }
        val base = state.copy(
            sources = event.sources,
            sourcesLoaded = true,
            sourcesError = null,
            articles = articles,
        )
        if (selected != state.query.sourceId) {
            val query = base.query.copy(sourceId = selected)
            return base.withQuery(query).reduction(
                ReaderEffectV2.LoadPage(query, anchor = PageAnchor.Start, append = false),
            )
        }
        // Rows vanished with a deleted source: the loaded window no longer maps
        // to the stored order, so restart the page instead of appending later.
        if (articles.size != state.articles.size) {
            return base.reduction(
                ReaderEffectV2.LoadPage(base.query, anchor = PageAnchor.Start, append = false),
            )
        }
        return base.reduction()
    }

    private fun onSourcesFailed(
        state: ReaderStateV2,
        event: ReaderEventV2.SourcesFailed,
    ): ReaderReductionV2 = state.copy(
        sourcesError = event.message,
        bannerMessage = "订阅源列表读取失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onSelectSource(
        state: ReaderStateV2,
        event: ReaderEventV2.SelectSource,
    ): ReaderReductionV2 {
        val id = event.sourceId
        if (id != null && state.sources.none { it.id == id }) return state.reduction()
        if (state.query.sourceId == id) return state.reduction()
        val query = state.query.copy(sourceId = id)
        return state.withQuery(query).reduction(
            ReaderEffectV2.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onSelectFilter(
        state: ReaderStateV2,
        event: ReaderEventV2.SelectFilter,
    ): ReaderReductionV2 {
        if (state.query.filter == event.filter) return state.reduction()
        val query = state.query.copy(filter = event.filter)
        return state.withQuery(query).reduction(
            ReaderEffectV2.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onClearFilters(state: ReaderStateV2): ReaderReductionV2 {
        if (!state.hasActiveFilters && state.searchInput.isBlank()) return state.reduction()
        val query = ReaderArticleQueryV2()
        return state.copy(searchInput = "").withQuery(query).reduction(
            ReaderEffectV2.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onSearchChanged(
        state: ReaderStateV2,
        event: ReaderEventV2.SearchChanged,
    ): ReaderReductionV2 = state.copy(searchInput = event.text).reduction(
        ReaderEffectV2.ApplySearch(event.text),
    )

    private fun onSearchApplied(
        state: ReaderStateV2,
        event: ReaderEventV2.SearchApplied,
    ): ReaderReductionV2 {
        val normalized = event.text.trim()
        // A debounce that lost the race with newer keystrokes must not page.
        if (normalized != state.searchInput.trim()) return state.reduction()
        if (normalized == state.query.search) return state.reduction()
        val query = state.query.copy(search = normalized)
        return state.withQuery(query).reduction(
            ReaderEffectV2.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onRefreshAll(state: ReaderStateV2): ReaderReductionV2 {
        if (state.refreshingAll || state.sources.isEmpty()) return state.reduction()
        return state.copy(
            refreshingAll = true,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(ReaderEffectV2.RefreshAll)
    }

    private fun onRefreshAllSettled(
        state: ReaderStateV2,
        event: ReaderEventV2.RefreshAllSettled,
    ): ReaderReductionV2 {
        val report = event.report
        val message = refreshReportMessage(state.sources, report)
        val finished = report.refreshedSourceIds + report.failures.keys
        val effects = buildList {
            if (report.refreshedSourceIds.isNotEmpty()) {
                add(ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
                add(ReaderEffectV2.ReloadSources)
            }
        }
        return state.copy(
            refreshingAll = false,
            refreshingSourceIds = state.refreshingSourceIds - finished,
            bannerMessage = message,
            bannerIsError = report.failures.isNotEmpty(),
            loadingMore = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun refreshReportMessage(
        sources: List<ReaderSourceV2>,
        report: ReaderRefreshReportV2,
    ): String {
        val names = sources.associate { it.id to it.name }
        val firstFailure = report.failures.entries.firstOrNull()
        return when {
            report.failures.isEmpty() ->
                "已刷新 ${report.refreshedSourceIds.size} 个订阅源"

            report.refreshedSourceIds.isEmpty() -> {
                val (id, error) = firstFailure!!
                "订阅源刷新失败：${names[id] ?: id}：$error"
            }

            else -> {
                val (id, error) = firstFailure!!
                "已刷新 ${report.refreshedSourceIds.size} 个订阅源，" +
                    "${report.failures.size} 个失败：${names[id] ?: id}：$error"
            }
        }
    }

    private fun onRefreshSource(
        state: ReaderStateV2,
        event: ReaderEventV2.RefreshSource,
    ): ReaderReductionV2 {
        val id = event.sourceId
        if (id.isBlank() || state.sources.none { it.id == id }) return state.reduction()
        if (id in state.refreshingSourceIds) return state.reduction()
        return state.copy(
            refreshingSourceIds = state.refreshingSourceIds + id,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(ReaderEffectV2.RefreshSource(id))
    }

    private fun onRefreshSourceSettled(
        state: ReaderStateV2,
        event: ReaderEventV2.RefreshSourceSettled,
    ): ReaderReductionV2 {
        val name = state.sources.firstOrNull { it.id == event.sourceId }?.name
            ?: event.sourceId
        val failed = event.message != null
        val effects = buildList {
            if (!failed) {
                add(ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
                add(ReaderEffectV2.ReloadSources)
            }
        }
        return state.copy(
            refreshingSourceIds = state.refreshingSourceIds - event.sourceId,
            bannerMessage = event.message?.let { "刷新「$name」失败：$it" } ?: "「$name」已刷新",
            bannerIsError = failed,
            loadingMore = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun onLoadMore(state: ReaderStateV2): ReaderReductionV2 {
        // Appending continues after the token the previous page returned; the
        // store retries with this exact token, never with an offset.
        val token = state.nextToken ?: return state.reduction()
        if (!state.hasMore) return state.reduction()
        if (state.loadingMore) return state.reduction()
        return state.copy(loadingMore = true).reduction(
            ReaderEffectV2.LoadPage(state.query, PageAnchor.After(token), append = true),
        )
    }

    private fun onPageLoaded(
        state: ReaderStateV2,
        event: ReaderEventV2.PageLoaded,
    ): ReaderReductionV2 {
        // A page for a query the user already left must never mix rows.
        if (event.query != state.query) return state.reduction()
        val merged = if (event.append) state.articles + event.items else event.items
        val articles = merged.distinctBy { it.id }
        val total = maxOf(event.totalCount, articles.size)
        return state.copy(
            articles = articles,
            focusedArticleId = threadFocusReconcileV2(
                articles.map { it.id },
                state.focusedArticleId,
                state.articles.indexOfFirst { it.id == state.focusedArticleId },
            ),
            totalCount = total,
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            phase = ReaderPhaseV2.Ready,
            errorMessage = null,
            loadingMore = false,
        ).reduction()
    }

    private fun onPageFailed(
        state: ReaderStateV2,
        event: ReaderEventV2.PageFailed,
    ): ReaderReductionV2 {
        if (event.query != state.query) return state.reduction()
        if (event.staleToken) {
            // The token does not describe this query any more: drop the window and
            // restart from the first page instead of reusing it.
            val query = state.query
            return state.withQuery(query).reduction(
                ReaderEffectV2.LoadPage(query, PageAnchor.Start, append = false),
            )
        }
        if (event.append) {
            return state.copy(
                loadingMore = false,
                bannerMessage = event.message,
                bannerIsError = true,
            ).reduction()
        }
        val empty = state.articles.isEmpty()
        return state.copy(
            phase = if (empty) ReaderPhaseV2.Error else ReaderPhaseV2.Ready,
            errorMessage = event.message.takeIf { empty },
            bannerMessage = event.message.takeIf { !empty },
            bannerIsError = !empty,
            loadingMore = false,
        ).reduction()
    }

    private fun onCountsLoaded(
        state: ReaderStateV2,
        event: ReaderEventV2.CountsLoaded,
    ): ReaderReductionV2 {
        if (event.query != state.query) return state.reduction()
        return state.copy(counts = event.counts).reduction()
    }

    private fun ReaderStateV2.moveFocus(delta: Int): ReaderReductionV2 = copy(
        focusedArticleId = threadFocusMoveV2(
            articles.map { it.id },
            focusedArticleId,
            delta,
        ),
    ).reduction()

    private fun onArticleClicked(
        state: ReaderStateV2,
        event: ReaderEventV2.ArticleClicked,
    ): ReaderReductionV2 {
        if (state.articles.none { it.id == event.articleId }) return state.reduction()
        return state.copy(focusedArticleId = event.articleId)
            .reduction(ReaderEffectV2.OpenArticle(event.articleId))
    }

    private fun onCopyArticleLink(
        state: ReaderStateV2,
        event: ReaderEventV2.CopyArticleLink,
    ): ReaderReductionV2 {
        val article = state.articles.firstOrNull { it.id == event.articleId }
            ?: return state.reduction()
        if (article.link.isBlank()) return state.reduction()
        return state.reduction(ReaderEffectV2.CopyArticleLink(article.link))
    }

    private fun onShareArticle(
        state: ReaderStateV2,
        event: ReaderEventV2.ShareArticle,
    ): ReaderReductionV2 {
        val article = state.articles.firstOrNull { it.id == event.articleId }
            ?: return state.reduction()
        return state.reduction(
            ReaderEffectV2.ShareArticle(
                title = article.title,
                link = article.link,
            ),
        )
    }
}

/** Shared reducer result helper; also used by [ReaderFormReducerV2]. */
internal fun ReaderStateV2.reduction(
    vararg effects: ReaderEffectV2,
): ReaderReductionV2 = ReaderReductionV2(this, effects.toList())
