package ai.saniou.thread.data.source.discourse.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscourseUserBookmarksResponse(
    @SerialName("user_bookmark_list")
    val userBookmarkList: DiscourseUserBookmarkList = DiscourseUserBookmarkList(),
    val users: List<DiscourseUser> = emptyList(),
)

@Serializable
data class DiscourseUserBookmarkList(
    val bookmarks: List<DiscourseBookmark> = emptyList(),
    @SerialName("more_bookmarks_url")
    val moreBookmarksUrl: String? = null,
    @SerialName("no_results")
    val noResults: Boolean = false,
)

@Serializable
data class DiscourseBookmark(
    val id: Long,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    val name: String? = null,
    @SerialName("reminder_at")
    val reminderAt: String? = null,
    @SerialName("auto_delete_preference")
    val autoDeletePreference: Int? = null,
    @SerialName("bookmarkable_type")
    val bookmarkableType: String = "Topic",
    @SerialName("bookmarkable_id")
    val bookmarkableId: Long = 0,
    @SerialName("topic_id")
    val topicId: Long? = null,
    @SerialName("post_number")
    val postNumber: Int? = null,
    val title: String? = null,
    val slug: String? = null,
    val excerpt: String? = null,
    val topic: DiscourseBookmarkTopic? = null,
)

/** The topic snippet embedded in a bookmark entry. */
@Serializable
data class DiscourseBookmarkTopic(
    val id: Long = 0,
    val title: String = "",
    val slug: String = "",
    @SerialName("fancy_title")
    val fancyTitle: String? = null,
    @SerialName("posts_count")
    val postsCount: Int = 0,
    @SerialName("category_id")
    val categoryId: Long = 0,
    @SerialName("created_at")
    val createdAt: String? = null,
)

/** Body of `POST /bookmarks.json` (JSON or form encoded). */
@Serializable
data class DiscourseCreateBookmarkRequest(
    @SerialName("bookmarkable_id")
    val bookmarkableId: Long,
    @SerialName("bookmarkable_type")
    val bookmarkableType: String,
    val name: String? = null,
    @SerialName("reminder_at")
    val reminderAt: String? = null,
    @SerialName("auto_delete_preference")
    val autoDeletePreference: Int? = null,
)

/** Body of `PUT /bookmarks/{id}.json`. */
@Serializable
data class DiscourseUpdateBookmarkRequest(
    val name: String? = null,
    @SerialName("reminder_at")
    val reminderAt: String? = null,
    @SerialName("auto_delete_preference")
    val autoDeletePreference: Int? = null,
)

/** Body of `PUT /bookmarks/bulk.json`. */
@Serializable
data class DiscourseBulkBookmarksRequest(
    @SerialName("bookmark_ids")
    val bookmarkIds: List<Long>,
    val operation: Map<String, String>,
)
