package ai.saniou.thread.domain.model.forum

/**
 * Connector-neutral topic feed filter. [path] is the wire segment used by sources whose feed is
 * path-based (Discourse `latest.json`, `new.json`, `top.json`, ...).
 */
enum class FeedFilter(val path: String) {
    LATEST("latest"),
    NEW("new"),
    UNREAD("unread"),
    UNSEEN("unseen"),
    HOT("hot"),
    TOP("top"),
}

/**
 * One feed page request. Every optional field is a source-neutral capability slice: a connector
 * ignores what it cannot honour instead of failing the whole read.
 *
 * @param page zero-based feed page (Discourse `page` query parameter)
 * @param categoryId category id when the feed is scoped to a category
 * @param categorySlug category slug used by path-based category feeds
 * @param parentCategorySlug parent slug for subcategory feeds
 * @param tags tag filter; a single tag may be encoded as a path segment by the connector
 * @param matchAllTags require every tag instead of any tag (Discourse `match_all_tags`)
 * @param period top period (`daily`, `weekly`, `monthly`, `quarterly`, `yearly`, `all`)
 * @param order explicit order column (`created`, `activity`, `views`, `posts`, ...)
 * @param ascending ascending order flag (`ascending=true|false`)
 * @param subset new-topic subset (`topics` or `replies`)
 * @param topicIds resolve a batch of topics instead of a page (`latest.json?topic_ids=`)
 * @param filterPath generic read filter override (`/{filter}.json`), e.g. `filtered` or `suggested`
 */
data class FeedRequest(
    val filter: FeedFilter = FeedFilter.LATEST,
    val page: Int = 0,
    val categoryId: String? = null,
    val categorySlug: String? = null,
    val parentCategorySlug: String? = null,
    val tags: List<String> = emptyList(),
    val matchAllTags: Boolean = false,
    val period: String? = null,
    val order: String? = null,
    val ascending: Boolean? = null,
    val subset: String? = null,
    val topicIds: List<String> = emptyList(),
    val filterPath: String? = null,
) {
    init {
        require(page >= 0) { "Feed page must be non-negative" }
        require(!matchAllTags || tags.isNotEmpty()) { "matchAllTags requires at least one tag" }
        require(subset == null || subset == "topics" || subset == "replies") {
            "Feed subset must be 'topics' or 'replies'"
        }
        require(filterPath == null || filterPath.matches(Regex("[a-z][a-z0-9_]*"))) {
            "Generic filter path must be a lowercase path segment"
        }
    }

    val isTagFeed: Boolean get() = tags.isNotEmpty()
    val isCategoryFeed: Boolean get() = categoryId != null
}
