package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/**
 * Presentation type of a subscription. Mirrors `FeedType` without leaking the
 * domain enum into the page; the adapter owns the mapping.
 *
 * JSON/HTML sources are parsed with an explicit key/value selector map that the
 * add/edit sheet collects as ordered rows. [selectorHintKeys] lists the keys the
 * shipped parsers actually read, so the editor never suggests a dead key.
 */
enum class ReaderFeedTypeV2(val label: String) {
    Rss("RSS"),
    Json("JSON"),
    Html("HTML");

    val usesSelectors: Boolean get() = this != Rss

    val selectorHintKeys: List<String>
        get() = when (this) {
            Rss -> emptyList()
            // `JsonParser` reads JSON paths, not CSS selectors.
            Json -> listOf(
                "itemsPath",
                "titlePath",
                "linkPath",
                "idPath",
                "contentPath",
                "authorPath",
                "imagePath",
            )
            // `HtmlParser` reads CSS selectors.
            Html -> listOf("container", "item", "title", "link", "content")
        }
}

enum class ReaderFilterV2(val label: String) {
    All("全部"),
    Unread("未读"),
    Bookmarked("收藏"),
}

enum class ReaderPhaseV2 { Loading, Ready, Error }

/** Both formats are implemented by `ReaderSubscriptionCodec` (JSON bundle + OPML 2.0). */
enum class ReaderTransferFormatV2(val label: String) {
    Json("JSON"),
    Opml("OPML"),
}

/** One subscription row; [selectorConfig] is opaque presentation-carried data. */
@Immutable
data class ReaderSourceV2(
    val id: String,
    val name: String,
    val url: String,
    val type: ReaderFeedTypeV2,
    val description: String? = null,
    val iconUrl: String? = null,
    val lastUpdateLabel: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    val selectorConfig: Map<String, String> = emptyMap(),
) {
    init {
        require(id.isNotBlank()) { "Reader source needs an id" }
        require(name.isNotBlank()) { "Reader source needs a name" }
        require(url.isNotBlank()) { "Reader source needs a url" }
    }

    val urlHost: String
        get() = url.substringAfter("://").substringBefore('/').ifBlank { url }
}

/** One article row; never the domain entity. [link] feeds copy/share only. */
@Immutable
data class ReaderArticleV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val excerpt: String = "",
    val publishedLabel: String = "",
    val read: Boolean = false,
    val bookmarked: Boolean = false,
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    val link: String = "",
) {
    init {
        require(id.isNotBlank()) { "Reader article needs an id" }
        require(sourceId.isNotBlank()) { "Reader article needs a source id" }
        require(title.isNotBlank()) { "Reader article needs a title" }
    }

    val metaLabel: String
        get() = listOf(sourceName, publishedLabel)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
}

/** One page read through the reader port. */
@Immutable
data class ReaderArticlePageV2(
    val items: List<ReaderArticleV2>,
    val hasMore: Boolean,
)

/** Repository refresh report in presentation form. */
@Immutable
data class ReaderRefreshReportV2(
    val refreshedSourceIds: Set<String> = emptySet(),
    val failures: Map<String, String> = emptyMap(),
)

/** Result of an OPML/JSON import. */
@Immutable
data class ReaderImportSummaryV2(
    val added: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
)

/**
 * What the add/edit sheet submits. [sourceId] is null for a new source; the
 * adapter owns id generation and preserves the existing selector map on edit.
 */
@Immutable
data class ReaderSourceDraftV2(
    val sourceId: String? = null,
    val name: String,
    val url: String,
    val type: ReaderFeedTypeV2,
    val description: String = "",
    val selectorConfig: Map<String, String> = emptyMap(),
) {
    val isEdit: Boolean get() = !sourceId.isNullOrBlank()
}

enum class ReaderSourceDialogModeV2 { Add, Edit }

/** One editable selector pair. A draft row may be incomplete; saving validates it. */
@Immutable
data class ReaderSelectorRowV2(
    val key: String = "",
    val value: String = "",
)

/**
 * Add/edit form state. [error] stays inside the sheet so a failed write never
 * closes the user's typed values.
 *
 * JSON/HTML selectors are edited as ordered [selectors] rows so a half-typed key
 * or value survives every keystroke. [selectorConfig] is derived only from
 * complete rows: the form never submits a key without a value, and an edit that
 * leaves the rows untouched reproduces the source's exact map.
 */
@Immutable
data class ReaderSourceDialogV2(
    val mode: ReaderSourceDialogModeV2,
    val sourceId: String? = null,
    val name: String = "",
    val url: String = "",
    val type: ReaderFeedTypeV2 = ReaderFeedTypeV2.Rss,
    val description: String = "",
    val selectors: List<ReaderSelectorRowV2> = emptyList(),
    val error: String? = null,
    val saving: Boolean = false,
) {
    init {
        require(mode == ReaderSourceDialogModeV2.Add || !sourceId.isNullOrBlank()) {
            "Edit dialog needs a source id"
        }
    }

    val isEdit: Boolean get() = mode == ReaderSourceDialogModeV2.Edit

    /** Complete trimmed pairs only; incomplete rows are a validation error. */
    val selectorConfig: Map<String, String>
        get() = buildMap {
            selectors.forEach { row ->
                val key = row.key.trim()
                val value = row.value.trim()
                if (key.isNotEmpty() && value.isNotEmpty()) put(key, value)
            }
        }

    /**
     * RSS needs no selectors. JSON/HTML can be submitted once at least one row
     * exists; incomplete or duplicate rows are rejected on save with an in-sheet
     * message instead of being silently dropped.
     */
    val supportsSubmit: Boolean
        get() = !type.usesSelectors || selectors.isNotEmpty()

    /** First real problem with the selector rows, or null when they are valid. */
    fun selectorError(): String? {
        if (!type.usesSelectors) return null
        if (selectors.isEmpty()) {
            val example = type.selectorHintKeys.firstOrNull() ?: "key"
            return "${type.label} 订阅需要选择器配置：请至少添加一项（如 $example）"
        }
        val incomplete = selectors.indexOfFirst { it.key.isBlank() || it.value.isBlank() }
        if (incomplete >= 0) {
            return "第 ${incomplete + 1} 行选择器需要同时填写键和值"
        }
        val duplicate = selectors
            .map { it.key.trim() }
            .groupingBy { it }
            .eachCount()
            .entries
            .firstOrNull { it.value > 1 }
            ?.key
        if (duplicate != null) return "选择器键重复：$duplicate"
        return null
    }

    fun toDraft(): ReaderSourceDraftV2 = ReaderSourceDraftV2(
        sourceId = sourceId,
        name = name.trim(),
        url = url.trim(),
        type = type,
        description = description.trim(),
        selectorConfig = selectorConfig,
    )
}

/** Export/import sheet state. [payload] is the generated export or pasted import. */
@Immutable
data class ReaderTransferV2(
    val format: ReaderTransferFormatV2 = ReaderTransferFormatV2.Opml,
    val isImport: Boolean = false,
    val payload: String = "",
) {
    val title: String get() = if (isImport) "导入订阅" else "导出订阅"

    val submitLabel: String get() = if (isImport) "导入" else "生成"
}

/** Upper bound of the recent window the page keeps in memory. */
const val ReaderMaxRecentArticlesV2: Int = 200

/**
 * The one immutable state of the Reader surface.
 *
 * Source selection and the All/Unread/Bookmarked filter apply to the bounded
 * recent window already loaded: `ReaderRepository` has no filtered list query
 * outside Paging, so the adapter maps `getRecentArticles` and this state filters
 * it locally. The footer says so when a filter has no match.
 */
@Immutable
data class ReaderStateV2(
    val sources: List<ReaderSourceV2> = emptyList(),
    val sourcesLoaded: Boolean = false,
    val sourcesError: String? = null,
    val selectedSourceId: String? = null,
    val articles: List<ReaderArticleV2> = emptyList(),
    val filter: ReaderFilterV2 = ReaderFilterV2.All,
    val phase: ReaderPhaseV2 = ReaderPhaseV2.Loading,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val loadingMore: Boolean = false,
    val refreshingAll: Boolean = false,
    val refreshingSourceIds: Set<String> = emptySet(),
    val sourceDialog: ReaderSourceDialogV2? = null,
    val pendingDeleteId: String? = null,
    val deleting: Boolean = false,
    val transfer: ReaderTransferV2? = null,
    val transferBusy: Boolean = false,
    val transferMessage: String? = null,
    val transferError: String? = null,
) {
    init {
        require(nextOffset >= 0) { "Reader offset must not be negative" }
    }

    val selectedSource: ReaderSourceV2?
        get() = selectedSourceId?.let { id -> sources.firstOrNull { it.id == id } }

    val pendingDeleteSource: ReaderSourceV2?
        get() = pendingDeleteId?.let { id -> sources.firstOrNull { it.id == id } }

    /** The loaded window narrowed to the selected source, before the filter. */
    val scopedArticles: List<ReaderArticleV2>
        get() = selectedSourceId?.let { id ->
            articles.filter { it.sourceId == id }
        } ?: articles

    /** All rows matching the selected source and filter. */
    val visibleArticles: List<ReaderArticleV2>
        get() = scopedArticles.filter { article ->
            when (filter) {
                ReaderFilterV2.All -> true
                ReaderFilterV2.Unread -> !article.read
                ReaderFilterV2.Bookmarked -> article.bookmarked
            }
        }

    fun filterCount(filter: ReaderFilterV2): Int = when (filter) {
        ReaderFilterV2.All -> scopedArticles.size
        ReaderFilterV2.Unread -> scopedArticles.count { !it.read }
        ReaderFilterV2.Bookmarked -> scopedArticles.count { it.bookmarked }
    }

    val hasActiveFilters: Boolean
        get() = selectedSourceId != null || filter != ReaderFilterV2.All

    val isInitialLoading: Boolean
        get() = phase == ReaderPhaseV2.Loading && articles.isEmpty()

    /** True when the loaded window has no row for the current selection. */
    val isEmpty: Boolean
        get() = phase == ReaderPhaseV2.Ready && visibleArticles.isEmpty()

    val noSources: Boolean
        get() = sourcesLoaded && sources.isEmpty()

    val emptyReason: ThreadEmptyReasonV2?
        get() = when {
            phase == ReaderPhaseV2.Error -> ThreadEmptyReasonV2.Error
            noSources -> ThreadEmptyReasonV2.NoContent
            isEmpty && hasActiveFilters && articles.isNotEmpty() ->
                ThreadEmptyReasonV2.FilteredEmpty

            isEmpty -> ThreadEmptyReasonV2.NoContent
            else -> null
        }

    fun articleCountFor(sourceId: String?): Int = articles.count { source ->
        sourceId == null || source.sourceId == sourceId
    }

    fun unreadCountFor(sourceId: String?): Int = articles.count { source ->
        !source.read && (sourceId == null || source.sourceId == sourceId)
    }

    fun activityLabel(): String = when {
        sources.isEmpty() -> "0 个订阅源"
        else -> "${sources.size} 个订阅源 · ${articles.size} 篇最近文章"
    }
}

/** Every reader mutation flows through [ReaderReducerV2]. */
sealed interface ReaderEventV2 {
    data object Start : ReaderEventV2
    data object Retry : ReaderEventV2

    data class SourcesLoaded(val sources: List<ReaderSourceV2>) : ReaderEventV2
    data class SourcesFailed(val message: String) : ReaderEventV2

    data class SelectSource(val sourceId: String?) : ReaderEventV2
    data class SelectFilter(val filter: ReaderFilterV2) : ReaderEventV2

    data object RefreshAll : ReaderEventV2
    data class RefreshAllSettled(val report: ReaderRefreshReportV2) : ReaderEventV2
    data class RefreshAllFailed(val message: String) : ReaderEventV2
    data class RefreshSource(val sourceId: String) : ReaderEventV2
    data class RefreshSourceSettled(
        val sourceId: String,
        val message: String? = null,
    ) : ReaderEventV2

    data object LoadMore : ReaderEventV2
    data class ArticlesLoaded(
        val articles: List<ReaderArticleV2>,
        val offset: Int,
        val hasMore: Boolean,
        val append: Boolean,
    ) : ReaderEventV2

    data class ArticlesFailed(val message: String, val append: Boolean) : ReaderEventV2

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
    data object TransferCopied : ReaderEventV2

    data class ArticleClicked(val articleId: String) : ReaderEventV2
    data class CopyArticleLink(val articleId: String) : ReaderEventV2
    data class ShareArticle(val articleId: String) : ReaderEventV2
    data object ArticleLinkCopied : ReaderEventV2

    data object DismissBanner : ReaderEventV2
}

/** One-shot side effects executed by [ReaderStoreV2]. */
sealed interface ReaderEffectV2 {
    data object ReloadSources : ReaderEffectV2
    data class LoadArticles(val offset: Int, val append: Boolean) : ReaderEffectV2
    data object RefreshAll : ReaderEffectV2
    data class RefreshSource(val sourceId: String) : ReaderEffectV2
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
