package ai.saniou.thread.v2.feed

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import androidx.compose.runtime.Immutable

/** Page events. Every mutation flows through [FeedReducerV2]. */
sealed interface FeedEventV2 {
    data class SourcesLoaded(
        val sources: List<FeedSourceV2>,
        val preferences: FeedPreferencesV2 = FeedPreferencesV2.Default,
        /** Whether the host can open a row's board; see [FeedStateV2.supportsChannelNavigation]. */
        val supportsChannelNavigation: Boolean = false,
    ) : FeedEventV2

    data class SelectSource(val sourceId: String?) : FeedEventV2
    data class SelectFilter(val filter: FeedFilterKindV2) : FeedEventV2
    data class SelectSort(val sort: FeedSortV2) : FeedEventV2

    /** `top` period (`daily`/`weekly`/`monthly`/`quarterly`/`yearly`/`all`); null = site default. */
    data class SelectPeriod(val period: String?) : FeedEventV2

    /** New-subset switch (`topics` / `replies`); null restores the server default. */
    data class SelectSubset(val subset: FeedSubsetV2?) : FeedEventV2

    /** Tag filter; the reducer restarts paging when the list actually changes. */
    data class SetTags(val tags: List<String>) : FeedEventV2

    /** AND / OR semantics over [FeedStateV2.tags] (`match_all_tags`). */
    data class SetMatchAllTags(val enabled: Boolean) : FeedEventV2

    /** Category scope with its slug, so the connector can build `/c/{slug}/{id}/l/{filter}.json`. */
    data class SelectCategory(val categoryId: String?, val categorySlug: String? = null) : FeedEventV2

    /** Pins (or unpins) one category tab; the order follows the pin list. */
    data class ToggleCategoryPin(val categoryId: String) : FeedEventV2

    /** Moves a pinned tab one slot left/right; a no-op at the ends. */
    data class MoveCategoryPin(val categoryId: String, val delta: Int) : FeedEventV2

    /** Scopes the feed to one trend tab of the selected source (null returns to the feed). */
    data class SelectTrendTab(val tabId: String?) : FeedEventV2

    /** Row grammar / column width; values are persisted by the store. */
    data class SelectViewMode(val mode: FeedViewModeV2) : FeedEventV2
    data class SetColumnWidth(val widthDp: Int) : FeedEventV2
    data object ToggleMultiColumn : FeedEventV2

    data object ToggleSearch : FeedEventV2
    data class SearchQueryChanged(val query: String) : FeedEventV2
    data object SearchSubmitted : FeedEventV2
    data object SearchDismissed : FeedEventV2

    data object Refresh : FeedEventV2
    data object LoadMore : FeedEventV2
    data object Retry : FeedEventV2

    /** Retries only the sources named by [FeedStateV2.sourceFailures]. */
    data object RetryFailedSources : FeedEventV2

    data class SourcesRetried(
        val sourceIds: Set<String>,
        val items: List<FeedItemV2>,
        val tokens: Map<String, PageToken> = emptyMap(),
        val failures: List<FeedSourceFailureV2> = emptyList(),
        val hasMore: Boolean = false,
    ) : FeedEventV2

    data class SourceRetryFailed(val message: String) : FeedEventV2

    data class Loaded(
        val append: Boolean = false,
        val items: List<FeedItemV2>,
        val loadedSourceIds: Set<String> = emptySet(),
        val tokens: Map<String, PageToken> = emptyMap(),
        val hasMore: Boolean = false,
        val totalItems: Long? = null,
        val totalPages: Long? = null,
        val hiddenByFilter: Int = 0,
        val cached: Boolean = false,
        val staleLabel: String? = null,
        val failures: List<FeedSourceFailureV2> = emptyList(),
    ) : FeedEventV2

    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
        val offline: Boolean = false,
    ) : FeedEventV2

    data class ItemClicked(
        val id: String,
        val additive: Boolean = false,
        val range: Boolean = false,
    ) : FeedEventV2

    data class ItemLongPressed(val id: String) : FeedEventV2
    data object DismissMenu : FeedEventV2

    data class ToggleSaved(val id: String) : FeedEventV2
    data class SaveFailed(val id: String, val message: String? = null) : FeedEventV2

    data class ToggleRead(val id: String) : FeedEventV2
    data class ReadFailed(val id: String, val message: String? = null) : FeedEventV2

    /**
     * Marks every visible unread row read. Optimistic, then confirmed by
     * [MarkAllReadFinished]; a row whose write failed comes back as unread.
     */
    data object MarkAllRead : FeedEventV2

    /** What the bulk write really did: saved/failed row ids and the first real error. */
    data class MarkAllReadFinished(val outcome: FeedMarkAllReadOutcomeV2) : FeedEventV2

    /** The bulk write could not even start (no store, a throwing port). */
    data class MarkAllReadFailed(val message: String? = null) : FeedEventV2

    /**
     * A view preference write failed.
     *
     * [attempted] is the value the store tried to write and [previous] the one it replaced.
     * The reducer reverts only when [attempted] is still what is on screen, so a newer edit
     * made while the failed write was in flight is not thrown away.
     */
    data class PreferencesSaveFailed(
        val attempted: FeedPreferencesV2,
        val previous: FeedPreferencesV2,
        val message: String? = null,
    ) : FeedEventV2

    data class NotInterested(val id: String) : FeedEventV2
    data class NotInterestedFailed(val id: String, val message: String? = null) : FeedEventV2
    data class UndoNotInterested(val id: String) : FeedEventV2

    data class CopyLink(val id: String) : FeedEventV2
    data class Share(val id: String) : FeedEventV2

    /**
     * Opens the row's board through the host's route grammar.
     *
     * Emitted by the 版面 chip only; the reducer repeats the row's gate (identity present,
     * host can navigate) so a stale event cannot reach a port that would do nothing.
     */
    data class OpenChannel(val sourceId: String, val channelId: String) : FeedEventV2

    // ---- sheets: tags, category pins, hidden-by-filter manager, bulk dismiss ----

    data object OpenTagSheet : FeedEventV2
    data object OpenCategorySheet : FeedEventV2
    data object OpenBlockSheet : FeedEventV2
    data object CloseSheet : FeedEventV2

    /** The rules the store read through the port; opening the sheet does not block on it. */
    data class BlockRulesLoaded(val rules: List<FeedBlockRuleV2>) : FeedEventV2

    /** Adds a keyword block rule and reloads the rows it was hiding. */
    data class AddBlockKeyword(val keyword: String) : FeedEventV2
    data class RemoveBlockRule(val id: Long) : FeedEventV2
    data class BlockRulesUpdated(val rules: List<FeedBlockRuleV2>, val ok: Boolean) : FeedEventV2

    /** Bulk dismiss: the `new` set or the `unread` set of the scoped source. */
    data class RequestDismiss(val unreadOnly: Boolean) : FeedEventV2
    data object ConfirmDismiss : FeedEventV2
    data object DismissSucceeded : FeedEventV2
    data class DismissFailed(val message: String) : FeedEventV2

    data object ToggleSelectionMode : FeedEventV2
    data object SelectAll : FeedEventV2
    data object ClearSelection : FeedEventV2
    data class ToggleSelected(val id: String) : FeedEventV2

    // ---- Roving list cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : FeedEventV2
    data object FocusPrevious : FeedEventV2
    data object FocusFirst : FeedEventV2
    data object FocusLast : FeedEventV2
    data object OpenFocused : FeedEventV2

    /** Re-tap of the active scope asks the stream to return to the top. */
    data object ScrollToTop : FeedEventV2

    data object ClearFilters : FeedEventV2
    data object DismissBanner : FeedEventV2
    data object MergeNewItems : FeedEventV2
}

/** One-shot side effects executed by [FeedStoreV2]; the reducer itself stays pure. */
sealed interface FeedEffectV2 {
    data class Load(val query: FeedQueryV2, val append: Boolean) : FeedEffectV2

    /** Reload one page restricted to [sourceIds], then merge it into the visible rows. */
    data class RetrySources(val query: FeedQueryV2, val sourceIds: Set<String>) : FeedEffectV2
    data class OpenItem(val item: FeedItemV2) : FeedEffectV2
    data class PersistSaved(val item: FeedItemV2, val saved: Boolean) : FeedEffectV2
    data class PersistRead(val item: FeedItemV2, val read: Boolean) : FeedEffectV2

    /** Bulk read write over [items]; the answer rolls back only the failed rows. */
    data class PersistAllRead(val items: List<FeedItemV2>) : FeedEffectV2
    data class PersistNotInterested(val item: FeedItemV2) : FeedEffectV2
    data class CopyToClipboard(val text: String) : FeedEffectV2
    data class ShareItem(val title: String, val link: String) : FeedEffectV2

    /** Opens a board route; the host owns the route grammar. */
    data class OpenChannel(val sourceId: String, val channelId: String) : FeedEffectV2
    data class Notify(val message: String, val undoItemId: String? = null) : FeedEffectV2
    data object ScrollToTop : FeedEffectV2
    data class PersistPreferences(
        val preferences: FeedPreferencesV2,
        /** The value this write replaces; a failure restores it. */
        val previous: FeedPreferencesV2,
    ) : FeedEffectV2

    /** Reads the block rules through the port (no rules on [FeedEventV2.OpenBlockSheet]). */
    data object LoadBlockRules : FeedEffectV2
    data class AddBlockKeyword(val keyword: String) : FeedEffectV2
    data class RemoveBlockRule(val id: Long) : FeedEffectV2
    data class Dismiss(val unreadOnly: Boolean) : FeedEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class FeedReductionV2(
    val state: FeedStateV2,
    val effects: List<FeedEffectV2> = emptyList(),
)

internal fun FeedStateV2.reduction(vararg effects: FeedEffectV2): FeedReductionV2 =
    FeedReductionV2(this, effects.toList())
