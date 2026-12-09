package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageToken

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
enum class ReaderFeedType(val label: String) {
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

enum class ReaderFilter(val label: String) {
    All("全部"),
    Unread("未读"),
    Bookmarked("收藏"),
}

enum class ReaderPhase { Loading, Ready, Error }

/** Both formats are implemented by `ReaderSubscriptionCodec` (JSON bundle + OPML 2.0). */
enum class ReaderTransferFormat(val label: String) {
    Json("JSON"),
    Opml("OPML"),
}

/** The scheduler interval choices the sheet offers, in milliseconds. */
val ReaderRefreshIntervalOptionsMs: List<Long> = listOf(
    900_000L,
    3_600_000L,
    21_600_000L,
    86_400_000L,
)

/** Default interval written for a new subscription, matching `FeedSource`'s default. */
const val ReaderDefaultRefreshIntervalMs: Long = 3_600_000L

fun refreshIntervalLabel(intervalMs: Long): String = when {
    intervalMs <= 0 -> "关闭"
    intervalMs < 3_600_000L -> "${intervalMs / 60_000} 分钟"
    intervalMs < 86_400_000L -> "${intervalMs / 3_600_000} 小时"
    else -> "${intervalMs / 86_400_000} 天"
}

/** One subscription row; [selectorConfig] is opaque presentation-carried data. */
@Immutable
data class ReaderSource(
    val id: String,
    val name: String,
    val url: String,
    val type: ReaderFeedType,
    val description: String? = null,
    val iconUrl: String? = null,
    val lastUpdateLabel: String = "",
    val accent: ThreadSourceV2 = ThreadSourceV2.Feed,
    val selectorConfig: Map<String, String> = emptyMap(),
    val autoRefresh: Boolean = true,
    val refreshIntervalMs: Long = ReaderDefaultRefreshIntervalMs,
    /** Rows currently stored for this source, from the repository count flow. */
    val articleCount: Int = 0,
    val unreadCount: Int = 0,
) {
    init {
        require(id.isNotBlank()) { "Reader source needs an id" }
        require(name.isNotBlank()) { "Reader source needs a name" }
        require(url.isNotBlank()) { "Reader source needs a url" }
        require(refreshIntervalMs >= 0) { "Reader source refresh interval must not be negative" }
    }

    val urlHost: String
        get() = url.substringAfter("://").substringBefore('/').ifBlank { url }
}

/** One article row; never the domain entity. [link] feeds copy/share only. */
@Immutable
data class ReaderArticle(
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

/**
 * The exact repository query the list is showing. Filtering is done by the
 * database, so an unchanged query is the identity of a paged result set.
 */
@Immutable
data class ReaderArticleQuery(
    val sourceId: String? = null,
    val filter: ReaderFilter = ReaderFilter.All,
    val search: String = "",
) {
    val isFiltered: Boolean
        get() = sourceId != null || filter != ReaderFilter.All || search.isNotBlank()
}

/** One filtered page read through the reader port. */
@Immutable
data class ReaderArticlePage(
    val items: List<ReaderArticle>,
    val totalCount: Int,
    /** Opaque keyset position of the next page; null when the walk ended. */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another row exists. */
    val hasMore: Boolean = nextToken != null,
) {
    init {
        require(totalCount >= items.size) {
            "totalCount ($totalCount) must not be smaller than the page size (${items.size})"
        }
    }
}

/** All/Unread/Bookmarked counts for one source + search scope. */
@Immutable
data class ReaderFilterCounts(
    val all: Int = 0,
    val unread: Int = 0,
    val bookmarked: Int = 0,
) {
    fun forFilter(filter: ReaderFilter): Int = when (filter) {
        ReaderFilter.All -> all
        ReaderFilter.Unread -> unread
        ReaderFilter.Bookmarked -> bookmarked
    }
}

/** Live scheduler state in presentation form; null means "not wired". */
@Immutable
data class ReaderScheduler(
    val isRunning: Boolean = false,
    val dueCount: Int = 0,
    val refreshingSourceIds: Set<String> = emptySet(),
    val lastRunEpochMillis: Long? = null,
    val lastRunLabel: String? = null,
    val lastFailures: Map<String, String> = emptyMap(),
)

/** Repository refresh report in presentation form. */
@Immutable
data class ReaderRefreshReport(
    val refreshedSourceIds: Set<String> = emptySet(),
    val failures: Map<String, String> = emptyMap(),
)

/** Result of an OPML/JSON import. */
@Immutable
data class ReaderImportSummary(
    val added: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
)

/**
 * What the add/edit sheet submits. [sourceId] is null for a new source; the
 * adapter owns id generation and preserves the existing selector map on edit.
 */
@Immutable
data class ReaderSourceDraft(
    val sourceId: String? = null,
    val name: String,
    val url: String,
    val type: ReaderFeedType,
    val description: String = "",
    val selectorConfig: Map<String, String> = emptyMap(),
) {
    val isEdit: Boolean get() = !sourceId.isNullOrBlank()
}

enum class ReaderSourceDialogMode { Add, Edit }

/** One editable selector pair. A draft row may be incomplete; saving validates it. */
@Immutable
data class ReaderSelectorRow(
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
data class ReaderSourceDialog(
    val mode: ReaderSourceDialogMode,
    val sourceId: String? = null,
    val name: String = "",
    val url: String = "",
    val type: ReaderFeedType = ReaderFeedType.Rss,
    val description: String = "",
    val selectors: List<ReaderSelectorRow> = emptyList(),
    val error: String? = null,
    val saving: Boolean = false,
) {
    init {
        require(mode == ReaderSourceDialogMode.Add || !sourceId.isNullOrBlank()) {
            "Edit dialog needs a source id"
        }
    }

    val isEdit: Boolean get() = mode == ReaderSourceDialogMode.Edit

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

    fun toDraft(): ReaderSourceDraft = ReaderSourceDraft(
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
data class ReaderTransfer(
    val format: ReaderTransferFormat = ReaderTransferFormat.Opml,
    val isImport: Boolean = false,
    val payload: String = "",
) {
    val title: String get() = if (isImport) "导入订阅" else "导出订阅"

    val submitLabel: String get() = if (isImport) "导入" else "生成"
}
