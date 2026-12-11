package ai.saniou.thread.data.repository

import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.BookmarkTag
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.data.paging.LocalKeysetCursor
import ai.saniou.thread.data.paging.LocalKeysetTokens
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.source.tieba.TiebaMapper
import ai.saniou.thread.data.source.tieba.TiebaThreadStoreSync
import ai.saniou.thread.data.source.tieba.parseTiebaTopicBookmarkId
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.BookmarkCommentTarget
import ai.saniou.thread.domain.repository.BookmarkPage
import ai.saniou.thread.domain.repository.BookmarkQueryRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import androidx.paging.PagingSource
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.paging3.QueryPagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.time.Instant

class BookmarkRepositoryImpl(
    private val db: Database,
    private val tiebaThreadStore: TiebaThreadStoreSync,
) : BookmarkRepository, BookmarkQueryRepository {
    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> {
        val normalizedQuery = query.orEmpty()
        val normalizedTags = tags.orEmpty()
        val hasQuery = normalizedQuery.isNotBlank()
        val hasTags = normalizedTags.isNotEmpty()

        val countQuery = when {
            hasQuery && hasTags -> db.bookmarkQueries.searchByQueryAndTagsCount(
                query = normalizedQuery,
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
                type = null,
            )
            hasQuery -> db.bookmarkQueries.searchByQueryCount(normalizedQuery, type = null)
            hasTags -> db.bookmarkQueries.searchByTagsCount(
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
                type = null,
            )
            else -> db.bookmarkQueries.searchAllCount(type = null)
        }

        return QueryPagingSource(
            countQuery = countQuery,
            transacter = db.bookmarkQueries,
            context = Dispatchers.Default,
            queryProvider = { limit, offset ->
                when {
                    hasQuery && hasTags -> db.bookmarkQueries.searchByQueryAndTags(
                        query = normalizedQuery,
                        tags = normalizedTags,
                        tagCount = normalizedTags.size.toLong(),
                        type = null,
                        limit = limit,
                        offset = offset,
                        mapper = ::mapBookmark,
                    )
                    hasQuery -> db.bookmarkQueries.searchByQuery(
                        query = normalizedQuery,
                        type = null,
                        limit = limit,
                        offset = offset,
                        mapper = ::mapBookmark,
                    )
                    hasTags -> db.bookmarkQueries.searchByTags(
                        tags = normalizedTags,
                        tagCount = normalizedTags.size.toLong(),
                        type = null,
                        limit = limit,
                        offset = offset,
                        mapper = ::mapBookmark,
                    )
                    else -> db.bookmarkQueries.searchAll(
                        type = null,
                        limit = limit,
                        offset = offset,
                        mapper = ::mapBookmark,
                    )
                }
            },
        )
    }

    override suspend fun getBookmarksPage(
        query: String?,
        tags: List<String>?,
        type: String?,
        limit: Int,
        offset: Int,
    ): BookmarkPage = withContext(Dispatchers.Default) {
        require(limit > 0) { "limit must be positive" }
        require(offset >= 0) { "offset must not be negative" }
        val keyword = query.orEmpty()
        val normalizedTags = tags.orEmpty()
        val hasQuery = keyword.isNotBlank()
        val hasTags = normalizedTags.isNotEmpty()
        val typeFilter = type?.takeIf { it.isNotBlank() }

        val rows = when {
            hasQuery && hasTags -> db.bookmarkQueries.searchByQueryAndTags(
                query = keyword,
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
                type = typeFilter,
                limit = limit.toLong(),
                offset = offset.toLong(),
                mapper = ::mapBookmark,
            ).executeAsList()
            hasQuery -> db.bookmarkQueries.searchByQuery(
                query = keyword,
                type = typeFilter,
                limit = limit.toLong(),
                offset = offset.toLong(),
                mapper = ::mapBookmark,
            ).executeAsList()
            hasTags -> db.bookmarkQueries.searchByTags(
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
                type = typeFilter,
                limit = limit.toLong(),
                offset = offset.toLong(),
                mapper = ::mapBookmark,
            ).executeAsList()
            else -> db.bookmarkQueries.searchAll(
                type = typeFilter,
                limit = limit.toLong(),
                offset = offset.toLong(),
                mapper = ::mapBookmark,
            ).executeAsList()
        }

        val total = countRows(keyword, normalizedTags, typeFilter).toInt()

        BookmarkPage(items = rows, total = total)
    }

    /**
     * One keyset page for the v2 Library.
     *
     * The cursor is the `(createdAt, id)` position of the previous page's last
     * row; the SQL predicate is the strict "after" position in the same
     * `createdAt DESC, id ASC` order the legacy queries use. One extra row is
     * read so `next` only exists when another row really does.
     */
    override suspend fun getBookmarksPage(
        query: String?,
        tags: List<String>?,
        type: String?,
        request: PageRequest,
    ): Result<Page<Bookmark>> = withContext(Dispatchers.Default) {
        runCatching {
            val keyword = query.orEmpty()
            val normalizedTags = tags.orEmpty()
            val typeFilter = type?.takeIf { it.isNotBlank() }
            val tokens = LocalKeysetTokens(
                surface = PagingSurfaces.LIBRARY,
                query = LocalPagingQueries.library(keyword, normalizedTags, typeFilter),
            )
            val cursor = tokens.cursorOf(request)
            val cursorCreatedAt = cursor?.sortKeys
                ?.firstOrNull()
                ?.let(Instant::fromEpochMilliseconds)
            val cursorId = cursor?.id
            val limit = request.limit.toLong()

            val rows = when {
                keyword.isNotBlank() && normalizedTags.isNotEmpty() -> db.bookmarkQueries.keysetByQueryAndTags(
                    query = keyword,
                    tags = normalizedTags,
                    tagCount = normalizedTags.size.toLong(),
                    type = typeFilter,
                    cursorSortKey = cursorCreatedAt,
                    cursorId = cursorId,
                    limit = limit + 1,
                    mapper = ::mapBookmark,
                ).executeAsList()

                keyword.isNotBlank() -> db.bookmarkQueries.keysetByQuery(
                    query = keyword,
                    type = typeFilter,
                    cursorSortKey = cursorCreatedAt,
                    cursorId = cursorId,
                    limit = limit + 1,
                    mapper = ::mapBookmark,
                ).executeAsList()

                normalizedTags.isNotEmpty() -> db.bookmarkQueries.keysetByTags(
                    tags = normalizedTags,
                    tagCount = normalizedTags.size.toLong(),
                    type = typeFilter,
                    cursorSortKey = cursorCreatedAt,
                    cursorId = cursorId,
                    limit = limit + 1,
                    mapper = ::mapBookmark,
                ).executeAsList()

                else -> db.bookmarkQueries.keysetAll(
                    type = typeFilter,
                    cursorSortKey = cursorCreatedAt,
                    cursorId = cursorId,
                    limit = limit + 1,
                    mapper = ::mapBookmark,
                ).executeAsList()
            }

            val pageRows = rows.take(request.limit)
            val next = if (rows.size > request.limit) {
                tokens.encode(pageRows.last().toKeysetCursor())
            } else {
                null
            }
            tokens.page(
                items = pageRows,
                nextToken = next,
                totalItems = countRows(keyword, normalizedTags, typeFilter),
            )
        }
    }

    /** Row count for the same filter, shared by the offset and keyset reads. */
    private fun countRows(
        keyword: String,
        normalizedTags: List<String>,
        typeFilter: String?,
    ): Long = when {
        keyword.isNotBlank() && normalizedTags.isNotEmpty() -> db.bookmarkQueries.searchByQueryAndTagsCount(
            query = keyword,
            tags = normalizedTags,
            tagCount = normalizedTags.size.toLong(),
            type = typeFilter,
        ).executeAsOne()

        keyword.isNotBlank() -> db.bookmarkQueries.searchByQueryCount(keyword, typeFilter).executeAsOne()
        normalizedTags.isNotEmpty() -> db.bookmarkQueries.searchByTagsCount(
            tags = normalizedTags,
            tagCount = normalizedTags.size.toLong(),
            type = typeFilter,
        ).executeAsOne()

        else -> db.bookmarkQueries.searchAllCount(typeFilter).executeAsOne()
    }

    private fun Bookmark.toKeysetCursor(): LocalKeysetCursor =
        LocalKeysetCursor(createdAt.toEpochMilliseconds(), id)

    override suspend fun getBookmarkTypeCounts(
        query: String?,
        tags: List<String>?,
    ): Map<String, Int> = withContext(Dispatchers.Default) {
        val keyword = query.orEmpty()
        val normalizedTags = tags.orEmpty()
        when {
            keyword.isNotBlank() && normalizedTags.isNotEmpty() ->
                db.bookmarkQueries.typeCountsByQueryAndTags(
                    query = keyword,
                    tags = normalizedTags,
                    tagCount = normalizedTags.size.toLong(),
                ).executeAsList().associate { it.type to it.totalCount.toInt() }

            keyword.isNotBlank() ->
                db.bookmarkQueries.typeCountsByQuery(keyword)
                    .executeAsList().associate { it.type to it.totalCount.toInt() }

            normalizedTags.isNotEmpty() -> db.bookmarkQueries.typeCountsByTags(
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
            ).executeAsList().associate { it.type to it.totalCount.toInt() }

            else -> db.bookmarkQueries.typeCounts()
                .executeAsList().associate { it.type to it.totalCount.toInt() }
        }
    }

    override suspend fun getKnownTags(): List<String> = withContext(Dispatchers.Default) {
        db.tagQueries.getAllTags().executeAsList()
            .map { it.name }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    private fun mapBookmark(
        id: String,
        type: String,
        createdAt: Instant,
        content: String?,
        url: String?,
        sourceId: String?,
        sourceType: String?,
        title: String?,
        description: String?,
        favicon: String?,
        width: Long?,
        height: Long?,
        mimeType: String?,
        duration: Long?,
        topicId: String?,
        postId: String?,
        floor: Long?,
        name: String?,
        reminderAt: Long?,
    ): Bookmark {
        val bookmarkTags = db.tagQueries.getTagsForBookmark(id).executeAsList().map { it.toDomain() }
        return ai.saniou.thread.db.table.Bookmark(
            id,
            type,
            createdAt,
            content,
            url,
            sourceId,
            sourceType,
            title,
            description,
            favicon,
            width,
            height,
            mimeType,
            duration,
            topicId,
            postId,
            floor,
            name,
            reminderAt,
        ).toDomain(bookmarkTags)
    }

    override suspend fun addBookmark(bookmark: Bookmark) {
        withContext(Dispatchers.Default) {
            syncTiebaStoreOnAdd(bookmark)
            db.transaction {
                db.bookmarkQueries.insert(bookmark.toEntity())
                bookmark.tags.forEach { tag ->
                    db.tagQueries.insert(tag.toEntity())
                    db.bookmarkTagQueries.insert(BookmarkTag(bookmark.id, tag.id))
                }
            }
        }
    }

    override suspend fun removeBookmark(id: String) {
        withContext(Dispatchers.Default) {
            // A floor bookmark's id names the post, not the thread; its stored `topicId` is
            // the thread the official store must uncollect. Read the row before deleting it.
            val stored = getBookmark(id) as? Bookmark.Quote
            val tiebaThread = parseTiebaTopicBookmarkId(id)
                ?: stored
                    ?.takeIf { it.sourceType == "${TiebaMapper.SOURCE_ID}.Comment" }
                    ?.topicId
                    ?.takeIf { it.isNotBlank() }
            tiebaThread?.let { threadId ->
                // Best-effort remote rmstore; local remove still proceeds if already uncollected.
                runCatching { tiebaThreadStore.removeStore(threadId) }
            }
            db.bookmarkQueries.deleteById(id)
        }
    }

    override suspend fun getBookmark(id: String): Bookmark? = withContext(Dispatchers.Default) {
        db.bookmarkQueries.getById(id).executeAsOneOrNull()?.toDomain(
            db.tagQueries.getTagsForBookmark(id).executeAsList().map { it.toDomain() },
        )
    }

    /**
     * Parent topic of a comment, read from the local comment cache.
     *
     * A floor bookmark saved before `Bookmark.topicId` existed names only its post.
     * The cached `Comment` row still knows the topic (and its floor), so the row can
     * open at the right place; an uncached comment stays unresolvable instead of
     * being guessed.
     */
    override suspend fun resolveCommentTarget(
        sourceId: String,
        postId: String,
    ): BookmarkCommentTarget? = withContext(Dispatchers.Default) {
        db.commentQueries.getCommentById(sourceId, postId).executeAsOneOrNull()?.let { comment ->
            BookmarkCommentTarget(topicId = comment.topicId, floor = comment.floor)
        }
    }

    override suspend fun getBookmarkNames(): List<String> = withContext(Dispatchers.Default) {
        db.bookmarkQueries.getDistinctNames().executeAsList()
            .mapNotNull { it }
            .filter { it.isNotBlank() }
    }

    override suspend fun countDueReminders(nowMs: Long): Int = withContext(Dispatchers.Default) {
        db.bookmarkQueries.countDueReminders(nowMs).executeAsOne().toInt()
    }

    override suspend fun updateBookmarkMeta(
        id: String,
        name: String?,
        reminderAt: Long?,
    ): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(id.isNotBlank()) { "Bookmark id must not be blank" }
            val exists = db.bookmarkQueries.getById(id).executeAsOneOrNull() != null
            check(exists) { "收藏不存在，可能已被移除" }
            db.bookmarkQueries.updateMeta(
                name = name?.trim()?.takeIf { it.isNotEmpty() },
                reminderAt = reminderAt,
                id = id,
            )
        }
    }.map { }

    override suspend fun updateBookmarkTarget(
        id: String,
        topicId: String,
        postId: String,
        floor: Long?,
    ): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            require(id.isNotBlank()) { "Bookmark id must not be blank" }
            require(topicId.isNotBlank()) { "收藏目标缺少主题 ID" }
            require(postId.isNotBlank()) { "收藏目标缺少楼层 ID" }
            val exists = db.bookmarkQueries.getById(id).executeAsOneOrNull() != null
            check(exists) { "收藏不存在，可能已被移除" }
            db.bookmarkQueries.updateTarget(
                topicId = topicId,
                postId = postId,
                floor = floor,
                id = id,
            )
        }
    }.map { }

    override suspend fun clearDueReminders(nowMs: Long): Result<Unit> =
        withContext(Dispatchers.Default) {
            runCatching { db.bookmarkQueries.clearDueReminders(nowMs) }
        }.map { }

    override fun isBookmarked(id: String): Flow<Boolean> {
        return db.bookmarkQueries.getById(id)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { it.isNotEmpty() }
    }

    private suspend fun syncTiebaStoreOnAdd(bookmark: Bookmark) {
        val quote = bookmark as? Bookmark.Quote ?: return
        if (!quote.sourceType.startsWith("${TiebaMapper.SOURCE_ID}.")) return
        val threadId = when (quote.sourceType) {
            "${TiebaMapper.SOURCE_ID}.Topic" -> quote.sourceId
            "${TiebaMapper.SOURCE_ID}.Comment" -> {
                // A floor bookmark names the post; the official store needs (tid, pid).
                // Legacy rows whose parent topic was never stored are not guessed at.
                val parent = quote.topicId?.takeIf { it.isNotBlank() } ?: return
                val pid = quote.postId?.takeIf { it.isNotBlank() }
                    ?: quote.sourceId.takeIf { it.isNotBlank() }
                    ?: return
                tiebaThreadStore.addStore(threadId = parent, postId = pid)
                return
            }
            else -> parseTiebaTopicBookmarkId(quote.id) ?: return
        }
        if (threadId.isBlank()) return
        // Remote-first: failed collect should surface to the UI instead of a local-only star.
        tiebaThreadStore.addStore(threadId = threadId, postId = threadId)
    }
}
