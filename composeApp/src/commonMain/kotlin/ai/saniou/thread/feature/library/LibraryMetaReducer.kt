package ai.saniou.thread.feature.library

import ai.saniou.thread.domain.model.bookmark.Bookmark

/**
 * Library reducer handlers for the sheets that are not about the list itself:
 * cloud subscription sync (NMB only) and the bookmark name/reminder editor.
 *
 * Kept apart from [LibraryReducer] so the list reducer stays readable; every
 * handler is pure and returns the same [LibraryReduction] the main reducer
 * returns, effects included.
 */

/**
 * Cloud sync is NMB-only. The sheet opens only when the host bound a real
 * subscription set, so the button never promises a sync the source cannot do.
 */
internal fun onOpenSync(state: LibraryState): LibraryReduction =
    if (!state.syncAvailable) state.reduction()
    else state.copy(syncSheetOpen = true, syncMessage = null, syncBusy = false).reduction()

internal fun onSync(
    state: LibraryState,
    effect: LibraryEffect,
): LibraryReduction {
    if (state.syncBusy || !state.syncAvailable) return state.reduction()
    return state.copy(syncBusy = true, syncMessage = null).reduction(effect)
}

// ---- Bookmark name + reminder ----

internal fun onOpenMeta(state: LibraryState, id: String): LibraryReduction {
    val item = state.item(id) ?: return state.reduction()
    val bookmark = item.bookmark as? Bookmark.Quote
    return state.copy(
        metaId = id,
        metaNameDraft = bookmark?.name.orEmpty(),
        // A reminder time already in the past is not one of the presets; keep
        // None so saving does not silently re-arm an expired reminder.
        metaReminderDraft = LibraryReminderChoice.None,
        metaSaving = false,
        detailId = null,
    ).reduction()
}

internal fun onSubmitMeta(state: LibraryState): LibraryReduction {
    val item = state.metaItem ?: return state.reduction()
    if (state.metaSaving) return state.reduction()
    return state.copy(metaSaving = true).reduction(
        LibraryEffect.SaveMeta(
            item = item,
            name = state.metaNameDraft.trim().takeIf { it.isNotEmpty() },
            reminderAtMs = state.metaReminderDraft.afterMillis,
        ),
    )
}

internal fun onMetaSaved(state: LibraryState): LibraryReduction {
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
    ).reduction(LibraryEffect.Notify("已保存收藏信息"))
}

internal fun onMetaSaveFailed(
    state: LibraryState,
    event: LibraryEvent.MetaSaveFailed,
): LibraryReduction {
    val message = event.message ?: "保存收藏信息失败"
    return state.copy(metaSaving = false, bannerMessage = message)
        .reduction(LibraryEffect.Notify(message))
}

internal fun onClearDueReminders(state: LibraryState): LibraryReduction {
    if (state.dueReminderCount <= 0) return state.reduction()
    return state.reduction(LibraryEffect.ClearDueReminders)
}

internal fun onDueRemindersClearFailed(
    state: LibraryState,
    event: LibraryEvent.DueRemindersClearFailed,
): LibraryReduction {
    val message = event.message ?: "清除提醒失败"
    return state.copy(bannerMessage = message).reduction(LibraryEffect.Notify(message))
}
