package ai.saniou.thread.feature.readlater

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One rendered read-later row.
 *
 * [item] is the stored repository row, so the row can be opened at its real
 * target and removed by its real id. [sourceName] is the display name resolved by
 * the adapter; it falls back to the source id when the source is gone.
 */
@Immutable
data class ReadLaterRow(
    val item: ReadLaterItem,
    val sourceName: String,
    val relativeLabel: String,
    val absoluteLabel: String,
    val source: ThreadSource = ThreadSource.Discourse,
) {
    val id: String get() = item.id

    /** True when the row carries a link the host can open externally. */
    val opensLink: Boolean get() = !item.url.isNullOrBlank()
}

@Immutable
data class ReadLaterQuery(
    val anchor: PageAnchor = PageAnchor.Start,
)

@Immutable
data class ReadLaterPageData(
    val items: List<ReadLaterRow>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Int = items.size,
)

enum class ReadLaterPhase { Loading, Refreshing, LoadingMore, Ready }

/**
 * The single immutable state of the 稍后读 tab.
 *
 * Forward-only keyset paging, like the Library: [nextToken] is an opaque
 * `(createdAt, id)` position and there is no previous token.
 */
@Immutable
data class ReadLaterState(
    val items: List<ReadLaterRow> = emptyList(),
    val phase: ReadLaterPhase = ReadLaterPhase.Loading,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = false,
    val totalItems: Int = 0,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val appendError: String? = null,
    val pendingRemovalId: String? = null,
    val selectedId: String? = null,
    /** Multi-select mode: rows toggle instead of opening. */
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val bulkConfirmOpen: Boolean = false,
) {
    /** Rows the bulk bar acts on; only rows still loaded can be removed. */
    val selectedRows: List<ReadLaterRow>
        get() = items.filter { it.id in selectedIds }
    val isInitialLoading: Boolean
        get() = phase == ReadLaterPhase.Loading && items.isEmpty()

    fun row(id: String): ReadLaterRow? = items.firstOrNull { it.id == id }

    fun query(anchor: PageAnchor = PageAnchor.Start): ReadLaterQuery =
        ReadLaterQuery(anchor = anchor)

    fun emptyReason(): ThreadEmptyReason? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReason.Error
        else -> ThreadEmptyReason.NoContent
    }
}

sealed interface ReadLaterEvent {
    data object Refresh : ReadLaterEvent
    data object Retry : ReadLaterEvent
    data object LoadMore : ReadLaterEvent

    data class Loaded(
        val items: List<ReadLaterRow>,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
        val totalItems: Int = 0,
    ) : ReadLaterEvent

    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : ReadLaterEvent

    data class RowClicked(val id: String) : ReadLaterEvent
    data object ClearSelection : ReadLaterEvent

    data class RequestRemove(val id: String) : ReadLaterEvent
    data object CancelRemove : ReadLaterEvent
    data object ConfirmRemove : ReadLaterEvent
    data class Removed(val id: String) : ReadLaterEvent
    data class RemoveFailed(val id: String, val message: String? = null) : ReadLaterEvent

    data object DismissBanner : ReadLaterEvent

    data object ToggleSelectionMode : ReadLaterEvent
    data class ToggleSelection(val id: String) : ReadLaterEvent
    data object SelectAllLoaded : ReadLaterEvent
    data object RequestBulkRemove : ReadLaterEvent
    data object CancelBulkRemove : ReadLaterEvent
    data object ConfirmBulkRemove : ReadLaterEvent
    data class BulkRemoved(val ids: List<String>) : ReadLaterEvent
    data class BulkRemoveFailed(val ids: List<String>, val message: String? = null) : ReadLaterEvent
}

sealed interface ReadLaterEffect {
    data class Load(val query: ReadLaterQuery, val append: Boolean) : ReadLaterEffect
    data class OpenRow(val row: ReadLaterRow) : ReadLaterEffect
    data class RemoveRow(val row: ReadLaterRow) : ReadLaterEffect
    data class RemoveRows(val rows: List<ReadLaterRow>) : ReadLaterEffect
    data class Notify(val message: String) : ReadLaterEffect
}

@Immutable
data class ReadLaterReduction(
    val state: ReadLaterState,
    val effects: List<ReadLaterEffect> = emptyList(),
)
