package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadSource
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
enum class LibraryType(val label: String, val wireName: String? = null) {
    All("全部"),
    Quote("帖子", "QUOTE"),
    Text("笔记", "TEXT"),
    Link("链接", "LINK"),
    Image("图片", "IMAGE"),
    Media("媒体", "MEDIA"),
    ;

    companion object {
        val concrete: List<LibraryType> = entries.filter { it != All }

        /** Maps a stored `Bookmark.type` back to the row kind; null when unknown. */
        fun fromWireName(wireName: String): LibraryType? =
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
data class LibraryItem(
    val bookmark: Bookmark,
    val type: LibraryType,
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
    val source: ThreadSource = ThreadSource.Feed,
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
    /**
     * Source-supplied reference for a post whose source has no ordinal floor.
     *
     * NMB labels replies `No.<post id>`. It is an identity, not a number, so the row
     * prints it instead of a fabricated `#0 楼`.
     */
    val postLabel: String? = null,
    /** User-given bookmark name; shown instead of the excerpt when present. */
    val name: String? = null,
    /** True when the local reminder time has passed. */
    val reminderDue: Boolean = false,
) {
    init {
        require(type != LibraryType.All) { "Library item must have a concrete type" }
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
 * Copy for a saved floor badge/detail.
 *
 * A source that names posts without floors supplies its own `No.<id>`; otherwise a real
 * floor reads `#N 楼`. A stored 0 is the mappers' "no floor" sentinel, so the phrase is
 * omitted instead of printing `#0 楼`.
 */
internal fun floorBadgeLabel(postLabel: String?, floor: Long?): String? =
    postLabel?.takeIf { it.isNotBlank() }
        ?: floor?.takeIf { it > 0 }?.let { "#$it 楼" }

/**
 * The reminder presets the edit sheet offers.
 *
 * A reminder is a local time stamp: the Library surfaces it when it is due. No
 * notification is scheduled, so the copy never promises one.
 */
enum class LibraryReminderChoice(val label: String, val afterMillis: Long?) {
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
data class LibraryQuery(
    val keyword: String = "",
    val tags: List<String> = emptyList(),
    val type: LibraryType = LibraryType.All,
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
data class LibraryPageData(
    val items: List<LibraryItem>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalCount: Int = items.size,
    val typeCounts: Map<LibraryType, Int> = emptyMap(),
)

enum class LibraryLoadPhase { Loading, Refreshing, LoadingMore, Ready }

/** Removed bookmark plus its index, so a failed delete or undo can restore it. */
@Immutable
data class RemovedLibraryItem(val index: Int, val item: LibraryItem)

/**
 * The single immutable state of the Library page.
 *
 * Keyword, tag and type are repository filters; [items] is everything loaded for
 * the current query so far and [totalCount] is the row count the repository
 * reported. Rows stay in one list and the page groups them by
 * [LibraryItem.type] for rendering.
 *
 * Paging is **forward-only**: [nextToken] is an opaque keyset position and there
 * is no previous token, because a local keyset cannot walk backwards without a
 * second index. A backward cursor is not faked.
 */
@Immutable
data class LibraryState(
    val items: List<LibraryItem> = emptyList(),
    val type: LibraryType = LibraryType.All,
    val knownTags: List<String> = emptyList(),
    val selectedTag: String? = null,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val appliedQuery: String = "",
    val phase: LibraryLoadPhase = LibraryLoadPhase.Loading,
    /** Opaque keyset position of the next page; null means the walk ended. */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another row exists. */
    val hasMore: Boolean = false,
    val totalCount: Int = 0,
    val typeCounts: Map<LibraryType, Int> = emptyMap(),
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    /** Append failure with a footer retry; never replaces the loaded rows. */
    val appendError: String? = null,
    val pendingRemovalId: String? = null,
    val lastRemoved: RemovedLibraryItem? = null,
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
    val lastBulkRemoved: List<RemovedLibraryItem> = emptyList(),
    /** Bookmark whose name/reminder sheet is open. */
    val metaId: String? = null,
    val metaNameDraft: String = "",
    val metaReminderDraft: LibraryReminderChoice = LibraryReminderChoice.None,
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
        get() = phase == LibraryLoadPhase.Loading && items.isEmpty()

    val hasActiveFilters: Boolean
        get() = type != LibraryType.All || appliedQuery.isNotBlank() || selectedTag != null

    /** Rows of the current query; the type filter already ran in SQL. */
    val visibleItems: List<LibraryItem> get() = items

    val detailItem: LibraryItem? get() = detailId?.let(::item)

    val metaItem: LibraryItem? get() = metaId?.let(::item)

    /** Rows the bulk bar acts on; only rows still loaded can be removed. */
    val selectedItems: List<LibraryItem>
        get() = items.filter { it.id in selectedIds }

    /** Rows grouped in enum order so the page's section headers are deterministic. */
    val groupedItems: List<Pair<LibraryType, List<LibraryItem>>>
        get() = LibraryType.concrete.mapNotNull { kind ->
            val rows = items.filter { it.type == kind }
            if (rows.isEmpty()) null else kind to rows
        }

    fun item(id: String): LibraryItem? = items.firstOrNull { it.id == id }

    fun query(anchor: PageAnchor = PageAnchor.Start): LibraryQuery = LibraryQuery(
        keyword = appliedQuery.trim(),
        tags = listOfNotNull(selectedTag),
        type = type,
        anchor = anchor,
    )

    /** Database count for one chip; All is the sum of the concrete kinds. */
    fun count(type: LibraryType): Int = if (type == LibraryType.All) {
        LibraryType.concrete.sumOf { typeCounts[it] ?: 0 }
    } else {
        typeCounts[type] ?: 0
    }

    fun emptyReason(): ThreadEmptyReason? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReason.Error
        hasActiveFilters -> ThreadEmptyReason.FilteredEmpty
        else -> ThreadEmptyReason.NoContent
    }
}

/** Library page events; every mutation flows through [LibraryReducer]. */
sealed interface LibraryEvent {
    data object Refresh : LibraryEvent
    data object Retry : LibraryEvent
    data object LoadMore : LibraryEvent

    data class Loaded(
        val items: List<LibraryItem>,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
        val totalCount: Int = 0,
        val typeCounts: Map<LibraryType, Int> = emptyMap(),
    ) : LibraryEvent

    /**
     * A failed page. [staleToken] means the page token no longer describes the
     * query (the repository rejected it); the reducer restarts from the first
     * page instead of reusing it.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : LibraryEvent

    data object ToggleSearch : LibraryEvent
    data class SearchQueryChanged(val query: String) : LibraryEvent
    data object SearchSubmitted : LibraryEvent
    data object SearchDismissed : LibraryEvent

    data class SelectType(val type: LibraryType) : LibraryEvent
    data class SelectTag(val tag: String?) : LibraryEvent
    data object ClearFilters : LibraryEvent

    /** Opens the detail sheet for one row. */
    data class ItemClicked(val id: String) : LibraryEvent

    // ---- Roving list cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : LibraryEvent
    data object FocusPrevious : LibraryEvent
    data object FocusFirst : LibraryEvent
    data object FocusLast : LibraryEvent

    /** Enter: open the focused row's detail sheet. */
    data object OpenFocused : LibraryEvent

    /** O: open the focused row in the reading pane without the detail sheet. */
    data object OpenFocusedInPane : LibraryEvent

    /** Middle click: open this row in the reading pane, not the detail sheet. */
    data class OpenInPane(val id: String) : LibraryEvent
    data object CloseDetail : LibraryEvent

    /** Detail action: hand the row to the host's route grammar. */
    data object OpenContent : LibraryEvent

    /** Detail action: copy the stored link. */
    data object CopyLink : LibraryEvent

    data class RequestRemove(val id: String) : LibraryEvent
    data object CancelRemove : LibraryEvent
    data object ConfirmRemove : LibraryEvent
    data class Removed(val id: String) : LibraryEvent
    data class RemoveFailed(val id: String, val message: String? = null) : LibraryEvent

    /** Real restore: re-inserts the stored bookmark through the repository. */
    data object UndoRemove : LibraryEvent
    data class RestoreFailed(val id: String, val message: String? = null) : LibraryEvent
    data object DismissUndo : LibraryEvent

    data object DismissBanner : LibraryEvent

    // ---- Multi-select + bulk delete ----
    data object ToggleSelectionMode : LibraryEvent
    data class ToggleSelection(val id: String) : LibraryEvent
    data object SelectAllLoaded : LibraryEvent
    data object RequestBulkRemove : LibraryEvent
    data object CancelBulkRemove : LibraryEvent
    data object ConfirmBulkRemove : LibraryEvent
    data class BulkRemoved(val ids: List<String>) : LibraryEvent
    data class BulkRemoveFailed(val ids: List<String>, val message: String? = null) : LibraryEvent
    data object UndoBulkRemove : LibraryEvent

    // ---- Bookmark name + reminder ----
    data class OpenMeta(val id: String) : LibraryEvent
    data object CloseMeta : LibraryEvent
    data class MetaNameChanged(val value: String) : LibraryEvent
    data class MetaReminderChanged(val choice: LibraryReminderChoice) : LibraryEvent
    data object SubmitMeta : LibraryEvent
    data object MetaSaved : LibraryEvent
    data class MetaSaveFailed(val message: String? = null) : LibraryEvent

    /** The adapter's count of reminders whose time has passed. */
    data class DueRemindersLoaded(val count: Int) : LibraryEvent

    /** Cloud subscription sync (NMB only). */
    data object OpenSync : LibraryEvent
    data object CloseSync : LibraryEvent
    data object SyncPush : LibraryEvent
    data object SyncPull : LibraryEvent
    data class SyncKeyLoaded(val key: String?) : LibraryEvent
    data class SyncSucceeded(val message: String) : LibraryEvent
    data class SyncFailed(val message: String? = null) : LibraryEvent

    /** Clears every due reminder in one write. */
    data object ClearDueReminders : LibraryEvent
    data object DueRemindersCleared : LibraryEvent
    data class DueRemindersClearFailed(val message: String? = null) : LibraryEvent
}

/** One-shot side effects executed by [LibraryStore]. */
sealed interface LibraryEffect {
    data class Load(val query: LibraryQuery, val append: Boolean) : LibraryEffect
    data class OpenItem(val item: LibraryItem) : LibraryEffect
    data class CopyLink(val link: String) : LibraryEffect
    data class OpenLink(val link: String) : LibraryEffect
    data class RemoveBookmark(val item: LibraryItem) : LibraryEffect
    data class RestoreBookmark(val bookmark: Bookmark) : LibraryEffect
    data class Notify(val message: String) : LibraryEffect
    /** One bulk delete: the store removes each row and reports per-row failures. */
    data class RemoveBookmarks(val items: List<LibraryItem>) : LibraryEffect
    /** Undo of a bulk delete: re-inserts every removed stored bookmark. */
    data class RestoreBookmarks(val bookmarks: List<Bookmark>) : LibraryEffect
    /** Persists the edited name/reminder. `null` clears the field. */
    data class SaveMeta(
        val item: LibraryItem,
        val name: String?,
        val reminderAtMs: Long?,
    ) : LibraryEffect
    data object ClearDueReminders : LibraryEffect
    data object SyncPush : LibraryEffect
    data object SyncPull : LibraryEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class LibraryReduction(
    val state: LibraryState,
    val effects: List<LibraryEffect> = emptyList(),
)
