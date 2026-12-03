package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscourseTagSearchResponse(
    val results: List<DiscourseTagResult> = emptyList(),
)

@Serializable
data class DiscourseTagResult(
    val id: Long? = null,
    val name: String = "",
    val text: String? = null,
    val count: Int? = null,
)

@Serializable
data class DiscourseUserSearchResponse(
    val users: List<DiscourseUser> = emptyList(),
    val groups: List<DiscourseGroup> = emptyList(),
)

@Serializable
data class DiscourseGroup(
    val id: Long = 0,
    val name: String = "",
    @SerialName("full_name")
    val fullName: String? = null,
)

@Serializable
data class DiscourseMentionCheckResponse(
    val valid: List<String> = emptyList(),
    val invalid: List<String> = emptyList(),
    val groups: List<String> = emptyList(),
)

@Serializable
data class DiscourseRecentSearchesResponse(
    @SerialName("recent_searches")
    val recentSearches: List<String> = emptyList(),
)

/**
 * Grouped `/search.json` result. Discourse returns grouped topics/posts plus optional users,
 * categories and tags; every collection defaults to empty so `type_filter` subsets still decode.
 */
@Serializable
data class DiscourseGroupedSearchResponse(
    val topics: List<DiscourseTopic> = emptyList(),
    val posts: List<DiscourseSearchPost> = emptyList(),
    val users: List<DiscourseUser> = emptyList(),
    val categories: List<DiscourseSearchCategory> = emptyList(),
    val tags: List<DiscourseSearchTag> = emptyList(),
    @SerialName("posts_count")
    val postsCount: Int = 0,
    @SerialName("more_posts")
    val morePosts: Boolean? = null,
    @SerialName("more_full_page_results")
    val moreFullPageResults: Boolean? = null,
    @SerialName("grouped_search_result")
    val groupedSearchResult: DiscourseGroupedSearchResult? = null,
)

@Serializable
data class DiscourseSearchCategory(
    val id: Long = 0,
    val name: String = "",
    val slug: String = "",
    val color: String? = null,
    @SerialName("text_color")
    val textColor: String? = null,
    @SerialName("parent_category_id")
    val parentCategoryId: Long? = null,
)

@Serializable
data class DiscourseSearchTag(
    val id: Long? = null,
    val name: String = "",
    val count: Int? = null,
)

@Serializable
data class DiscourseGroupedSearchResult(
    @SerialName("post_ids")
    val postIds: List<Long> = emptyList(),
    @SerialName("topic_ids")
    val topicIds: List<Long> = emptyList(),
    @SerialName("user_ids")
    val userIds: List<Long> = emptyList(),
    @SerialName("more_posts")
    val morePosts: Boolean? = null,
    @SerialName("more_users")
    val moreUsers: Boolean? = null,
    @SerialName("more_categories")
    val moreCategories: Boolean? = null,
    @SerialName("term")
    val term: String? = null,
    @SerialName("search_log_id")
    val searchLogId: Long? = null,
)
