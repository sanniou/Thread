package ai.saniou.thread.v2.reader

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** Every reader mutation flows through [ReaderReducerV2]. */
sealed interface ReaderEventV2 {
    data object Start : ReaderEventV2
    data object Retry : ReaderEventV2

    data class SourcesLoaded(val sources: List<ReaderSourceV2>) : ReaderEventV2
    data class SourcesFailed(val message: String) : ReaderEventV2

    data class SelectSource(val sourceId: String?) : ReaderEventV2
    data class SelectFilter(val filter: ReaderFilterV2) : ReaderEventV2

    /** Resets source, filter and search in one transition. */
    data object ClearFilters : ReaderEventV2

    /** Raw keystroke; the store debounces it into [SearchApplied]. */
    data class SearchChanged(val text: String) : ReaderEventV2
    data class SearchApplied(val text: String) : ReaderEventV2

    data object RefreshAll : ReaderEventV2
    data class RefreshAllSettled(val report: ReaderRefreshReportV2) : ReaderEventV2
    data class RefreshAllFailed(val message: String) : ReaderEventV2
    data class RefreshSource(val sourceId: String) : ReaderEventV2
    data class RefreshSourceSettled(
        val sourceId: String,
        val message: String? = null,
    ) : ReaderEventV2

    data object ShowScheduler : ReaderEventV2
    data object DismissScheduler : ReaderEventV2
    data class SchedulerStateLoaded(val scheduler: ReaderSchedulerV2?) : ReaderEventV2
    data object RefreshDueNow : ReaderEventV2
    data class RefreshDueSettled(val report: ReaderRefreshReportV2) : ReaderEventV2
    data class RefreshDueFailed(val message: String) : ReaderEventV2
    data class SetSourceAutoRefresh(val sourceId: String, val enabled: Boolean) : ReaderEventV2
    data class SetSourceRefreshInterval(
        val sourceId: String,
        val intervalMs: Long,
    ) : ReaderEventV2

    data class SourceRefreshSaved(val source: ReaderSourceV2) : ReaderEventV2
    data class SourceRefreshSaveFailed(
        val sourceId: String,
        val message: String,
    ) : ReaderEventV2

    data object LoadMore : ReaderEventV2
    data class PageLoaded(
        val query: ReaderArticleQueryV2,
        val items: List<ReaderArticleV2>,
        val totalCount: Int,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean,
    ) : ReaderEventV2

    /**
     * A failed page. [staleToken] means the token no longer describes the query
     * (the repository rejected it); the reducer restarts the query instead of
     * reusing it.
     */
    data class PageFailed(
        val query: ReaderArticleQueryV2,
        val message: String,
        val append: Boolean,
        val staleToken: Boolean = false,
    ) : ReaderEventV2
    data class CountsLoaded(
        val query: ReaderArticleQueryV2,
        val counts: ReaderFilterCountsV2,
    ) : ReaderEventV2

    data object ShowAddSource : ReaderEventV2
    data class ShowEditSource(val sourceId: String) : ReaderEventV2
    data class DialogNameChanged(val value: String) : ReaderEventV2
    data class DialogUrlChanged(val value: String) : ReaderEventV2
    data class DialogDescriptionChanged(val value: String) : ReaderEventV2
    data class DialogTypeChanged(val type: ReaderFeedTypeV2) : ReaderEventV2
    data class DialogSelectorKeyChanged(val index: Int, val value: String) : ReaderEventV2
    data class DialogSelectorValueChanged(val index: Int, val value: String) : ReaderEventV2
    data object AddSelectorRow : ReaderEventV2
    data class RemoveSelectorRow(val index: Int) : ReaderEventV2
    data object DismissSourceDialog : ReaderEventV2
    data object SaveSource : ReaderEventV2
    data class SourceSaved(
        val source: ReaderSourceV2,
        val created: Boolean,
    ) : ReaderEventV2

    data class SourceSaveFailed(val message: String) : ReaderEventV2

    data class RequestDeleteSource(val sourceId: String) : ReaderEventV2
    data object CancelDeleteSource : ReaderEventV2
    data object ConfirmDeleteSource : ReaderEventV2
    data class SourceDeleted(val sourceId: String) : ReaderEventV2
    data class SourceDeleteFailed(val sourceId: String, val message: String) : ReaderEventV2

    data object ShowExport : ReaderEventV2
    data object ShowImport : ReaderEventV2
    data class TransferFormatChanged(val format: ReaderTransferFormatV2) : ReaderEventV2
    data class TransferPayloadChanged(val payload: String) : ReaderEventV2
    data object TransferSubmit : ReaderEventV2
    data object TransferDismiss : ReaderEventV2
    data class ExportSettled(val payload: String) : ReaderEventV2
    data class ImportSettled(val summary: ReaderImportSummaryV2) : ReaderEventV2
    data class TransferFailed(val message: String) : ReaderEventV2
    data object TransferCopy : ReaderEventV2

    /** The clipboard accepted the payload; the store emits it only after the port says so. */
    data object TransferCopied : ReaderEventV2
    data class TransferCopyFailed(val message: String? = null) : ReaderEventV2

    data class ArticleClicked(val articleId: String) : ReaderEventV2

    // ---- Roving article cursor (J/K, Home/End, Enter/O) ----
    data object FocusNext : ReaderEventV2
    data object FocusPrevious : ReaderEventV2
    data object FocusFirst : ReaderEventV2
    data object FocusLast : ReaderEventV2
    data object OpenFocused : ReaderEventV2
    data class CopyArticleLink(val articleId: String) : ReaderEventV2
    data class ShareArticle(val articleId: String) : ReaderEventV2

    /** The clipboard accepted the link; the store emits it only after the port says so. */
    data object ArticleLinkCopied : ReaderEventV2
    data class ArticleLinkCopyFailed(val message: String? = null) : ReaderEventV2

    /** The share surface opened; not a claim that the user completed the share. */
    data object ArticleShared : ReaderEventV2
    data class ArticleShareFailed(val message: String? = null) : ReaderEventV2

    data object DismissBanner : ReaderEventV2
}

/** One-shot side effects executed by [ReaderStoreV2]. */
sealed interface ReaderEffectV2 {
    data object ReloadSources : ReaderEffectV2
    data class LoadPage(
        val query: ReaderArticleQueryV2,
        val anchor: PageAnchor,
        val append: Boolean,
    ) : ReaderEffectV2

    data class ApplySearch(val text: String) : ReaderEffectV2
    data object RefreshAll : ReaderEffectV2
    data class RefreshSource(val sourceId: String) : ReaderEffectV2
    data object RefreshDue : ReaderEffectV2
    data class UpdateSourceRefresh(
        val sourceId: String,
        val autoRefresh: Boolean,
        val intervalMs: Long,
    ) : ReaderEffectV2

    data class SaveSource(val draft: ReaderSourceDraftV2) : ReaderEffectV2
    data class DeleteSource(val sourceId: String) : ReaderEffectV2
    data class Export(val format: ReaderTransferFormatV2) : ReaderEffectV2
    data class Import(val payload: String, val format: ReaderTransferFormatV2) : ReaderEffectV2
    data class CopyText(val text: String) : ReaderEffectV2
    data class OpenArticle(val articleId: String) : ReaderEffectV2
    data class CopyArticleLink(val link: String) : ReaderEffectV2
    data class ShareArticle(val title: String, val link: String) : ReaderEffectV2
}

/** Reducer result; effects run only after the state is committed. */
@Immutable
data class ReaderReductionV2(
    val state: ReaderStateV2,
    val effects: List<ReaderEffectV2> = emptyList(),
)
