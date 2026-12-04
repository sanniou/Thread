package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * The four Inbox filters from the vertical-slice brief.
 *
 * Each one is a repository filter: [Unread] pages with `unreadOnly`, [Mentions]
 * with `kind = MENTION`, [System] with the SYSTEM/ANNOUNCEMENT pair. The loaded
 * window is never filtered client-side, so a chip's list and its count describe
 * the same rows.
 */
enum class InboxFilterKindV2(val label: String) {
    All("全部"),
    Unread("未读"),
    Mentions("提到我"),
    System("系统"),
}

/**
 * One inbox row.
 *
 * [event] is the real repository row (kept for restore-after-delete and the
 * detail sheet). [read] is a presentation flag so mark-read can be applied
 * optimistically and rolled back without rewriting the event.
 */
@Immutable
data class InboxItemV2(
    val event: InboxEvent,
    val sourceName: String,
    val timeLabel: String,
    val absoluteTimeLabel: String = timeLabel,
    val read: Boolean = event.isRead,
    val source: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    val id: String get() = event.id
    val title: String get() = event.title
    val summary: String get() = event.summary
    val kind: InboxKind get() = event.kind
    val sourceId: String get() = event.sourceId
    val actorName: String? get() = event.actorName?.takeIf { it.isNotBlank() }
    val reference: ContentReference? get() = event.reference
    val canonicalUrl: String? get() = event.reference?.canonicalUrl?.takeIf { it.isNotBlank() }

    val mention: Boolean get() = kind == InboxKind.MENTION
    val system: Boolean get() = kind == InboxKind.SYSTEM || kind == InboxKind.ANNOUNCEMENT

    /**
     * True only for reference kinds the host can actually route to. A SOCIAL_POST
     * or unknown kind has no reader destination, so no "open" action is offered.
     */
    val canOpenContent: Boolean
        get() = when (reference?.kind) {
            ContentReferenceKind.TOPIC,
            ContentReferenceKind.COMMENT,
            ContentReferenceKind.ARTICLE,
            -> true

            else -> false
        }
}

/** A deleted row, its list position and the counts it was removed from. */
@Immutable
data class DeletedInboxItemV2(
    val index: Int,
    val item: InboxItemV2,
    val counts: InboxFilterCounts,
    val totalCount: Int,
)

/** Presentation read flag and counts captured before one optimistic mark-read. */
@Immutable
data class MarkReadBackupV2(
    val id: String,
    val read: Boolean,
    val counts: InboxFilterCounts,
)

/** One source in the per-source mute sheet. */
@Immutable
data class InboxMuteSourceV2(
    val sourceId: String,
    val name: String,
    val muted: Boolean,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
)

enum class InboxLoadPhaseV2 { Loading, Ready }

/**
 * The single immutable state of the v2 Inbox page.
 *
 * [items] is everything loaded for the current filter so far (keyset pages merged
 * by id), [totalCount] is the row count the repository reported for the filter,
 * [nextToken] is the opaque position of the next page, and [counts] are the
 * database chip counts. Marking a row read in the Unread
 * view keeps it visible with a read style until the next load; nothing is faked
 * into a different filter.
 *
 * Paging is **forward-only**: [nextToken] is an opaque keyset position and there
 * is no previous token. A backward cursor is not faked.
 */
@Immutable
data class InboxStateV2(
    val items: List<InboxItemV2> = emptyList(),
    val filter: InboxFilterKindV2 = InboxFilterKindV2.All,
    val phase: InboxLoadPhaseV2 = InboxLoadPhaseV2.Loading,
    val errorMessage: String? = null,
    /** Append failure with a footer retry; never replaces the loaded rows. */
    val appendError: String? = null,
    val counts: InboxFilterCounts = InboxFilterCounts(),
    val totalCount: Int = 0,
    /** Opaque keyset position of the next page; null means the walk ended. */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another row exists. */
    val hasMore: Boolean = false,
    /** True while the next page is in flight, so the footer shows a spinner. */
    val loadingMore: Boolean = false,
    val deleted: DeletedInboxItemV2? = null,
    /** Read flags captured before "mark all read", so a failed write can roll back. */
    val readBackup: Map<String, Boolean>? = null,
    val markReadBackup: MarkReadBackupV2? = null,
    /** Row whose detail sheet is open. */
    val detailId: String? = null,
    val muteSheetOpen: Boolean = false,
    val muteSources: List<InboxMuteSourceV2> = emptyList(),
    val muteSourcesLoading: Boolean = false,
    val muteError: String? = null,
    val muteSavingSourceIds: Set<String> = emptySet(),
    /** Real server-sync status; null when this graph has no notification sync. */
    val sync: InboxSyncStatusV2? = null,
) {
    val isInitialLoading: Boolean
        get() = phase == InboxLoadPhaseV2.Loading && items.isEmpty()

    /** Status line copy for the header, or null when there is no sync to report. */
    val syncStatusLabel: String? get() = sync?.statusLabel

    /** Rows of the active filter; the filter already ran in SQL. */
    val visibleItems: List<InboxItemV2> get() = items

    val unreadCount: Int get() = counts.unread

    val detailItem: InboxItemV2? get() = detailId?.let(::item)

    fun count(filter: InboxFilterKindV2): Int = when (filter) {
        InboxFilterKindV2.All -> counts.all
        InboxFilterKindV2.Unread -> counts.unread
        InboxFilterKindV2.Mentions -> counts.mentions
        InboxFilterKindV2.System -> counts.system
    }

    fun item(id: String): InboxItemV2? = items.firstOrNull { it.id == id }

    fun muteSource(sourceId: String): InboxMuteSourceV2? =
        muteSources.firstOrNull { it.sourceId == sourceId }

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        visibleItems.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        filter != InboxFilterKindV2.All && counts.all > 0 -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }
}

/** Inbox page events; every mutation flows through [InboxReducerV2]. */
sealed interface InboxEventV2 {
    data class Loaded(
        val items: List<InboxItemV2>,
        val totalCount: Int,
        val counts: InboxFilterCounts,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
    ) : InboxEventV2

    /**
     * A failed page. [staleToken] means the token no longer describes the filter
     * (the repository rejected it); the reducer restarts from the first page
     * instead of reusing it.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : InboxEventV2
    data class CountsLoaded(val counts: InboxFilterCounts) : InboxEventV2

    /** First page for the active filter; keeps the rows on screen while it loads. */
    data object Refresh : InboxEventV2
    data object Retry : InboxEventV2
    data object LoadMore : InboxEventV2

    data class SelectFilter(val filter: InboxFilterKindV2) : InboxEventV2

    /** Opens the detail sheet (and marks the row read when it was unread). */
    data class ItemClicked(val id: String) : InboxEventV2
    data object CloseDetail : InboxEventV2

    /** Detail action: hand the content reference to the host route grammar. */
    data object OpenContent : InboxEventV2

    /** Detail action: copy the canonical link when the event stored one. */
    data object CopyLink : InboxEventV2

    data class MarkRead(val id: String) : InboxEventV2
    data class MarkReadFailed(val id: String, val message: String? = null) : InboxEventV2
    data object MarkAllRead : InboxEventV2
    data class MarkAllReadFailed(val message: String? = null) : InboxEventV2

    data class Delete(val id: String) : InboxEventV2
    data class DeleteFailed(val id: String, val message: String? = null) : InboxEventV2
    data object UndoDelete : InboxEventV2
    data class RestoreFailed(val id: String, val message: String? = null) : InboxEventV2
    data object DismissUndo : InboxEventV2

    data object OpenMutes : InboxEventV2
    data object CloseMutes : InboxEventV2
    data object RetryMutes : InboxEventV2
    data class MutesLoaded(val sources: List<InboxMuteSourceV2>) : InboxEventV2
    data class MutesFailed(val message: String) : InboxEventV2
    data class SetSourceMuted(val sourceId: String, val muted: Boolean) : InboxEventV2
    data class MuteSettled(val sourceId: String, val muted: Boolean) : InboxEventV2
    data class MuteFailed(val sourceId: String, val message: String? = null) : InboxEventV2

    /** Manual refresh: asks the shared sync loop for one real pass. */
    data object SyncNow : InboxEventV2

    /** Live sync status from [InboxSyncPortV2]; never synthesized locally. */
    data class SyncStatusChanged(val status: InboxSyncStatusV2) : InboxEventV2
}

/** One-shot side effects executed by [InboxStoreV2]. */
sealed interface InboxEffectV2 {
    data class Load(
        val filter: InboxFilterKindV2,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : InboxEffectV2

    data object LoadCounts : InboxEffectV2
    data class OpenItem(val item: InboxItemV2) : InboxEffectV2
    data class CopyLink(val link: String) : InboxEffectV2
    data class PersistRead(val id: String) : InboxEffectV2
    data class PersistAllRead(val filter: InboxFilterKindV2) : InboxEffectV2
    data class DeleteRow(val item: InboxItemV2) : InboxEffectV2
    data class RestoreRow(val event: InboxEvent) : InboxEffectV2
    data object LoadMutes : InboxEffectV2
    data class PersistMute(val sourceId: String, val muted: Boolean) : InboxEffectV2
    /** Run one real sync pass; its result arrives through the status flow. */
    data object RunSync : InboxEffectV2
    data class Notify(val message: String) : InboxEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class InboxReductionV2(
    val state: InboxStateV2,
    val effects: List<InboxEffectV2> = emptyList(),
)
