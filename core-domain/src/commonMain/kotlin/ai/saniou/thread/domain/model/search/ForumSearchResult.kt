package ai.saniou.thread.domain.model.search

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic

/** Optional server-side search scoping (`type_filter`). */
enum class SearchTypeFilter(val value: String) {
    TOPIC("topic"),
    POST("post"),
    USER("user"),
    CATEGORY("category"),
    TAG("tag"),
}

/**
 * One non-paged remote search request. Paged search stays in
 * [ai.saniou.thread.domain.source.ForumSearchConnector], which is what feeds the UI.
 */
data class ForumSearchRequest(
    val query: String,
    val page: Int = 1,
    val typeFilter: SearchTypeFilter? = null,
) {
    init {
        require(query.isNotBlank()) { "Search query must not be blank" }
        require(page >= 1) { "Search page must be one-based" }
    }
}

/** Grouped remote search result: topics, matching posts, users, categories and tags. */
data class ForumSearchResult(
    val query: String = "",
    val topics: List<Topic> = emptyList(),
    val posts: List<Comment> = emptyList(),
    val users: List<Author> = emptyList(),
    val categories: List<Channel> = emptyList(),
    val tags: List<String> = emptyList(),
    /** Total post hits the server reports for the query. */
    val postCount: Int = 0,
    val morePosts: Boolean = false,
)

/** Result of validating `@mentions` before publishing. */
data class MentionCheck(
    val valid: List<String> = emptyList(),
    val invalid: List<String> = emptyList(),
    val groups: List<String> = emptyList(),
)
