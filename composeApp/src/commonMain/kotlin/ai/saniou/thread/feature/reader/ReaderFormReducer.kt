package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageAnchor

/**
 * Add/edit source, delete confirmation and subscription transfer transitions.
 *
 * Extracted from [ReaderReducer] so the list/paging reducer stays readable;
 * the top-level reducer delegates here first and returns null for events this
 * file does not own.
 */
internal object ReaderFormReducer {

    fun reduce(state: ReaderState, event: ReaderEvent): ReaderReduction? = when (event) {
        ReaderEvent.ShowAddSource -> onShowAddSource(state)
        is ReaderEvent.ShowEditSource -> onShowEditSource(state, event)
        is ReaderEvent.DialogNameChanged -> state.updateDialog { copy(name = event.value) }
        is ReaderEvent.DialogUrlChanged -> state.updateDialog { copy(url = event.value) }
        is ReaderEvent.DialogDescriptionChanged ->
            state.updateDialog { copy(description = event.value) }

        is ReaderEvent.DialogTypeChanged -> state.updateDialog { copy(type = event.type) }
        is ReaderEvent.DialogSelectorKeyChanged -> state.updateSelectorRow(event.index) {
            copy(key = event.value)
        }

        is ReaderEvent.DialogSelectorValueChanged -> state.updateSelectorRow(event.index) {
            copy(value = event.value)
        }

        ReaderEvent.AddSelectorRow -> state.updateDialog {
            copy(selectors = selectors + ReaderSelectorRow())
        }

        is ReaderEvent.RemoveSelectorRow -> state.updateDialog {
            copy(selectors = selectors.filterIndexed { index, _ -> index != event.index })
        }

        ReaderEvent.DismissSourceDialog -> onDismissSourceDialog(state)
        ReaderEvent.SaveSource -> onSaveSource(state)
        is ReaderEvent.SourceSaved -> onSourceSaved(state, event)
        is ReaderEvent.SourceSaveFailed -> onSourceSaveFailed(state, event)
        is ReaderEvent.RequestDeleteSource -> onRequestDeleteSource(state, event)
        ReaderEvent.CancelDeleteSource -> onCancelDeleteSource(state)
        ReaderEvent.ConfirmDeleteSource -> onConfirmDeleteSource(state)
        is ReaderEvent.SourceDeleted -> onSourceDeleted(state, event)
        is ReaderEvent.SourceDeleteFailed -> state.copy(
            deleting = false,
            pendingDeleteId = state.pendingDeleteId?.takeIf { it != event.sourceId },
            bannerMessage = "删除订阅源失败：${event.message}",
            bannerIsError = true,
        ).reduction()

        ReaderEvent.ShowExport -> onShowTransfer(state, isImport = false)
        ReaderEvent.ShowImport -> onShowTransfer(state, isImport = true)
        is ReaderEvent.TransferFormatChanged -> state.updateTransfer {
            // A generated export belongs to its format; switching formats must
            // not leave an OPML payload under a JSON chip (or vice versa).
            copy(format = event.format, payload = "")
        }
        is ReaderEvent.TransferPayloadChanged -> state.updateTransfer {
            copy(payload = event.payload)
        }
        ReaderEvent.TransferSubmit -> onTransferSubmit(state)
        ReaderEvent.TransferDismiss -> onTransferDismiss(state)
        is ReaderEvent.ExportSettled -> onExportSettled(state, event)
        is ReaderEvent.ImportSettled -> onImportSettled(state, event)
        is ReaderEvent.TransferFailed -> state.copy(
            transferBusy = false,
            transferError = event.message,
        ).reduction()

        ReaderEvent.TransferCopy -> onTransferCopy(state)
        ReaderEvent.TransferCopied -> state.copy(
            transferMessage = "已复制到剪贴板",
            transferError = null,
        ).reduction()
        is ReaderEvent.TransferCopyFailed -> state.copy(
            transferMessage = null,
            transferError = event.message?.let { "复制失败：$it" } ?: "复制失败",
        ).reduction()

        else -> null
    }

    private fun onShowAddSource(state: ReaderState): ReaderReduction = state.copy(
        sourceDialog = ReaderSourceDialog(mode = ReaderSourceDialogMode.Add),
        pendingDeleteId = null,
    ).reduction()

    private fun onShowEditSource(
        state: ReaderState,
        event: ReaderEvent.ShowEditSource,
    ): ReaderReduction {
        val source = state.sources.firstOrNull { it.id == event.sourceId }
            ?: return state.reduction()
        return state.copy(
            sourceDialog = ReaderSourceDialog(
                mode = ReaderSourceDialogMode.Edit,
                sourceId = source.id,
                name = source.name,
                url = source.url,
                type = source.type,
                description = source.description.orEmpty(),
                selectors = source.selectorConfig.map { (key, value) ->
                    ReaderSelectorRow(key = key, value = value)
                },
            ),
            pendingDeleteId = null,
        ).reduction()
    }

    private fun onDismissSourceDialog(state: ReaderState): ReaderReduction {
        val dialog = state.sourceDialog ?: return state.reduction()
        if (dialog.saving) return state.reduction()
        return state.copy(sourceDialog = null).reduction()
    }

    private fun onSaveSource(state: ReaderState): ReaderReduction {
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
            ReaderEffect.SaveSource(next.toDraft()),
        )
    }

    private fun onSourceSaved(
        state: ReaderState,
        event: ReaderEvent.SourceSaved,
    ): ReaderReduction {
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
            ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
            ReaderEffect.RefreshSource(event.source.id),
        )
    }

    private fun onSourceSaveFailed(
        state: ReaderState,
        event: ReaderEvent.SourceSaveFailed,
    ): ReaderReduction {
        val dialog = state.sourceDialog ?: return state.reduction()
        return state.copy(
            sourceDialog = dialog.copy(saving = false, error = event.message),
        ).reduction()
    }

    private fun onRequestDeleteSource(
        state: ReaderState,
        event: ReaderEvent.RequestDeleteSource,
    ): ReaderReduction {
        if (state.deleting) return state.reduction()
        if (state.sources.none { it.id == event.sourceId }) return state.reduction()
        return state.copy(
            pendingDeleteId = event.sourceId,
            sourceDialog = null,
        ).reduction()
    }

    private fun onCancelDeleteSource(state: ReaderState): ReaderReduction {
        if (state.deleting) return state.reduction()
        return state.copy(pendingDeleteId = null).reduction()
    }

    private fun onConfirmDeleteSource(state: ReaderState): ReaderReduction {
        val id = state.pendingDeleteId ?: return state.reduction()
        if (state.deleting) return state.reduction()
        return state.copy(deleting = true).reduction(ReaderEffect.DeleteSource(id))
    }

    private fun onSourceDeleted(
        state: ReaderState,
        event: ReaderEvent.SourceDeleted,
    ): ReaderReduction {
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
                ReaderEffect.ReloadSources,
                ReaderEffect.LoadPage(query, anchor = PageAnchor.Start, append = false),
            )
        }
        return base.reduction(
            ReaderEffect.ReloadSources,
            ReaderEffect.LoadPage(base.query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onShowTransfer(
        state: ReaderState,
        isImport: Boolean,
    ): ReaderReduction = state.copy(
        transfer = ReaderTransfer(isImport = isImport),
        transferBusy = false,
        transferMessage = null,
        transferError = null,
        sourceDialog = null,
        pendingDeleteId = null,
    ).reduction()

    private fun onTransferSubmit(state: ReaderState): ReaderReduction {
        val transfer = state.transfer ?: return state.reduction()
        if (state.transferBusy) return state.reduction()
        if (transfer.isImport && transfer.payload.isBlank()) {
            return state.copy(transferError = "请粘贴订阅文件内容").reduction()
        }
        val effect = if (transfer.isImport) {
            ReaderEffect.Import(transfer.payload, transfer.format)
        } else {
            ReaderEffect.Export(transfer.format)
        }
        return state.copy(
            transferBusy = true,
            transferError = null,
            transferMessage = null,
        ).reduction(effect)
    }

    private fun onTransferDismiss(state: ReaderState): ReaderReduction {
        if (state.transferBusy) return state.reduction()
        return state.copy(
            transfer = null,
            transferMessage = null,
            transferError = null,
        ).reduction()
    }

    private fun onExportSettled(
        state: ReaderState,
        event: ReaderEvent.ExportSettled,
    ): ReaderReduction {
        val transfer = state.transfer ?: return state.reduction()
        return state.copy(
            transfer = transfer.copy(payload = event.payload),
            transferBusy = false,
            transferMessage = "已生成 ${transfer.format.label} 订阅文件，可复制内容",
            transferError = null,
        ).reduction()
    }

    private fun onImportSettled(
        state: ReaderState,
        event: ReaderEvent.ImportSettled,
    ): ReaderReduction {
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
            ReaderEffect.ReloadSources,
            ReaderEffect.LoadPage(state.query, anchor = PageAnchor.Start, append = false),
        )
    }

    private fun onTransferCopy(state: ReaderState): ReaderReduction {
        val payload = state.transfer?.payload.orEmpty()
        if (payload.isBlank()) return state.reduction()
        return state.reduction(ReaderEffect.CopyText(payload))
    }

    private fun ReaderState.updateDialog(
        transform: ReaderSourceDialog.() -> ReaderSourceDialog,
    ): ReaderReduction {
        val dialog = sourceDialog ?: return reduction()
        if (dialog.saving) return reduction()
        val next = dialog.transform()
        return copy(sourceDialog = next.copy(error = null)).reduction()
    }

    private fun ReaderState.updateSelectorRow(
        index: Int,
        transform: ReaderSelectorRow.() -> ReaderSelectorRow,
    ): ReaderReduction {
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

    private fun ReaderState.updateTransfer(
        transform: ReaderTransfer.() -> ReaderTransfer,
    ): ReaderReduction {
        val transfer = transfer ?: return reduction()
        if (transferBusy) return reduction()
        return copy(
            transfer = transfer.transform(),
            transferMessage = null,
            transferError = null,
        ).reduction()
    }
}
