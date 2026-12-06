package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow

/**
 * 收藏仓库接口，定义了收藏功能的标准契约。
 */
interface BookmarkRepository {

    /**
     * 获取所有收藏。
     * @return 一个包含所有收藏列表的 Flow。
     */
    fun getBookmarks(query: String? = null, tags: List<String>? = null): PagingSource<Int, Bookmark>

    /**
     * 添加一个收藏。
     * @param bookmark 要添加的收藏对象
     */
    suspend fun addBookmark(bookmark: Bookmark)

    /**
     * 移除一个收藏。
     * @param id 收藏的ID
     */
    suspend fun removeBookmark(id: String)

    /**
     * 检查一个收藏是否存在。
     * @param id 收藏的ID
     * @return 一个布尔值的 Flow，true 表示已收藏。
     */
    fun isBookmarked(id: String): Flow<Boolean>

    /**
     * Writes the user metadata of one stored bookmark (name + reminder).
     *
     * `null` clears the field; a bookmark row that does not exist is a failure,
     * not a silent no-op, so the sheet can say the row is gone.
     */
    suspend fun updateBookmarkMeta(
        id: String,
        name: String?,
        reminderAt: Long?,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("该收藏仓库不支持编辑收藏名称/提醒"),
    )

    /**
     * Re-points a forum bookmark at another floor (更新收藏). Only the identity
     * columns move; the stored content and tags stay.
     */
    suspend fun updateBookmarkTarget(
        id: String,
        topicId: String,
        postId: String,
        floor: Long?,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("该收藏仓库不支持更新收藏楼层"),
    )

    /** Clears every due reminder in one write (Library 「清除提醒」). */
    suspend fun clearDueReminders(nowMs: Long): Result<Unit> = Result.failure(
        UnsupportedOperationException("该收藏仓库不支持清除提醒"),
    )
}
