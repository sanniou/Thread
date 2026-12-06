package ai.saniou.thread.v2.library

import ai.saniou.thread.domain.model.bookmark.Bookmark

/**
 * Library reducer handlers for the sheets that are not about the list itself:
 * cloud subscription sync (NMB only) and the bookmark name/reminder editor.
 *
 * Kept apart from [LibraryReducerV2] so the list reducer stays readable; every
 * handler is pure and returns the same [LibraryReductionV2] the main reducer
 * returns, effects included.
 */

/**
 * Cloud sync is NMB-only. The sheet opens only when the host bound a real
 * subscription set, so the button never promises a sync the source cannot do.
 */
internal fun onOpenSync(state: LibraryStateV2): LibraryReductionV2 =
    if (!state.syncAvailable) state.reduction()
    else state.copy(syncSheetOpen = true, syncMessage = null, syncBusy = false).reduction()

internal fun onSync(
    state: LibraryStateV2,
    effect: LibraryEffectV2,
): LibraryReductionV2 {
    if (state.syncBusy || !state.syncAvailable) return state.reduction()
    return state.copy(syncBusy = true, syncMessage = null).reduction(effect)
}

// ---- Bookmark name + reminder ----

internal fun onOpenMeta(state: LibraryStateV2, id: String): LibraryReductionV2 {
    val item = state.item(id) ?: return state.reduction()
    val bookmark = item.bookmark as? Bookmark.Quote
    return state.copy(
        metaId = id,
        metaNameDraft = bookmark?.name.orEmpty(),
        // A reminder time already in the past is not one of the presets; keep
        // None so saving does not silently re-arm an expired reminder.
        metaReminderDraft = LibraryReminderChoiceV2.None,
        metaSaving = false,
        detailId = null,
    ).reduction()
}

internal fun onSubmitMeta(state: LibraryStateV2): LibraryReductionV2 {
    val item = state.metaItem ?: return state.reduction()
    if (state.metaSaving) return state.reduction()
    return state.copy(metaSaving = true).reduction(
        LibraryEffectV2.SaveMeta(
            item = item,
            name = state.metaNameDraft.trim().takeIf { it.isNotEmpty() },
            reminderAtMs = state.metaReminderDraft.afterMillis,
        ),
    )
}

internal fun onMetaSaved(state: LibraryStateV2): LibraryReductionV2 {
    val id = state.metaId ?: return state.copy(metaSaving = false).reduction()
    val item = state.item(id)
    val name = state.metaNameDraft.trim().takeIf { it.isNotEmpty() }
    val updated = item?.let { row ->
        val quote = row.bookmark as? Bookmark.Quote
        if (quote == null) {
            row
        } else {
            row.copy(
                bookmark = quote.copy(name = name),
                name = name,
            )
        }
    }
    return state.copy(
        items = if (updated != null) state.items.map { if (it.id == id) updated else it } else state.items,
        metaId = null,
        metaSaving = false,
        bannerMessage = "已保存收藏信息",
    ).reduction(LibraryEffectV2.Notify("已保存收藏信息"))
}

internal fun onMetaSaveFailed(
    state: LibraryStateV2,
    event: LibraryEventV2.MetaSaveFailed,
): LibraryReductionV2 {
    val message = event.message ?: "保存收藏信息失败"
    return state.copy(metaSaving = false, bannerMessage = message)
        .reduction(LibraryEffectV2.Notify(message))
}

internal fun onClearDueReminders(state: LibraryStateV2): LibraryReductionV2 {
    if (state.dueReminderCount <= 0) return state.reduction()
    return state.reduction(LibraryEffectV2.ClearDueReminders)
}

internal fun onDueRemindersClearFailed(
    state: LibraryStateV2,
    event: LibraryEventV2.DueRemindersClearFailed,
): LibraryReductionV2 {
    val message = event.message ?: "清除提醒失败"
    return state.copy(bannerMessage = message).reduction(LibraryEffectV2.Notify(message))
}
