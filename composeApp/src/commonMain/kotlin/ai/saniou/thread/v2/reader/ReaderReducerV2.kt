package ai.saniou.thread.v2.reader

/**
 * Pure reader reducer. Source selection, filtering, paging bookkeeping,
 * optimistic refresh flags and every dialog transition are data-only; the page
 * and the store never mutate [ReaderStateV2] directly.
 */
object ReaderReducerV2 {

    fun reduce(state: ReaderStateV2, event: ReaderEventV2): ReaderReductionV2 = when (event) {
        ReaderEventV2.Start -> onStart(state)
        ReaderEventV2.Retry -> onRetry(state)
        is ReaderEventV2.SourcesLoaded -> onSourcesLoaded(state, event)
        is ReaderEventV2.SourcesFailed -> onSourcesFailed(state, event)
        is ReaderEventV2.SelectSource -> onSelectSource(state, event)
        is ReaderEventV2.SelectFilter -> state.copy(filter = event.filter).reduction()
        ReaderEventV2.RefreshAll -> onRefreshAll(state)
        is ReaderEventV2.RefreshAllSettled -> onRefreshAllSettled(state, event)
        is ReaderEventV2.RefreshAllFailed -> state.copy(
            refreshingAll = false,
            bannerMessage = event.message,
            bannerIsError = true,
        ).reduction()
        is ReaderEventV2.RefreshSource -> onRefreshSource(state, event)
        is ReaderEventV2.RefreshSourceSettled -> onRefreshSourceSettled(state, event)
        ReaderEventV2.LoadMore -> onLoadMore(state)
        is ReaderEventV2.ArticlesLoaded -> onArticlesLoaded(state, event)
        is ReaderEventV2.ArticlesFailed -> onArticlesFailed(state, event)
        ReaderEventV2.ShowAddSource -> onShowAddSource(state)
        is ReaderEventV2.ShowEditSource -> onShowEditSource(state, event)
        is ReaderEventV2.DialogNameChanged -> state.updateDialog { copy(name = event.value) }
        is ReaderEventV2.DialogUrlChanged -> state.updateDialog { copy(url = event.value) }
        is ReaderEventV2.DialogDescriptionChanged ->
            state.updateDialog { copy(description = event.value) }
        is ReaderEventV2.DialogTypeChanged -> state.updateDialog { copy(type = event.type) }
        is ReaderEventV2.DialogSelectorKeyChanged -> state.updateSelectorRow(event.index) {
            copy(key = event.value)
        }

        is ReaderEventV2.DialogSelectorValueChanged -> state.updateSelectorRow(event.index) {
            copy(value = event.value)
        }

        ReaderEventV2.AddSelectorRow -> state.updateDialog {
            copy(selectors = selectors + ReaderSelectorRowV2())
        }

        is ReaderEventV2.RemoveSelectorRow -> state.updateDialog {
            copy(selectors = selectors.filterIndexed { index, _ -> index != event.index })
        }

        ReaderEventV2.DismissSourceDialog -> onDismissSourceDialog(state)
        ReaderEventV2.SaveSource -> onSaveSource(state)
        is ReaderEventV2.SourceSaved -> onSourceSaved(state, event)
        is ReaderEventV2.SourceSaveFailed -> onSourceSaveFailed(state, event)
        is ReaderEventV2.RequestDeleteSource -> onRequestDeleteSource(state, event)
        ReaderEventV2.CancelDeleteSource -> onCancelDeleteSource(state)
        ReaderEventV2.ConfirmDeleteSource -> onConfirmDeleteSource(state)
        is ReaderEventV2.SourceDeleted -> onSourceDeleted(state, event)
        is ReaderEventV2.SourceDeleteFailed -> onSourceDeleteFailed(state, event)
        ReaderEventV2.ShowExport -> onShowTransfer(state, isImport = false)
        ReaderEventV2.ShowImport -> onShowTransfer(state, isImport = true)
        is ReaderEventV2.TransferFormatChanged -> state.updateTransfer {
            // A generated export belongs to its format; switching formats must
            // not leave an OPML payload under a JSON chip (or vice versa).
            copy(format = event.format, payload = "")
        }
        is ReaderEventV2.TransferPayloadChanged -> state.updateTransfer {
            copy(payload = event.payload)
        }
        ReaderEventV2.TransferSubmit -> onTransferSubmit(state)
        ReaderEventV2.TransferDismiss -> onTransferDismiss(state)
        is ReaderEventV2.ExportSettled -> onExportSettled(state, event)
        is ReaderEventV2.ImportSettled -> onImportSettled(state, event)
        is ReaderEventV2.TransferFailed -> state.copy(
            transferBusy = false,
            transferError = event.message,
        ).reduction()
        ReaderEventV2.TransferCopy -> onTransferCopy(state)
        ReaderEventV2.TransferCopied -> state.copy(
            transferMessage = "已复制到剪贴板",
            transferError = null,
        ).reduction()
        is ReaderEventV2.ArticleClicked -> onArticleClicked(state, event)
        is ReaderEventV2.CopyArticleLink -> onCopyArticleLink(state, event)
        is ReaderEventV2.ShareArticle -> onShareArticle(state, event)
        ReaderEventV2.ArticleLinkCopied -> state.copy(
            bannerMessage = "已复制文章链接",
            bannerIsError = false,
        ).reduction()
        ReaderEventV2.DismissBanner -> state.copy(
            bannerMessage = null,
            bannerIsError = false,
        ).reduction()
    }

    private fun onStart(state: ReaderStateV2): ReaderReductionV2 = state.copy(
        phase = if (state.articles.isEmpty()) ReaderPhaseV2.Loading else ReaderPhaseV2.Ready,
        errorMessage = null,
        sourcesError = null,
        loadingMore = false,
    ).reduction(
        ReaderEffectV2.ReloadSources,
        ReaderEffectV2.LoadArticles(offset = 0, append = false),
    )

    private fun onRetry(state: ReaderStateV2): ReaderReductionV2 {
        val effects = buildList {
            if (state.sourcesError != null || !state.sourcesLoaded) {
                add(ReaderEffectV2.ReloadSources)
            }
            add(ReaderEffectV2.LoadArticles(offset = 0, append = false))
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
        val selected = state.selectedSourceId?.takeIf { it in ids }
        // A source can only disappear by deletion (articles cascade), so rows
        // without a source are stale and must not survive the emission.
        val articles = state.articles.filter { it.sourceId in ids }
        return state.copy(
            sources = event.sources,
            sourcesLoaded = true,
            sourcesError = null,
            selectedSourceId = selected,
            articles = articles,
        ).reduction()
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
        if (state.selectedSourceId == id) return state.reduction()
        return state.copy(selectedSourceId = id).reduction()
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
        val names = state.sources.associate { it.id to it.name }
        val firstFailure = report.failures.entries.firstOrNull()
        val message = when {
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
        val finished = report.refreshedSourceIds + report.failures.keys
        val effects = if (report.refreshedSourceIds.isNotEmpty()) {
            arrayOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 0, append = false))
        } else {
            emptyArray()
        }
        return state.copy(
            refreshingAll = false,
            refreshingSourceIds = state.refreshingSourceIds - finished,
            bannerMessage = message,
            bannerIsError = report.failures.isNotEmpty(),
            loadingMore = false,
        ).reduction(*effects)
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
        val effects = if (failed) {
            emptyArray()
        } else {
            arrayOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 0, append = false))
        }
        return state.copy(
            refreshingSourceIds = state.refreshingSourceIds - event.sourceId,
            bannerMessage = event.message?.let { "刷新「$name」失败：$it" } ?: "「$name」已刷新",
            bannerIsError = failed,
            loadingMore = false,
        ).reduction(*effects)
    }

    private fun onLoadMore(state: ReaderStateV2): ReaderReductionV2 {
        if (!state.hasMore) return state.reduction()
        if (state.loadingMore) return state.reduction()
        if (state.articles.size >= ReaderMaxRecentArticlesV2) return state.reduction()
        return state.copy(loadingMore = true).reduction(
            ReaderEffectV2.LoadArticles(offset = state.nextOffset, append = true),
        )
    }

    private fun onArticlesLoaded(
        state: ReaderStateV2,
        event: ReaderEventV2.ArticlesLoaded,
    ): ReaderReductionV2 {
        val merged = if (event.append) state.articles + event.articles else event.articles
        val articles = merged.distinctBy { it.id }.take(ReaderMaxRecentArticlesV2)
        val hasMore = event.hasMore &&
            event.articles.isNotEmpty() &&
            articles.size < ReaderMaxRecentArticlesV2
        return state.copy(
            articles = articles,
            phase = ReaderPhaseV2.Ready,
            errorMessage = null,
            hasMore = hasMore,
            nextOffset = event.offset + event.articles.size,
            loadingMore = false,
        ).reduction()
    }

    private fun onArticlesFailed(
        state: ReaderStateV2,
        event: ReaderEventV2.ArticlesFailed,
    ): ReaderReductionV2 {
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

    private fun onShowAddSource(state: ReaderStateV2): ReaderReductionV2 = state.copy(
        sourceDialog = ReaderSourceDialogV2(mode = ReaderSourceDialogModeV2.Add),
        pendingDeleteId = null,
    ).reduction()

    private fun onShowEditSource(
        state: ReaderStateV2,
        event: ReaderEventV2.ShowEditSource,
    ): ReaderReductionV2 {
        val source = state.sources.firstOrNull { it.id == event.sourceId }
            ?: return state.reduction()
        return state.copy(
            sourceDialog = ReaderSourceDialogV2(
                mode = ReaderSourceDialogModeV2.Edit,
                sourceId = source.id,
                name = source.name,
                url = source.url,
                type = source.type,
                description = source.description.orEmpty(),
                selectors = source.selectorConfig.map { (key, value) ->
                    ReaderSelectorRowV2(key = key, value = value)
                },
            ),
            pendingDeleteId = null,
        ).reduction()
    }

    private fun onDismissSourceDialog(state: ReaderStateV2): ReaderReductionV2 {
        val dialog = state.sourceDialog ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        return state.copy(sourceDialog = null).reduction()
    }

    private fun onSaveSource(state: ReaderStateV2): ReaderReductionV2 {
        val dialog = state.sourceDialog ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        val name = dialog.name.trim()
        val url = dialog.url.trim()
        val error = when {
            name.isBlank() -> "请填写订阅源名称"
            url.isBlank() -> "请填写订阅地址"
            !url.startsWith("https://") && !url.startsWith("http://") ->
                "订阅地址需以 http:// 或 https:// 开头"

            else -> dialog.selectorError()
        }
        if (error != null) {
            return state.copy(sourceDialog = dialog.copy(error = error)).reduction()
        }
        val next = dialog.copy(
            name = name,
            url = url,
            description = dialog.description.trim(),
            error = null,
            saving = true,
        )
        return state.copy(sourceDialog = next).reduction(
            ReaderEffectV2.SaveSource(next.toDraft()),
        )
    }

    private fun onSourceSaved(
        state: ReaderStateV2,
        event: ReaderEventV2.SourceSaved,
    ): ReaderReductionV2 {
        val exists = state.sources.any { it.id == event.source.id }
        val sources = if (exists) {
            state.sources.map { if (it.id == event.source.id) event.source else it }
        } else {
            state.sources + event.source
        }
        // The repository flow will emit the same list shortly; updating locally
        // keeps the sheet dismissal instant and the source column correct even
        // when a fake port has no flow.
        // The legacy reader refreshes immediately after save, and a new
        // subscription is useless until its first fetch. Refresh through the
        // normal per-source path so the spinner and failure banner stay honest.
        return state.copy(
            sources = sources,
            sourcesLoaded = true,
            sourceDialog = null,
            refreshingSourceIds = state.refreshingSourceIds + event.source.id,
            bannerMessage = if (event.created) {
                "已添加「${event.source.name}」，正在获取文章…"
            } else {
                "已更新「${event.source.name}」，正在刷新…"
            },
            bannerIsError = false,
        ).reduction(
            ReaderEffectV2.LoadArticles(offset = 0, append = false),
            ReaderEffectV2.RefreshSource(event.source.id),
        )
    }

    private fun onSourceSaveFailed(
        state: ReaderStateV2,
        event: ReaderEventV2.SourceSaveFailed,
    ): ReaderReductionV2 {
        val dialog = state.sourceDialog ?: return state.reduction()
        return state.copy(
            sourceDialog = dialog.copy(saving = false, error = event.message),
        ).reduction()
    }

    private fun onRequestDeleteSource(
        state: ReaderStateV2,
        event: ReaderEventV2.RequestDeleteSource,
    ): ReaderReductionV2 {
        if (state.deleting) return state.reduction()
        if (state.sources.none { it.id == event.sourceId }) return state.reduction()
        return state.copy(
            pendingDeleteId = event.sourceId,
            sourceDialog = null,
        ).reduction()
    }

    private fun onCancelDeleteSource(state: ReaderStateV2): ReaderReductionV2 {
        if (state.deleting) return state.reduction()
        return state.copy(pendingDeleteId = null).reduction()
    }

    private fun onConfirmDeleteSource(state: ReaderStateV2): ReaderReductionV2 {
        val id = state.pendingDeleteId ?: return state.reduction()
        if (state.deleting) return state.reduction()
        return state.copy(deleting = true).reduction(ReaderEffectV2.DeleteSource(id))
    }

    private fun onSourceDeleted(
        state: ReaderStateV2,
        event: ReaderEventV2.SourceDeleted,
    ): ReaderReductionV2 {
        val sources = state.sources.filterNot { it.id == event.sourceId }
        return state.copy(
            sources = sources,
            articles = state.articles.filterNot { it.sourceId == event.sourceId },
            selectedSourceId = state.selectedSourceId?.takeIf { it != event.sourceId },
            pendingDeleteId = state.pendingDeleteId?.takeIf { it != event.sourceId },
            deleting = false,
            bannerMessage = "已删除订阅源",
            bannerIsError = false,
        ).reduction(ReaderEffectV2.LoadArticles(offset = 0, append = false))
    }

    private fun onSourceDeleteFailed(
        state: ReaderStateV2,
        event: ReaderEventV2.SourceDeleteFailed,
    ): ReaderReductionV2 = state.copy(
        deleting = false,
        pendingDeleteId = state.pendingDeleteId?.takeIf { it != event.sourceId },
        bannerMessage = "删除订阅源失败：${event.message}",
        bannerIsError = true,
    ).reduction()

    private fun onShowTransfer(state: ReaderStateV2, isImport: Boolean): ReaderReductionV2 =
        state.copy(
            transfer = ReaderTransferV2(isImport = isImport),
            transferBusy = false,
            transferMessage = null,
            transferError = null,
            sourceDialog = null,
            pendingDeleteId = null,
        ).reduction()

    private fun onTransferSubmit(state: ReaderStateV2): ReaderReductionV2 {
        val transfer = state.transfer ?: return state.reduction()
        if (state.transferBusy) return state.reduction()
        if (transfer.isImport && transfer.payload.isBlank()) {
            return state.copy(transferError = "请粘贴订阅文件内容").reduction()
        }
        val effect = if (transfer.isImport) {
            ReaderEffectV2.Import(transfer.payload, transfer.format)
        } else {
            ReaderEffectV2.Export(transfer.format)
        }
        return state.copy(
            transferBusy = true,
            transferError = null,
            transferMessage = null,
        ).reduction(effect)
    }

    private fun onTransferDismiss(state: ReaderStateV2): ReaderReductionV2 {
        if (state.transferBusy) return state.reduction()
        return state.copy(
            transfer = null,
            transferMessage = null,
            transferError = null,
        ).reduction()
    }

    private fun onExportSettled(
        state: ReaderStateV2,
        event: ReaderEventV2.ExportSettled,
    ): ReaderReductionV2 {
        val transfer = state.transfer ?: return state.reduction()
        return state.copy(
            transfer = transfer.copy(payload = event.payload),
            transferBusy = false,
            transferMessage = "已生成 ${transfer.format.label} 订阅文件，可复制内容",
            transferError = null,
        ).reduction()
    }

    private fun onImportSettled(
        state: ReaderStateV2,
        event: ReaderEventV2.ImportSettled,
    ): ReaderReductionV2 {
        val summary = event.summary
        val message = "导入完成：新增 ${summary.added}，更新 ${summary.updated}，" +
            "跳过 ${summary.skipped}"
        return state.copy(
            transferBusy = false,
            transferMessage = message,
            transferError = null,
            bannerMessage = message,
            bannerIsError = false,
        ).reduction(
            ReaderEffectV2.ReloadSources,
            ReaderEffectV2.LoadArticles(offset = 0, append = false),
        )
    }

    private fun onTransferCopy(state: ReaderStateV2): ReaderReductionV2 {
        val payload = state.transfer?.payload.orEmpty()
        if (payload.isBlank()) return state.reduction()
        return state.reduction(ReaderEffectV2.CopyText(payload))
    }

    private fun onArticleClicked(
        state: ReaderStateV2,
        event: ReaderEventV2.ArticleClicked,
    ): ReaderReductionV2 {
        if (state.articles.none { it.id == event.articleId }) return state.reduction()
        return state.reduction(ReaderEffectV2.OpenArticle(event.articleId))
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

    private fun ReaderStateV2.updateDialog(
        transform: ReaderSourceDialogV2.() -> ReaderSourceDialogV2,
    ): ReaderReductionV2 {
        val dialog = sourceDialog ?: return reduction()
        if (dialog.saving) return reduction()
        val next = dialog.transform()
        return copy(sourceDialog = next.copy(error = null)).reduction()
    }

    private fun ReaderStateV2.updateSelectorRow(
        index: Int,
        transform: ReaderSelectorRowV2.() -> ReaderSelectorRowV2,
    ): ReaderReductionV2 {
        val dialog = sourceDialog ?: return reduction()
        if (index !in dialog.selectors.indices) return reduction()
        return updateDialog {
            copy(
                selectors = selectors.mapIndexed { rowIndex, row ->
                    if (rowIndex == index) row.transform() else row
                },
            )
        }
    }

    private fun ReaderStateV2.updateTransfer(
        transform: ReaderTransferV2.() -> ReaderTransferV2,
    ): ReaderReductionV2 {
        val transfer = transfer ?: return reduction()
        if (transferBusy) return reduction()
        return copy(
            transfer = transfer.transform(),
            transferMessage = null,
            transferError = null,
        ).reduction()
    }

    private fun ReaderStateV2.reduction(
        vararg effects: ReaderEffectV2,
    ): ReaderReductionV2 = ReaderReductionV2(this, effects.toList())
}
