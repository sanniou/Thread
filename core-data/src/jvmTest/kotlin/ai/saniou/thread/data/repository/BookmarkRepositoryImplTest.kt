package ai.saniou.thread.data.repository

import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.data.source.tieba.TiebaThreadStoreSync
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import ai.saniou.thread.domain.model.bookmark.Bookmark
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class BookmarkRepositoryImplTest {
    @Test
    fun addPersistsBookmarkAndTagsAndPagingSourceReturnsThem() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            assertFalse(repository.isBookmarked("b1").first())

            repository.addBookmark(bookmark("b1", "saved article", 10, tags = listOf(tag("read-later"))))

            assertTrue(repository.isBookmarked("b1").first())
            val page = load(repository, query = null, tags = null)
            assertEquals(listOf("b1"), page.data.map(Bookmark::id))
            assertEquals(listOf("read-later"), page.data.single().tags.map(Tag::name))
            assertEquals(null, page.nextKey)
        }
    }

    @Test
    fun pagingSourceFiltersByQueryTagsAndCombination() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("a", "kotlin coroutines", 10, listOf(tag("read-later"))))
            repository.addBookmark(bookmark("b", "kotlin flows", 20, listOf(tag("favorite"))))
            repository.addBookmark(bookmark("c", "android notes", 30, listOf(tag("read-later"), tag("favorite"))))

            assertEquals(listOf("c", "b", "a"), load(repository, null, null).data.map(Bookmark::id))
            assertEquals(listOf("b", "a"), load(repository, "kotlin", null).data.map(Bookmark::id))
            assertEquals(listOf("c", "a"), load(repository, null, listOf("read-later")).data.map(Bookmark::id))
            assertEquals(
                listOf("c"),
                load(repository, "android", listOf("read-later", "favorite")).data.map(Bookmark::id),
            )
            assertTrue(load(repository, "missing", null).data.isEmpty())
            assertTrue(load(repository, null, listOf("missing")).data.isEmpty())
        }
    }

    @Test
    fun removeDeletesLocalRowWithoutRemoteCallForNonTiebaIds() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("b1", "saved", 10, listOf(tag("read-later"))))

            repository.removeBookmark("b1")

            assertFalse(repository.isBookmarked("b1").first())
            assertTrue(load(repository, null, null).data.isEmpty())
            assertTrue(db.database.bookmarkQueries.searchAllCount(type = null).executeAsOne() == 0L)
        }
    }

    @Test
    fun reAddingSameIdReplacesContentButKeepsSingleRow() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("b1", "first", 10))
            repository.addBookmark(bookmark("b1", "second", 20))

            val page = load(repository, null, null)
            assertEquals(1, page.data.size)
            assertEquals("second", (page.data.single() as Bookmark.Text).content)
            assertEquals(20L, page.data.single().createdAt.toEpochMilliseconds())
        }
    }

    @Test
    fun offsetPagesAndTypeFilterAreRealDatabasePredicates() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db)
            repository.addBookmark(bookmark("t1", "note one", 10, listOf(tag("read-later"))))
            repository.addBookmark(
                Bookmark.Link(
                    id = "l1",
                    createdAt = Instant.fromEpochMilliseconds(20),
                    tags = listOf(tag("favorite")),
                    url = "https://example.test/1",
                    title = "Kotlin link",
                    description = "desc",
                    favicon = null,
                ),
            )
            repository.addBookmark(
                Bookmark.Media(
                    id = "m1",
                    createdAt = Instant.fromEpochMilliseconds(30),
                    tags = emptyList(),
                    url = "https://example.test/1.mp4",
                    mimeType = "video/mp4",
                    duration = 12,
                ),
            )

            val first = repository.getBookmarksPage(limit = 2, offset = 0)
            assertEquals(listOf("m1", "l1"), first.items.map(Bookmark::id))
            assertEquals(3, first.total)

            val second = repository.getBookmarksPage(limit = 2, offset = 2)
            assertEquals(listOf("t1"), second.items.map(Bookmark::id))
            assertEquals(3, second.total)

            val links = repository.getBookmarksPage(type = "LINK", limit = 10, offset = 0)
            assertEquals(listOf("l1"), links.items.map(Bookmark::id))
            assertEquals(1, links.total)

            val search = repository.getBookmarksPage(query = "kotlin", type = "LINK", limit = 10, offset = 0)
            assertEquals(listOf("l1"), search.items.map(Bookmark::id))

            val tagged = repository.getBookmarksPage(tags = listOf("favorite"), limit = 10, offset = 0)
            assertEquals(listOf("l1"), tagged.items.map(Bookmark::id))

            assertEquals(
                mapOf("TEXT" to 1, "LINK" to 1, "MEDIA" to 1),
                repository.getBookmarkTypeCounts(),
            )
            assertEquals(mapOf("LINK" to 1), repository.getBookmarkTypeCounts(query = "kotlin"))
            // The tag filter is an "all of" match, so a two-tag request matches
            // no row that carries only one of them.
            assertEquals(mapOf("TEXT" to 1), repository.getBookmarkTypeCounts(tags = listOf("read-later")))
            assertEquals(emptyMap(), repository.getBookmarkTypeCounts(tags = listOf("read-later", "favorite")))
            assertEquals(listOf("favorite", "read-later"), repository.getKnownTags())
        }
    }

    private fun repository(db: TestDb): BookmarkRepositoryImpl {
        val threadStore = TiebaThreadStoreSync(
            api = unimplementedProxy<OfficialTiebaApi>(),
            webApi = unimplementedProxy<WebTiebaApi>(),
            parameterProvider = TiebaParameterProvider(NoopAccountRepository()),
        )
        return BookmarkRepositoryImpl(db.database, threadStore)
    }

    private fun bookmark(
        id: String,
        content: String,
        createdAt: Long,
        tags: List<Tag> = emptyList(),
    ) = Bookmark.Text(
        id = id,
        createdAt = Instant.fromEpochMilliseconds(createdAt),
        tags = tags,
        content = content,
    )

    private fun tag(name: String) = Tag(
        id = "tag-$name",
        name = name,
        type = TagType.USER,
    )

    private suspend fun load(
        repository: BookmarkRepositoryImpl,
        query: String?,
        tags: List<String>?,
    ): PagingSource.LoadResult.Page<Int, Bookmark> = assertIs(
        repository.getBookmarks(query, tags).load(
            PagingSource.LoadParams.Refresh(key = null, loadSize = 20, placeholdersEnabled = false),
        )
    )
}
