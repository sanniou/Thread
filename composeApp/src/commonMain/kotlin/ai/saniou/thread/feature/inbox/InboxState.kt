package ai.saniou.thread.feature.inbox

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent as DomainInboxEvent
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
enum class InboxFilterKind(val label: String) {
    All("全部"),
    Unread("未读"),
    Mentions("提到我"),
    System("系统"),
}

/**
 * Calendar bucket derived from the row's real `occurredAt` and the host clock.
 *
 * The repository order is `priority DESC, occurredAt DESC, id ASC`, so a
 * high-priority older row can end the current day run. [InboxState.sections]
 * therefore emits a header whenever the bucket changes instead of moving rows
 * around; the bucket itself is never guessed from a label or a list index.
 */
enum class InboxDayBucket(val label: String) {
    Today("今天"),
    Yesterday("昨天"),
    Earlier("更早"),
}

/** One contiguous day run: a real header plus the rows that follow it. */
@Immutable
data class InboxSection(
    val key: String,
    val bucket: InboxDayBucket,
    val items: List<InboxItem>,
)

/**
 * One inbox row.
 *
 * [event] is the real repository row (kept for restore-after-delete and the
 * detail sheet). [read] is a presentation flag so mark-read can be applied
 * optimistically and rolled back without rewriting the event. [dayBucket] is
 * computed from the event's real timestamp at load time.
 */
@Immutable
data class InboxItem(
    val event: DomainInboxEvent,
    val sourceName: String,
    val timeLabel: String,
    val absoluteTimeLabel: String = timeLabel,
    val read: Boolean = event.isRead,
    val source: ThreadSourceV2 = ThreadSourceV2.Feed,
    val dayBucket: InboxDayBucket,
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
data class DeletedInboxItem(
    val index: Int,
    val item: InboxItem,
    val counts: InboxFilterCounts,
    val totalCount: Int,
)

/** Presentation read flag and counts captured before one optimistic mark-read. */
@Immutable
data class MarkReadBackup(
    val id: String,
    val read: Boolean,
    val counts: InboxFilterCounts,
)

/** One source in the per-source mute sheet. */
@Immutable
data class InboxMuteSource(
    val sourceId: String,
    val name: String,
    val muted: Boolean,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
)

enum class InboxLoadPhase { Loading, Ready }

/**
 * The single immutable state of the Inbox page.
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
data class InboxState(
    val items: List<InboxItem> = emptyList(),
    val filter: InboxFilterKind = InboxFilterKind.All,
    val phase: InboxLoadPhase = InboxLoadPhase.Loading,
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
    val deleted: DeletedInboxItem? = null,
    /** Read flags captured before "mark all read", so a failed write can roll back. */
    val readBackup: Map<String, Boolean>? = null,
    val markReadBackup: MarkReadBackup? = null,
    /** Row whose detail sheet is open. */
    val detailId: String? = null,
    /** Roving keyboard cursor for J/K; reducer state, never Compose focus. */
    val focusedId: String? = null,
    val muteSheetOpen: Boolean = false,
    val muteSources: List<InboxMuteSource> = emptyList(),
    val muteSourcesLoading: Boolean = false,
    val muteError: String? = null,
    val muteSavingSourceIds: Set<String> = emptySet(),
    /** Real server-sync status; null when this graph has no notification sync. */
    val sync: InboxSyncStatus? = null,
    /** Reads that reached the local database but not the source server. */
    val serverReadFailures: List<InboxServerReadFailure> = emptyList(),
    /** Sources whose server read retry is in flight. */
    val retryingServerReadSourceIds: Set<String> = emptySet(),
    /** Source announcement, hidden when absent/disabled/already read. */
    val notice: InboxNotice? = null,
    val noticeDismissing: Boolean = false,
    val noticeError: String? = null,
) {
    val isInitialLoading: Boolean
        get() = phase == InboxLoadPhase.Loading && items.isEmpty()

    /** Status line copy for the header, or null when there is no sync to report. */
    val syncStatusLabel: String? get() = sync?.statusLabel

    /** Rows of the active filter; the filter already ran in SQL. */
    val visibleItems: List<InboxItem> get() = items

    /**
     * Contiguous day runs of the loaded window. Keys are the first row's id plus
     * the bucket, so appending a page never renumbers an existing header and the
     * lazy list keeps its keys stable across pagination.
     */
    val sections: List<InboxSection>
        get() {
            if (items.isEmpty()) return emptyList()
            val sections = ArrayList<InboxSection>()
            var start = 0
            while (start < items.size) {
                val bucket = items[start].dayBucket
                var end = start + 1
                while (end < items.size && items[end].dayBucket == bucket) end += 1
                sections += InboxSection(
                    key = "${items[start].id}:${bucket.name}",
                    bucket = bucket,
                    items = items.subList(start, end),
                )
                start = end
            }
            return sections
        }

    /** Notice visible only when the repository says enabled and unread. */
    val visibleNotice: InboxNotice?
        get() = notice?.takeIf { it.enabled && !it.read && it.content.isNotBlank() }

    val unreadCount: Int get() = counts.unread

    val detailItem: InboxItem? get() = detailId?.let(::item)

    fun count(filter: InboxFilterKind): Int = when (filter) {
        InboxFilterKind.All -> counts.all
        InboxFilterKind.Unread -> counts.unread
        InboxFilterKind.Mentions -> counts.mentions
        InboxFilterKind.System -> counts.system
    }

    fun item(id: String): InboxItem? = items.firstOrNull { it.id == id }

    fun muteSource(sourceId: String): InboxMuteSource? =
        muteSources.firstOrNull { it.sourceId == sourceId }

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        visibleItems.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        filter != InboxFilterKind.All && counts.all > 0 -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }
}

/** Inbox page events; every mutation flows through [InboxReducer]. */
sealed interface InboxEvent {
    data class Loaded(
        val items: List<InboxItem>,
        val totalCount: Int,
        val counts: InboxFilterCounts,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
    ) : InboxEvent

    /**
     * A failed page. [staleToken] means the token no longer describes the filter
     * (the repository rejected it); the reducer restarts from the first page
     * instead of reusing it.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : InboxEvent
    data class CountsLoaded(val counts: InboxFilterCounts) : InboxEvent

    /** First page for the active filter; keeps the rows on screen while it loads. */
    data object Refresh : InboxEvent
    data object Retry : InboxEvent
    data object LoadMore : InboxEvent

    data class SelectFilter(val filter: InboxFilterKind) : InboxEvent

    /** Opens the detail sheet (and marks the row read when it was unread). */
    data class ItemClicked(val id: String) : InboxEvent

    // ---- Roving list cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : InboxEvent
    data object FocusPrevious : InboxEvent
    data object FocusFirst : InboxEvent
    data object FocusLast : InboxEvent

    /** Enter: open the focused row's detail sheet. */
    data object OpenFocused : InboxEvent

    /** O: open the focused row's content in the reading pane. */
    data object OpenFocusedInPane : InboxEvent
    data object CloseDetail : InboxEvent

    /** Detail action: hand the content reference to the host route grammar. */
    data object OpenContent : InboxEvent

    /** Detail action: copy the canonical link when the event stored one. */
    data object CopyLink : InboxEvent

    data class MarkRead(val id: String) : InboxEvent
    data class MarkReadFailed(val id: String, val message: String? = null) : InboxEvent
    /** Local write succeeded; the optimistic flag is now the stored truth. */
    data class MarkReadSettled(val id: String) : InboxEvent
    data object MarkAllRead : InboxEvent
    data class MarkAllReadFailed(val message: String? = null) : InboxEvent
    data object MarkAllReadSettled : InboxEvent

    /** Local write succeeded; these server calls did not. The rows stay read. */
    data class ServerReadFailed(val failures: List<InboxServerReadFailure>) : InboxEvent
    data class RetryServerRead(val failure: InboxServerReadFailure) : InboxEvent
    data class ServerReadRetrySettled(val failure: InboxServerReadFailure) : InboxEvent
    data class ServerReadRetryFailed(val failure: InboxServerReadFailure) : InboxEvent
    data class DismissServerReadFailure(val sourceId: String) : InboxEvent

    /** The real source announcement arrived (or was cleared). */
    data class NoticeLoaded(val notice: InboxNotice?) : InboxEvent
    data object DismissNotice : InboxEvent
    data class NoticeDismissed(val id: String) : InboxEvent
    data class NoticeDismissFailed(val message: String? = null) : InboxEvent

    data class Delete(val id: String) : InboxEvent
    data class DeleteFailed(val id: String, val message: String? = null) : InboxEvent
    data object UndoDelete : InboxEvent
    data class RestoreFailed(val id: String, val message: String? = null) : InboxEvent
    data object DismissUndo : InboxEvent

    data object OpenMutes : InboxEvent
    data object CloseMutes : InboxEvent
    data object RetryMutes : InboxEvent
    data class MutesLoaded(val sources: List<InboxMuteSource>) : InboxEvent
    data class MutesFailed(val message: String) : InboxEvent
    data class SetSourceMuted(val sourceId: String, val muted: Boolean) : InboxEvent
    data class MuteSettled(val sourceId: String, val muted: Boolean) : InboxEvent
    data class MuteFailed(val sourceId: String, val message: String? = null) : InboxEvent

    /** Manual refresh: asks the shared sync loop for one real pass. */
    data object SyncNow : InboxEvent

    /** Live sync status from [InboxSyncPort]; never synthesized locally. */
    data class SyncStatusChanged(val status: InboxSyncStatus) : InboxEvent
}

/** One-shot side effects executed by [InboxStore]. */
sealed interface InboxEffect {
    data class Load(
        val filter: InboxFilterKind,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : InboxEffect

    data object LoadCounts : InboxEffect
    data class OpenItem(val item: InboxItem) : InboxEffect
    data class CopyLink(val link: String) : InboxEffect
    data class PersistRead(val id: String, val sourceId: String) : InboxEffect
    data class PersistAllRead(val filter: InboxFilterKind) : InboxEffect
    data class RetryServerRead(val failure: InboxServerReadFailure) : InboxEffect
    data class PersistNoticeRead(val id: String) : InboxEffect
    data class DeleteRow(val item: InboxItem) : InboxEffect
    data class RestoreRow(val event: DomainInboxEvent) : InboxEffect
    data object LoadMutes : InboxEffect
    data class PersistMute(val sourceId: String, val muted: Boolean) : InboxEffect
    /** Run one real sync pass; its result arrives through the status flow. */
    data object RunSync : InboxEffect
    data class Notify(val message: String) : InboxEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class InboxReduction(
    val state: InboxState,
    val effects: List<InboxEffect> = emptyList(),
)
