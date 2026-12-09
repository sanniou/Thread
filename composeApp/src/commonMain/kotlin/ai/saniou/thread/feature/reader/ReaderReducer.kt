package ai.saniou.thread.feature.reader

import ai.saniou.coreui.components.patterns.threadFocusEdge
import ai.saniou.coreui.components.patterns.threadFocusMove
import ai.saniou.coreui.components.patterns.threadFocusReconcile
import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Pure reader reducer. Source selection, the executed query, paging
 * bookkeeping, scheduler state, optimistic refresh flags and article actions are
 * data-only; the page and the store never mutate [ReaderState] directly.
 *
 * Form state (add/edit/delete/transfer) is delegated to
 * [ReaderFormReducer] so both files stay reviewable.
 */
object ReaderReducer {

    fun reduce(state: ReaderState, event: ReaderEvent): ReaderReduction {
        ReaderFormReducer.reduce(state, event)?.let { return it }
        ReaderSchedulerReducer.reduce(state, event)?.let { return it }
        return when (event) {
            ReaderEvent.Start -> onStart(state)
            ReaderEvent.Retry -> onRetry(state)
            is ReaderEvent.SourcesLoaded -> onSourcesLoaded(state, event)
            is ReaderEvent.SourcesFailed -> onSourcesFailed(state, event)
            is ReaderEvent.SelectSource -> onSelectSource(state, event)
            is ReaderEvent.SelectFilter -> onSelectFilter(state, event)
            ReaderEvent.ClearFilters -> onClearFilters(state)
            is ReaderEvent.SearchChanged -> onSearchChanged(state, event)
            is ReaderEvent.SearchApplied -> onSearchApplied(state, event)
            ReaderEvent.RefreshAll -> onRefreshAll(state)
            is ReaderEvent.RefreshAllSettled -> onRefreshAllSettled(state, event)
            is ReaderEvent.RefreshAllFailed -> state.copy(
                refreshingAll = false,
                bannerMessage = event.message,
                bannerIsError = true,
            ).reduction()

            is ReaderEvent.RefreshSource -> onRefreshSource(state, event)
            is ReaderEvent.RefreshSourceSettled -> onRefreshSourceSettled(state, event)
            ReaderEvent.ShowScheduler -> state.copy(
                schedulerSheetVisible = true,
                schedulerError = null,
            ).reduction()

            ReaderEvent.DismissScheduler -> state.copy(
                schedulerSheetVisible = false,
                schedulerError = null,
            ).reduction()

            ReaderEvent.LoadMore -> onLoadMore(state)
            is ReaderEvent.PageLoaded -> onPageLoaded(state, event)
            is ReaderEvent.PageFailed -> onPageFailed(state, event)
            is ReaderEvent.CountsLoaded -> onCountsLoaded(state, event)
            is ReaderEvent.ArticleClicked -> onArticleClicked(state, event)
            ReaderEvent.FocusNext -> state.moveFocus(1)
            ReaderEvent.FocusPrevious -> state.moveFocus(-1)
            ReaderEvent.FocusFirst -> state.copy(
                focusedArticleId = threadFocusEdge(state.articles.map { it.id }, last = false),
            ).reduction()
            ReaderEvent.FocusLast -> state.copy(
                focusedArticleId = threadFocusEdge(state.articles.map { it.id }, last = true),
            ).reduction()
            ReaderEvent.OpenFocused -> state.focusedArticleId
                ?.let { onArticleClicked(state, ReaderEvent.ArticleClicked(it)) }
                ?: state.reduction()
            is ReaderEvent.CopyArticleLink -> onCopyArticleLink(state, event)
            is ReaderEvent.ShareArticle -> onShareArticle(state, event)
            ReaderEvent.ArticleLinkCopied -> state.copy(
                bannerMessage = "已复制文章链接",
                bannerIsError = false,
            ).reduction()
            is ReaderEvent.ArticleLinkCopyFailed -> state.copy(
                bannerMessage = event.message?.let { "复制失败：$it" } ?: "复制失败",
                bannerIsError = true,
            ).reduction()
            ReaderEvent.ArticleShared -> state.copy(
                bannerMessage = "已分享",
                bannerIsError = false,
            ).reduction()
            is ReaderEvent.ArticleShareFailed -> state.copy(
                bannerMessage = event.message?.let { "分享失败：$it" } ?: "分享失败",
                bannerIsError = true,
            ).reduction()

            ReaderEvent.DismissBanner -> state.copy(
                bannerMessage = null,
                bannerIsError = false,
            ).reduction()

            is ReaderEvent.SchedulerStateLoaded,
            ReaderEvent.RefreshDueNow,
            is ReaderEvent.RefreshDueSettled,
            is ReaderEvent.RefreshDueFailed,
            is ReaderEvent.SetSourceAutoRefresh,
            is ReaderEvent.SetSourceRefreshInterval,
            is ReaderEvent.SourceRefreshSaved,
            is ReaderEvent.SourceRefreshSaveFailed,
            is ReaderEvent.ShowAddSource,
            is ReaderEvent.ShowEditSource,
            is ReaderEvent.DialogNameChanged,
            is ReaderEvent.DialogUrlChanged,
            is ReaderEvent.DialogDescriptionChanged,
            is ReaderEvent.DialogTypeChanged,
            is ReaderEvent.DialogSelectorKeyChanged,
            is ReaderEvent.DialogSelectorValueChanged,
            ReaderEvent.AddSelectorRow,
            is ReaderEvent.RemoveSelectorRow,
            ReaderEvent.DismissSourceDialog,
            ReaderEvent.SaveSource,
            is ReaderEvent.SourceSaved,
            is ReaderEvent.SourceSaveFailed,
            is ReaderEvent.RequestDeleteSource,
            ReaderEvent.CancelDeleteSource,
            ReaderEvent.ConfirmDeleteSource,
            is ReaderEvent.SourceDeleted,
            is ReaderEvent.SourceDeleteFailed,
            ReaderEvent.ShowExport,
            ReaderEvent.ShowImport,
            is ReaderEvent.TransferFormatChanged,
            is ReaderEvent.TransferPayloadChanged,
            ReaderEvent.TransferSubmit,
            ReaderEvent.TransferDismiss,
            is ReaderEvent.ExportSettled,
            is ReaderEvent.ImportSettled,
            is ReaderEvent.TransferFailed,
            ReaderEvent.TransferCopy,
            ReaderEvent.TransferCopied,
            is ReaderEvent.TransferCopyFailed,
            -> error("Delegated reader event reached the list reducer: $event")
        }
    }

    private fun onStart(state: ReaderState): ReaderReduction = state.copy(
        phase = if (state.articles.isEmpty()) ReaderPhase.Loading else ReaderPhase.Ready,
        errorMessage = null,
        sourcesError = null,
        loadingMore = false,
    ).reduction(
        ReaderEffect.ReloadSources,
        ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
    )

    private fun onRetry(state: ReaderState): ReaderReduction {
        val effects = buildList {
            if (state.sourcesError != null || !state.sourcesLoaded) {
                add(ReaderEffect.ReloadSources)
            }
            add(ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
        }
        return state.copy(
            phase = if (state.articles.isEmpty()) ReaderPhase.Loading else ReaderPhase.Ready,
            errorMessage = null,
            sourcesError = null,
            bannerMessage = null,
            bannerIsError = false,
            loadingMore = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun onSourcesLoaded(
        state: ReaderState,
        event: ReaderEvent.SourcesLoaded,
    ): ReaderReduction {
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
                ReaderEffect.LoadPage(query, anchor = PageAnchor.Start, append = false),
            )
        }
        // Rows vanished with a deleted source: the loaded window no longer maps
        // to the stored order, so restart the page instead of appending later.
        if (articles.size != state.articles.size) {
            return base.reduction(
                ReaderEffect.LoadPage(base.query, anchor = PageAnchor.Start, append = false),
            )
        }
        return base.reduction()
    }

    private fun onSourcesFailed(
        state: ReaderState,
        event: ReaderEvent.SourcesFailed,
    ): ReaderReduction = state.copy(
        sourcesError = event.message,
        bannerMessage = "订阅源列表读取失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onSelectSource(
        state: ReaderState,
        event: ReaderEvent.SelectSource,
    ): ReaderReduction {
        val id = event.sourceId
        if (id != null && state.sources.none { it.id == id }) return state.reduction()
        if (state.query.sourceId == id) return state.reduction()
        val query = state.query.copy(sourceId = id)
        return state.withQuery(query).reduction(
            ReaderEffect.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onSelectFilter(
        state: ReaderState,
        event: ReaderEvent.SelectFilter,
    ): ReaderReduction {
        if (state.query.filter == event.filter) return state.reduction()
        val query = state.query.copy(filter = event.filter)
        return state.withQuery(query).reduction(
            ReaderEffect.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onClearFilters(state: ReaderState): ReaderReduction {
        if (!state.hasActiveFilters && state.searchInput.isBlank()) return state.reduction()
        val query = ReaderArticleQuery()
        return state.copy(searchInput = "").withQuery(query).reduction(
            ReaderEffect.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onSearchChanged(
        state: ReaderState,
        event: ReaderEvent.SearchChanged,
    ): ReaderReduction = state.copy(searchInput = event.text).reduction(
        ReaderEffect.ApplySearch(event.text),
    )

    private fun onSearchApplied(
        state: ReaderState,
        event: ReaderEvent.SearchApplied,
    ): ReaderReduction {
        val normalized = event.text.trim()
        // A debounce that lost the race with newer keystrokes must not page.
        if (normalized != state.searchInput.trim()) return state.reduction()
        if (normalized == state.query.search) return state.reduction()
        val query = state.query.copy(search = normalized)
        return state.withQuery(query).reduction(
            ReaderEffect.LoadPage(query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onRefreshAll(state: ReaderState): ReaderReduction {
        if (state.refreshingAll || state.sources.isEmpty()) return state.reduction()
        return state.copy(
            refreshingAll = true,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(ReaderEffect.RefreshAll)
    }

    private fun onRefreshAllSettled(
        state: ReaderState,
        event: ReaderEvent.RefreshAllSettled,
    ): ReaderReduction {
        val report = event.report
        val message = refreshReportMessage(state.sources, report)
        val finished = report.refreshedSourceIds + report.failures.keys
        val effects = buildList {
            if (report.refreshedSourceIds.isNotEmpty()) {
                add(ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
                add(ReaderEffect.ReloadSources)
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
        sources: List<ReaderSource>,
        report: ReaderRefreshReport,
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
        state: ReaderState,
        event: ReaderEvent.RefreshSource,
    ): ReaderReduction {
        val id = event.sourceId
        if (id.isBlank() || state.sources.none { it.id == id }) return state.reduction()
        if (id in state.refreshingSourceIds) return state.reduction()
        return state.copy(
            refreshingSourceIds = state.refreshingSourceIds + id,
            bannerMessage = null,
            bannerIsError = false,
        ).reduction(ReaderEffect.RefreshSource(id))
    }

    private fun onRefreshSourceSettled(
        state: ReaderState,
        event: ReaderEvent.RefreshSourceSettled,
    ): ReaderReduction {
        val name = state.sources.firstOrNull { it.id == event.sourceId }?.name
            ?: event.sourceId
        val failed = event.message != null
        val effects = buildList {
            if (!failed) {
                add(ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false))
                add(ReaderEffect.ReloadSources)
            }
        }
        return state.copy(
            refreshingSourceIds = state.refreshingSourceIds - event.sourceId,
            bannerMessage = event.message?.let { "刷新「$name」失败：$it" } ?: "「$name」已刷新",
            bannerIsError = failed,
            loadingMore = false,
        ).reduction(*effects.toTypedArray())
    }

    private fun onLoadMore(state: ReaderState): ReaderReduction {
        // Appending continues after the token the previous page returned; the
        // store retries with this exact token, never with an offset.
        val token = state.nextToken ?: return state.reduction()
        if (!state.hasMore) return state.reduction()
        if (state.loadingMore) return state.reduction()
        return state.copy(loadingMore = true).reduction(
            ReaderEffect.LoadPage(state.query, PageAnchor.After(token), append = true),
        )
    }

    private fun onPageLoaded(
        state: ReaderState,
        event: ReaderEvent.PageLoaded,
    ): ReaderReduction {
        // A page for a query the user already left must never mix rows.
        if (event.query != state.query) return state.reduction()
        val merged = if (event.append) state.articles + event.items else event.items
        val articles = merged.distinctBy { it.id }
        val total = maxOf(event.totalCount, articles.size)
        return state.copy(
            articles = articles,
            focusedArticleId = threadFocusReconcile(
                articles.map { it.id },
                state.focusedArticleId,
                state.articles.indexOfFirst { it.id == state.focusedArticleId },
            ),
            totalCount = total,
            nextToken = event.nextToken,
            hasMore = event.hasMore,
            phase = ReaderPhase.Ready,
            errorMessage = null,
            loadingMore = false,
        ).reduction()
    }

    private fun onPageFailed(
        state: ReaderState,
        event: ReaderEvent.PageFailed,
    ): ReaderReduction {
        if (event.query != state.query) return state.reduction()
        if (event.staleToken) {
            // The token does not describe this query any more: drop the window and
            // restart from the first page instead of reusing it.
            val query = state.query
            return state.withQuery(query).reduction(
                ReaderEffect.LoadPage(query, PageAnchor.Start, append = false),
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
            phase = if (empty) ReaderPhase.Error else ReaderPhase.Ready,
            errorMessage = event.message.takeIf { empty },
            bannerMessage = event.message.takeIf { !empty },
            bannerIsError = !empty,
            loadingMore = false,
        ).reduction()
    }

    private fun onCountsLoaded(
        state: ReaderState,
        event: ReaderEvent.CountsLoaded,
    ): ReaderReduction {
        if (event.query != state.query) return state.reduction()
        return state.copy(counts = event.counts).reduction()
    }

    private fun ReaderState.moveFocus(delta: Int): ReaderReduction = copy(
        focusedArticleId = threadFocusMove(
            articles.map { it.id },
            focusedArticleId,
            delta,
        ),
    ).reduction()

    private fun onArticleClicked(
        state: ReaderState,
        event: ReaderEvent.ArticleClicked,
    ): ReaderReduction {
        if (state.articles.none { it.id == event.articleId }) return state.reduction()
        return state.copy(focusedArticleId = event.articleId)
            .reduction(ReaderEffect.OpenArticle(event.articleId))
    }

    private fun onCopyArticleLink(
        state: ReaderState,
        event: ReaderEvent.CopyArticleLink,
    ): ReaderReduction {
        val article = state.articles.firstOrNull { it.id == event.articleId }
            ?: return state.reduction()
        if (article.link.isBlank()) return state.reduction()
        return state.reduction(ReaderEffect.CopyArticleLink(article.link))
    }

    private fun onShareArticle(
        state: ReaderState,
        event: ReaderEvent.ShareArticle,
    ): ReaderReduction {
        val article = state.articles.firstOrNull { it.id == event.articleId }
            ?: return state.reduction()
        return state.reduction(
            ReaderEffect.ShareArticle(
                title = article.title,
                link = article.link,
            ),
        )
    }
}

/** Shared reducer result helper; also used by [ReaderFormReducer]. */
internal fun ReaderState.reduction(
    vararg effects: ReaderEffect,
): ReaderReduction = ReaderReduction(this, effects.toList())
