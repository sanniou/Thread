package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * Bookmark kinds as the Library page groups and filters them.
 *
 * [wireName] is the `Bookmark.type` value the repository stores; null means "no
 * type predicate" (the All chip). The type chip is a real SQL filter, not a
 * filter over the loaded window.
 */
enum class LibraryTypeV2(val label: String, val wireName: String? = null) {
    All("全部"),
    Quote("帖子", "QUOTE"),
    Text("笔记", "TEXT"),
    Link("链接", "LINK"),
    Image("图片", "IMAGE"),
    Media("媒体", "MEDIA"),
    ;

    companion object {
        val concrete: List<LibraryTypeV2> = entries.filter { it != All }

        /** Maps a stored `Bookmark.type` back to the row kind; null when unknown. */
        fun fromWireName(wireName: String): LibraryTypeV2? =
            concrete.firstOrNull { it.wireName == wireName }
    }
}

/**
 * One library row.
 *
 * [bookmark] is the stored repository row (tags and all), so the detail sheet
 * shows the real payload and undo re-creates exactly what was removed instead of
 * a presentation-only copy. [read] is the Reader article state when the bookmark
 * points at a reader article; it stays false for forum/note kinds.
 */
@Immutable
data class LibraryItemV2(
    val bookmark: Bookmark,
    val type: LibraryTypeV2,
    val title: String,
    val snippet: String,
    val meta: String,
    val absoluteTimeLabel: String = meta,
    val tags: List<String> = bookmark.tags.map { it.name },
    /** Topic source id when this bookmark opens a thread; null for note/link/media. */
    val topicSourceId: String? = null,
    /** Topic id when this bookmark opens a thread. */
    val topicId: String? = null,
    /** Article id when this quote points at a reader article. */
    val articleId: String? = null,
    val url: String? = null,
    val source: ThreadSourceV2 = ThreadSourceV2.Feed,
    /** Reader article read flag; only meaningful when [articleId] is set. */
    val read: Boolean = false,
    /**
     * Post id of a floor bookmark.
     *
     * A `Comment` bookmark names a post, not a thread; the row opens the parent
     * topic and jumps to this post. Null for a topic bookmark and for a legacy
     * floor bookmark whose comment is no longer cached.
     */
    val postId: String? = null,
    /** Floor number when the writer knew it; the row can jump by number then. */
    val floor: Long? = null,
    /** User-given bookmark name; shown instead of the excerpt when present. */
    val name: String? = null,
    /** True when the local reminder time has passed. */
    val reminderDue: Boolean = false,
) {
    init {
        require(type != LibraryTypeV2.All) { "Library item must have a concrete type" }
    }

    val id: String get() = bookmark.id

    val opensThread: Boolean get() = topicId != null
    val opensArticle: Boolean get() = articleId != null
    val opensLink: Boolean get() = !url.isNullOrBlank()

    /** True when the detail sheet can offer a destination beyond the payload. */
    val canOpenContent: Boolean get() = opensThread || opensArticle || opensLink

    /** Title the list shows: the user's name wins over the excerpt headline. */
    val displayTitle: String get() = name?.takeIf { it.isNotBlank() } ?: title
}

/**
 * The reminder presets the edit sheet offers.
 *
 * A reminder is a local time stamp: the Library surfaces it when it is due. No
 * notification is scheduled, so the copy never promises one.
 */
enum class LibraryReminderChoiceV2(val label: String, val afterMillis: Long?) {
    None("不提醒", null),
    InOneHour("1 小时后", 60L * 60 * 1000),
    Tomorrow("明天", 24L * 60 * 60 * 1000),
    InOneWeek("一周后", 7L * 24 * 60 * 60 * 1000),
}

/**
 * One page request. Keyword, tags and [type] are the repository's own SQL
 * filters; [anchor] is the opaque page position (`Start` for the first page,
 * `After(previous.nextToken)` to append). There is no offset to add up.
 */
@Immutable
data class LibraryQueryV2(
    val keyword: String = "",
    val tags: List<String> = emptyList(),
    val type: LibraryTypeV2 = LibraryTypeV2.All,
    val anchor: PageAnchor = PageAnchor.Start,
)

/**
 * One loaded page: [nextToken] is null when the repository proved there is no
 * further row, [hasMore] is that same proven fact, [totalCount] is the row count
 * for the same filter and [typeCounts] are the per-kind totals under the
 * keyword/tag scope.
 *
 * `hasMore` is not derived from a full page or from `items.size < totalCount`:
 * the keyset query reads one extra row to prove it.
 */
@Immutable
data class LibraryPageDataV2(
    val items: List<LibraryItemV2>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalCount: Int = items.size,
    val typeCounts: Map<LibraryTypeV2, Int> = emptyMap(),
)

enum class LibraryLoadPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

/** Removed bookmark plus its index, so a failed delete or undo can restore it. */
@Immutable
data class RemovedLibraryItemV2(val index: Int, val item: LibraryItemV2)

/**
 * The single immutable state of the v2 Library page.
 *
 * Keyword, tag and type are repository filters; [items] is everything loaded for
 * the current query so far and [totalCount] is the row count the repository
 * reported. Rows stay in one list and the page groups them by
 * [LibraryItemV2.type] for rendering.
 *
 * Paging is **forward-only**: [nextToken] is an opaque keyset position and there
 * is no previous token, because a local keyset cannot walk backwards without a
 * second index. A backward cursor is not faked.
 */
@Immutable
data class LibraryStateV2(
    val items: List<LibraryItemV2> = emptyList(),
    val type: LibraryTypeV2 = LibraryTypeV2.All,
    val knownTags: List<String> = emptyList(),
    val selectedTag: String? = null,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val appliedQuery: String = "",
    val phase: LibraryLoadPhaseV2 = LibraryLoadPhaseV2.Loading,
    /** Opaque keyset position of the next page; null means the walk ended. */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another row exists. */
    val hasMore: Boolean = false,
    val totalCount: Int = 0,
    val typeCounts: Map<LibraryTypeV2, Int> = emptyMap(),
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    /** Append failure with a footer retry; never replaces the loaded rows. */
    val appendError: String? = null,
    val pendingRemovalId: String? = null,
    val lastRemoved: RemovedLibraryItemV2? = null,
    val selectedId: String? = null,
    /** Roving keyboard cursor for J/K; reducer state, never a Compose focus effect. */
    val focusedId: String? = null,
    /** Row whose detail sheet is open. */
    val detailId: String? = null,
    /** Multi-select mode: rows toggle instead of opening. */
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    /** Bulk delete confirmation, separate from the per-row one. */
    val bulkConfirmOpen: Boolean = false,
    /** Rows removed by the last bulk delete, for undo. */
    val lastBulkRemoved: List<RemovedLibraryItemV2> = emptyList(),
    /** Bookmark whose name/reminder sheet is open. */
    val metaId: String? = null,
    val metaNameDraft: String = "",
    val metaReminderDraft: LibraryReminderChoiceV2 = LibraryReminderChoiceV2.None,
    val metaSaving: Boolean = false,
    /** Local reminders that are due; the header banner offers to clear them. */
    val dueReminderCount: Int = 0,
    /** True when the host bound a real cloud subscription set (NMB only). */
    val syncAvailable: Boolean = false,
    /** The subscription id the cloud set belongs to, shown verbatim. */
    val syncKey: String? = null,
    val syncSheetOpen: Boolean = false,
    val syncBusy: Boolean = false,
    val syncMessage: String? = null,
) {
    val isInitialLoading: Boolean
        get() = phase == LibraryLoadPhaseV2.Loading && items.isEmpty()

    val hasActiveFilters: Boolean
        get() = type != LibraryTypeV2.All || appliedQuery.isNotBlank() || selectedTag != null

    /** Rows of the current query; the type filter already ran in SQL. */
    val visibleItems: List<LibraryItemV2> get() = items

    val detailItem: LibraryItemV2? get() = detailId?.let(::item)

    val metaItem: LibraryItemV2? get() = metaId?.let(::item)

    /** Rows the bulk bar acts on; only rows still loaded can be removed. */
    val selectedItems: List<LibraryItemV2>
        get() = items.filter { it.id in selectedIds }

    /** Rows grouped in enum order so the page's section headers are deterministic. */
    val groupedItems: List<Pair<LibraryTypeV2, List<LibraryItemV2>>>
        get() = LibraryTypeV2.concrete.mapNotNull { kind ->
            val rows = items.filter { it.type == kind }
            if (rows.isEmpty()) null else kind to rows
        }

    fun item(id: String): LibraryItemV2? = items.firstOrNull { it.id == id }

    fun query(anchor: PageAnchor = PageAnchor.Start): LibraryQueryV2 = LibraryQueryV2(
        keyword = appliedQuery.trim(),
        tags = listOfNotNull(selectedTag),
        type = type,
        anchor = anchor,
    )

    /** Database count for one chip; All is the sum of the concrete kinds. */
    fun count(type: LibraryTypeV2): Int = if (type == LibraryTypeV2.All) {
        LibraryTypeV2.concrete.sumOf { typeCounts[it] ?: 0 }
    } else {
        typeCounts[type] ?: 0
    }

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        hasActiveFilters -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }
}

/** Library page events; every mutation flows through [LibraryReducerV2]. */
sealed interface LibraryEventV2 {
    data object Refresh : LibraryEventV2
    data object Retry : LibraryEventV2
    data object LoadMore : LibraryEventV2

    data class Loaded(
        val items: List<LibraryItemV2>,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
        val totalCount: Int = 0,
        val typeCounts: Map<LibraryTypeV2, Int> = emptyMap(),
    ) : LibraryEventV2

    /**
     * A failed page. [staleToken] means the page token no longer describes the
     * query (the repository rejected it); the reducer restarts from the first
     * page instead of reusing it.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : LibraryEventV2

    data object ToggleSearch : LibraryEventV2
    data class SearchQueryChanged(val query: String) : LibraryEventV2
    data object SearchSubmitted : LibraryEventV2
    data object SearchDismissed : LibraryEventV2

    data class SelectType(val type: LibraryTypeV2) : LibraryEventV2
    data class SelectTag(val tag: String?) : LibraryEventV2
    data object ClearFilters : LibraryEventV2

    /** Opens the detail sheet for one row. */
    data class ItemClicked(val id: String) : LibraryEventV2

    // ---- Roving list cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : LibraryEventV2
    data object FocusPrevious : LibraryEventV2
    data object FocusFirst : LibraryEventV2
    data object FocusLast : LibraryEventV2

    /** Enter: open the focused row's detail sheet. */
    data object OpenFocused : LibraryEventV2

    /** O: open the focused row in the reading pane without the detail sheet. */
    data object OpenFocusedInPane : LibraryEventV2

    /** Middle click: open this row in the reading pane, not the detail sheet. */
    data class OpenInPane(val id: String) : LibraryEventV2
    data object CloseDetail : LibraryEventV2

    /** Detail action: hand the row to the host's route grammar. */
    data object OpenContent : LibraryEventV2

    /** Detail action: copy the stored link. */
    data object CopyLink : LibraryEventV2

    data class RequestRemove(val id: String) : LibraryEventV2
    data object CancelRemove : LibraryEventV2
    data object ConfirmRemove : LibraryEventV2
    data class Removed(val id: String) : LibraryEventV2
    data class RemoveFailed(val id: String, val message: String? = null) : LibraryEventV2

    /** Real restore: re-inserts the stored bookmark through the repository. */
    data object UndoRemove : LibraryEventV2
    data class RestoreFailed(val id: String, val message: String? = null) : LibraryEventV2
    data object DismissUndo : LibraryEventV2

    data object DismissBanner : LibraryEventV2

    // ---- Multi-select + bulk delete ----
    data object ToggleSelectionMode : LibraryEventV2
    data class ToggleSelection(val id: String) : LibraryEventV2
    data object SelectAllLoaded : LibraryEventV2
    data object RequestBulkRemove : LibraryEventV2
    data object CancelBulkRemove : LibraryEventV2
    data object ConfirmBulkRemove : LibraryEventV2
    data class BulkRemoved(val ids: List<String>) : LibraryEventV2
    data class BulkRemoveFailed(val ids: List<String>, val message: String? = null) : LibraryEventV2
    data object UndoBulkRemove : LibraryEventV2

    // ---- Bookmark name + reminder ----
    data class OpenMeta(val id: String) : LibraryEventV2
    data object CloseMeta : LibraryEventV2
    data class MetaNameChanged(val value: String) : LibraryEventV2
    data class MetaReminderChanged(val choice: LibraryReminderChoiceV2) : LibraryEventV2
    data object SubmitMeta : LibraryEventV2
    data object MetaSaved : LibraryEventV2
    data class MetaSaveFailed(val message: String? = null) : LibraryEventV2

    /** The adapter's count of reminders whose time has passed. */
    data class DueRemindersLoaded(val count: Int) : LibraryEventV2

    /** Cloud subscription sync (NMB only). */
    data object OpenSync : LibraryEventV2
    data object CloseSync : LibraryEventV2
    data object SyncPush : LibraryEventV2
    data object SyncPull : LibraryEventV2
    data class SyncKeyLoaded(val key: String?) : LibraryEventV2
    data class SyncSucceeded(val message: String) : LibraryEventV2
    data class SyncFailed(val message: String? = null) : LibraryEventV2

    /** Clears every due reminder in one write. */
    data object ClearDueReminders : LibraryEventV2
    data object DueRemindersCleared : LibraryEventV2
    data class DueRemindersClearFailed(val message: String? = null) : LibraryEventV2
}

/** One-shot side effects executed by [LibraryStoreV2]. */
sealed interface LibraryEffectV2 {
    data class Load(val query: LibraryQueryV2, val append: Boolean) : LibraryEffectV2
    data class OpenItem(val item: LibraryItemV2) : LibraryEffectV2
    data class CopyLink(val link: String) : LibraryEffectV2
    data class OpenLink(val link: String) : LibraryEffectV2
    data class RemoveBookmark(val item: LibraryItemV2) : LibraryEffectV2
    data class RestoreBookmark(val bookmark: Bookmark) : LibraryEffectV2
    data class Notify(val message: String) : LibraryEffectV2
    /** One bulk delete: the store removes each row and reports per-row failures. */
    data class RemoveBookmarks(val items: List<LibraryItemV2>) : LibraryEffectV2
    /** Undo of a bulk delete: re-inserts every removed stored bookmark. */
    data class RestoreBookmarks(val bookmarks: List<Bookmark>) : LibraryEffectV2
    /** Persists the edited name/reminder. `null` clears the field. */
    data class SaveMeta(
        val item: LibraryItemV2,
        val name: String?,
        val reminderAtMs: Long?,
    ) : LibraryEffectV2
    data object ClearDueReminders : LibraryEffectV2
    data object SyncPush : LibraryEffectV2
    data object SyncPull : LibraryEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class LibraryReductionV2(
    val state: LibraryStateV2,
    val effects: List<LibraryEffectV2> = emptyList(),
)
