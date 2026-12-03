package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxKind
import androidx.compose.runtime.Immutable

/** The four Inbox filters from the vertical-slice brief. */
enum class InboxFilterKindV2(val label: String) {
    All("全部"),
    Unread("未读"),
    Mentions("提到我"),
    System("系统"),
}

/**
 * One inbox row.
 *
 * [event] is the real repository row and is kept for restore-after-delete (the
 * repository `upsert` re-creates it). [read] is a presentation flag so mark-read
 * can be optimistically applied and rolled back without rewriting the event.
 */
@Immutable
data class InboxItemV2(
    val event: InboxEvent,
    val sourceName: String,
    val timeLabel: String,
    val read: Boolean = event.isRead,
    val source: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    val id: String get() = event.id
    val title: String get() = event.title
    val summary: String get() = event.summary
    val kind: InboxKind get() = event.kind
    val sourceId: String get() = event.sourceId

    val mention: Boolean get() = kind == InboxKind.MENTION
    val system: Boolean get() = kind == InboxKind.SYSTEM || kind == InboxKind.ANNOUNCEMENT
}

/** A deleted row plus its index, for undo and failed-delete restore. */
@Immutable
data class DeletedInboxItemV2(val index: Int, val item: InboxItemV2)

/** Presentation read flag captured before one optimistic mark-read. */
@Immutable
data class MarkReadBackupV2(val id: String, val read: Boolean)

enum class InboxLoadPhaseV2 { Loading, Ready }

/**
 * The single immutable state of the v2 Inbox page.
 *
 * Filters are applied to the bounded recent list in memory; the repository read
 * itself stays a single bounded query ([ai.saniou.thread.domain.repository.InboxRepository.observeRecent]).
 */
@Immutable
data class InboxStateV2(
    val items: List<InboxItemV2> = emptyList(),
    val filter: InboxFilterKindV2 = InboxFilterKindV2.All,
    val phase: InboxLoadPhaseV2 = InboxLoadPhaseV2.Loading,
    val errorMessage: String? = null,
    val deleted: DeletedInboxItemV2? = null,
    /** Read flags captured before "mark all read", so a failed write can roll back. */
    val readBackup: Map<String, Boolean>? = null,
    /** Previous presentation flag for a single optimistic mark-read. */
    val markReadBackup: MarkReadBackupV2? = null,
) {
    val isInitialLoading: Boolean
        get() = phase == InboxLoadPhaseV2.Loading && items.isEmpty()

    val visibleItems: List<InboxItemV2>
        get() = when (filter) {
            InboxFilterKindV2.All -> items
            InboxFilterKindV2.Unread -> items.filterNot { it.read }
            InboxFilterKindV2.Mentions -> items.filter { it.mention }
            InboxFilterKindV2.System -> items.filter { it.system }
        }

    val unreadCount: Int get() = items.count { !it.read }
    val mentionCount: Int get() = items.count { it.mention }
    val systemCount: Int get() = items.count { it.system }

    fun count(filter: InboxFilterKindV2): Int = when (filter) {
        InboxFilterKindV2.All -> items.size
        InboxFilterKindV2.Unread -> unreadCount
        InboxFilterKindV2.Mentions -> mentionCount
        InboxFilterKindV2.System -> systemCount
    }

    fun item(id: String): InboxItemV2? = items.firstOrNull { it.id == id }

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        visibleItems.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        filter != InboxFilterKindV2.All && items.isNotEmpty() -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }
}

/** Inbox page events; every mutation flows through [InboxReducerV2]. */
sealed interface InboxEventV2 {
    data class Loaded(val items: List<InboxItemV2>) : InboxEventV2
    data class LoadFailed(val message: String) : InboxEventV2
    data object Retry : InboxEventV2

    data class SelectFilter(val filter: InboxFilterKindV2) : InboxEventV2

    data class ItemClicked(val id: String) : InboxEventV2
    data class MarkRead(val id: String) : InboxEventV2
    data class MarkReadFailed(val id: String, val message: String? = null) : InboxEventV2
    data object MarkAllRead : InboxEventV2
    data class MarkAllReadFailed(val message: String? = null) : InboxEventV2

    data class Delete(val id: String) : InboxEventV2
    data class DeleteFailed(val id: String, val message: String? = null) : InboxEventV2
    data object UndoDelete : InboxEventV2
    data object DismissUndo : InboxEventV2
}

/** One-shot side effects executed by [InboxStoreV2]. */
sealed interface InboxEffectV2 {
    data class OpenItem(val item: InboxItemV2) : InboxEffectV2
    data class PersistRead(val id: String) : InboxEffectV2
    data object PersistAllRead : InboxEffectV2
    data class DeleteRow(val item: InboxItemV2) : InboxEffectV2
    data class RestoreRow(val event: InboxEvent) : InboxEffectV2
    data class Notify(val message: String) : InboxEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class InboxReductionV2(
    val state: InboxStateV2,
    val effects: List<InboxEffectV2> = emptyList(),
)
