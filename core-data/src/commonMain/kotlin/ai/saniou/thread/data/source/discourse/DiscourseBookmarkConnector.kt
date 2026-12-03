package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCreateBookmarkRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUpdateBookmarkRequest
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseBulkBookmarksRequest
import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.source.BookmarkConnector

/** Topic/post bookmarks with names, reminders and bulk reminder clearing. */
class DiscourseBookmarkConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : BookmarkConnector {
    override val sourceId: String get() = context.sourceId

    override suspend fun getBookmarkedTopics(page: Int): Result<PagedResult<Topic>> =
        discourseCall { context.api.getBookmarks(page) }.map { response ->
            val users = response.users.associateBy { it.id }
            val categoryNames = context.resolveCategoryNames()
            val topics = response.topicList.topics.map { topic ->
                topic.toDomainTopic(
                    users,
                    context.sourceId,
                    context.sourceName,
                    context.baseUrl,
                    categoryNames,
                )
            }
            PagedResult(
                data = topics,
                prevCursor = if (page > 0) (page - 1).toString() else null,
                nextCursor = if (response.topicList.moreTopicsUrl != null) {
                    (page + 1).toString()
                } else {
                    null
                },
            )
        }

    override suspend fun getUserBookmarks(
        username: String,
        page: Int,
        limit: Int,
    ): Result<PagedResult<BookmarkEntry>> =
        discourseCall { context.api.getUserBookmarks(username, page, limit) }.map { response ->
            val bookmarks = response.userBookmarkList.bookmarks.map { it.toDomain() }
            PagedResult(
                data = bookmarks,
                prevCursor = if (page > 0) (page - 1).toString() else null,
                nextCursor = if (response.userBookmarkList.moreBookmarksUrl != null) {
                    (page + 1).toString()
                } else {
                    null
                },
            )
        }

    override suspend fun createBookmark(
        target: BookmarkTarget,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> = discourseCall {
        context.api.createBookmark(
            DiscourseCreateBookmarkRequest(
                bookmarkableId = target.id.toLongOrNull()
                    ?: throw IllegalArgumentException("Discourse bookmark id must be numeric"),
                bookmarkableType = target.type.wireName,
                name = mutation.name,
                reminderAt = mutation.reminderAt?.toString(),
                autoDeletePreference = mutation.autoDeletePreference,
            ),
        )
    }.map { it.toDomain() }

    override suspend fun updateBookmark(
        id: String,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> = discourseCall {
        context.api.updateBookmark(
            id = id,
            request = DiscourseUpdateBookmarkRequest(
                name = mutation.name,
                reminderAt = mutation.reminderAt?.toString(),
                autoDeletePreference = mutation.autoDeletePreference,
            ),
        )
    }.map { it.toDomain() }

    override suspend fun deleteBookmark(id: String): Result<Unit> =
        discourseCall { context.api.deleteBookmark(id) }.map { }

    override suspend fun clearReminders(ids: List<String>): Result<Unit> {
        if (ids.isEmpty()) return Result.success(Unit)
        val numeric = ids.mapNotNull(String::toLongOrNull)
        if (numeric.size != ids.size) {
            return Result.failure(IllegalArgumentException("Bookmark ids must be numeric"))
        }
        return discourseCall {
            context.api.bulkBookmarks(
                DiscourseBulkBookmarksRequest(
                    bookmarkIds = numeric,
                    operation = mapOf("type" to "clear_reminder"),
                ),
            )
        }.map { }
    }
}
