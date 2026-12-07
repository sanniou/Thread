package ai.saniou.thread.v2.reader

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Add/edit source, delete confirmation and subscription transfer transitions.
 *
 * Extracted from [ReaderReducerV2] so the list/paging reducer stays readable;
 * the top-level reducer delegates here first and returns null for events this
 * file does not own.
 */
internal object ReaderFormReducerV2 {

    fun reduce(state: ReaderStateV2, event: ReaderEventV2): ReaderReductionV2? = when (event) {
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
        is ReaderEventV2.SourceDeleteFailed -> state.copy(
            deleting = false,
            pendingDeleteId = state.pendingDeleteId?.takeIf { it != event.sourceId },
            bannerMessage = "删除订阅源失败：${event.message}",
            bannerIsError = true,
        ).reduction()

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
        is ReaderEventV2.TransferCopyFailed -> state.copy(
            transferMessage = null,
            transferError = event.message?.let { "复制失败：$it" } ?: "复制失败",
        ).reduction()

        else -> null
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
            ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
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
        val articles = state.articles.filterNot { it.sourceId == event.sourceId }
        val selected = state.query.sourceId?.takeIf { it != event.sourceId }
        val base = state.copy(
            sources = sources,
            articles = articles,
            pendingDeleteId = state.pendingDeleteId?.takeIf { it != event.sourceId },
            deleting = false,
            bannerMessage = "已删除订阅源",
            bannerIsError = false,
        )
        if (selected != state.query.sourceId) {
            val query = base.query.copy(sourceId = selected)
            return base.withQuery(query).reduction(
                ReaderEffectV2.ReloadSources,
                ReaderEffectV2.LoadPage(query, anchor = PageAnchor.Start, append = false),
            )
        }
        return base.reduction(
            ReaderEffectV2.ReloadSources,
            ReaderEffectV2.LoadPage(base.query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onShowTransfer(
        state: ReaderStateV2,
        isImport: Boolean,
    ): ReaderReductionV2 = state.copy(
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
            ReaderEffectV2.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onTransferCopy(state: ReaderStateV2): ReaderReductionV2 {
        val payload = state.transfer?.payload.orEmpty()
        if (payload.isBlank()) return state.reduction()
        return state.reduction(ReaderEffectV2.CopyText(payload))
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
}
