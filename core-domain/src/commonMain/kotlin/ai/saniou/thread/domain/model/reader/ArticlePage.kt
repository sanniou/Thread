package ai.saniou.thread.domain.model.reader

/**
 * One offset page of articles plus the total row count for the same filter.
 *
 * The total is what lets a caller derive `hasMore` without guessing from a
 * "full page" heuristic: `offset + items.size < totalCount` is exact even when
 * rows are deleted between reads.
 */
data class ArticlePage(
    val items: List<ArticleWithSource>,
    val totalCount: Int,
) {
    init {
        require(totalCount >= items.size) {
            "totalCount ($totalCount) must not be smaller than the page size (${items.size})"
        }
    }
}

/** Counts for the three reader list filters, scoped to one source + search text. */
data class ArticleFilterCounts(
    val all: Int = 0,
    val unread: Int = 0,
    val bookmarked: Int = 0,
) {
    init {
        require(all >= 0 && unread >= 0 && bookmarked >= 0) {
            "Article filter counts must not be negative"
        }
        require(unread <= all && bookmarked <= all) {
            "Unread/bookmarked counts cannot exceed the total"
        }
    }
}
