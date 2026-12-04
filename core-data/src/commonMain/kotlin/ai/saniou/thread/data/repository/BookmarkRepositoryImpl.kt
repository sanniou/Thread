package ai.saniou.thread.data.repository

import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.BookmarkTag
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.data.source.tieba.TiebaMapper
import ai.saniou.thread.data.source.tieba.TiebaThreadStoreSync
import ai.saniou.thread.data.source.tieba.parseTiebaTopicBookmarkId
import ai.saniou.thread.domain.model.bookmark.Bookmark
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

        val total = when {
            hasQuery && hasTags -> db.bookmarkQueries.searchByQueryAndTagsCount(
                query = keyword,
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
                type = typeFilter,
            ).executeAsOne()
            hasQuery -> db.bookmarkQueries.searchByQueryCount(keyword, typeFilter).executeAsOne()
            hasTags -> db.bookmarkQueries.searchByTagsCount(
                tags = normalizedTags,
                tagCount = normalizedTags.size.toLong(),
                type = typeFilter,
            ).executeAsOne()
            else -> db.bookmarkQueries.searchAllCount(typeFilter).executeAsOne()
        }.toInt()

        BookmarkPage(items = rows, total = total)
    }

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
            parseTiebaTopicBookmarkId(id)?.let { threadId ->
                // Best-effort remote rmstore; local remove still proceeds if already uncollected.
                runCatching { tiebaThreadStore.removeStore(threadId) }
            }
            db.bookmarkQueries.deleteById(id)
        }
    }

    override fun isBookmarked(id: String): Flow<Boolean> {
        return db.bookmarkQueries.getById(id)
            .asFlow()
            .mapToList(Dispatchers.Default)
            .map { it.isNotEmpty() }
    }

    private suspend fun syncTiebaStoreOnAdd(bookmark: Bookmark) {
        val quote = bookmark as? Bookmark.Quote ?: return
        if (!quote.sourceType.startsWith("${TiebaMapper.SOURCE_ID}.")) return
        val threadId = when {
            quote.sourceType == "${TiebaMapper.SOURCE_ID}.Topic" -> quote.sourceId
            quote.sourceType == "${TiebaMapper.SOURCE_ID}.Comment" -> {
                // Comment bookmarks store the post id in sourceId; official store needs tid.
                // Prefer bookmark id shape tieba.Comment.* only when parent is unknown — skip remote.
                return
            }
            else -> parseTiebaTopicBookmarkId(quote.id) ?: return
        }
        if (threadId.isBlank()) return
        // Remote-first: failed collect should surface to the UI instead of a local-only star.
        tiebaThreadStore.addStore(threadId = threadId, postId = threadId)
    }
}
