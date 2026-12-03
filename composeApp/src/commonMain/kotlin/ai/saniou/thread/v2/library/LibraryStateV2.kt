package ai.saniou.thread.v2.library

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/** Bookmark kinds as the Library page groups and filters them. */
enum class LibraryTypeV2(val label: String) {
    All("全部"),
    Quote("帖子"),
    Text("笔记"),
    Link("链接"),
    Image("图片"),
    Media("媒体"),
    ;

    companion object {
        val concrete: List<LibraryTypeV2> = entries.filter { it != All }
    }
}

/** Which bookmark kind a row represents; never [LibraryTypeV2.All]. */
@Immutable
data class LibraryItemV2(
    val id: String,
    val type: LibraryTypeV2,
    val title: String,
    val snippet: String,
    val meta: String,
    val tags: List<String> = emptyList(),
    /** Topic source id when this bookmark opens a thread; null for note/link/media. */
    val topicSourceId: String? = null,
    /** Topic id when this bookmark opens a thread. */
    val topicId: String? = null,
    /** Article id when this quote points at a reader article. */
    val articleId: String? = null,
    val url: String? = null,
    val source: ThreadSourceV2 = ThreadSourceV2.Feed,
) {
    init {
        require(id.isNotBlank()) { "Library item needs an id" }
        require(type != LibraryTypeV2.All) { "Library item must have a concrete type" }
    }

    val opensThread: Boolean get() = topicId != null
    val opensArticle: Boolean get() = articleId != null
}

/** One bounded page request. Tags are applied by the repository query. */
@Immutable
data class LibraryQueryV2(
    val keyword: String = "",
    val tags: List<String> = emptyList(),
    val offset: Int = 0,
)

/** One loaded page; [nextOffset] is null when the repository has no more rows. */
@Immutable
data class LibraryPageDataV2(
    val items: List<LibraryItemV2>,
    val nextOffset: Int? = null,
)

enum class LibraryLoadPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

/** Removed bookmark plus its index, so a failed delete can restore position. */
@Immutable
data class RemovedLibraryItemV2(val index: Int, val item: LibraryItemV2)

/**
 * The single immutable state of the v2 Library page.
 *
 * Keyword and tag are repository filters (server-side over the local DB);
 * [type] only narrows the already-loaded bounded page, because the bookmark
 * repository has no type parameter. Rows stay in one list and the page groups
 * them by [LibraryItemV2.type] for rendering.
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
    val nextOffset: Int? = 0,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val pendingRemovalId: String? = null,
    val lastRemoved: RemovedLibraryItemV2? = null,
    val selectedId: String? = null,
) {
    val isInitialLoading: Boolean
        get() = phase == LibraryLoadPhaseV2.Loading && items.isEmpty()

    val hasActiveFilters: Boolean
        get() = type != LibraryTypeV2.All || appliedQuery.isNotBlank() || selectedTag != null

    /** Type filter applied to the loaded page; section grouping reads this too. */
    val visibleItems: List<LibraryItemV2>
        get() = if (type == LibraryTypeV2.All) items else items.filter { it.type == type }

    /** Rows grouped in enum order so the page's section headers are deterministic. */
    val groupedItems: List<Pair<LibraryTypeV2, List<LibraryItemV2>>>
        get() = LibraryTypeV2.concrete.mapNotNull { kind ->
            val rows = visibleItems.filter { it.type == kind }
            if (rows.isEmpty()) null else kind to rows
        }

    fun item(id: String): LibraryItemV2? = items.firstOrNull { it.id == id }

    fun query(offset: Int = 0): LibraryQueryV2 = LibraryQueryV2(
        keyword = appliedQuery.trim(),
        tags = listOfNotNull(selectedTag),
        offset = offset,
    )

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        items.isNotEmpty() && visibleItems.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        items.isNotEmpty() || hasActiveFilters -> ThreadEmptyReasonV2.FilteredEmpty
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
        val nextOffset: Int?,
        val offset: Int = 0,
        val append: Boolean = false,
    ) : LibraryEventV2

    data class LoadFailed(val message: String, val offset: Int = 0) : LibraryEventV2

    data object ToggleSearch : LibraryEventV2
    data class SearchQueryChanged(val query: String) : LibraryEventV2
    data object SearchSubmitted : LibraryEventV2
    data object SearchDismissed : LibraryEventV2

    data class SelectType(val type: LibraryTypeV2) : LibraryEventV2
    data class SelectTag(val tag: String?) : LibraryEventV2
    data object ClearFilters : LibraryEventV2

    data class ItemClicked(val id: String) : LibraryEventV2
    data class RequestRemove(val id: String) : LibraryEventV2
    data object CancelRemove : LibraryEventV2
    data object ConfirmRemove : LibraryEventV2
    data class Removed(val id: String) : LibraryEventV2
    data class RemoveFailed(val id: String, val message: String? = null) : LibraryEventV2

    data object DismissBanner : LibraryEventV2
}

/** One-shot side effects executed by [LibraryStoreV2]. */
sealed interface LibraryEffectV2 {
    data class Load(val query: LibraryQueryV2, val append: Boolean) : LibraryEffectV2
    data class OpenItem(val item: LibraryItemV2) : LibraryEffectV2
    data class RemoveBookmark(val item: LibraryItemV2) : LibraryEffectV2
    data class Notify(val message: String) : LibraryEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class LibraryReductionV2(
    val state: LibraryStateV2,
    val effects: List<LibraryEffectV2> = emptyList(),
)
