package ai.saniou.thread.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Boundary tests for [ReferenceRepositoryImpl]: NMB reference HTML is fetched once, parsed,
 * persisted with its images and then served from SQLDelight; remote failures are not cached.
 */
class ReferenceRepositoryImplTest {

    @Test
    fun fetchesParsesAndCachesTheReference() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onRefHtml = { id -> referenceHtml(id) })
            val repository = ReferenceRepositoryImpl(api, db.database)

            val comment = repository.getReference(7).first()

            assertEquals("7", comment.id)
            assertEquals("42", comment.topicId)
            assertEquals("引用标题", comment.title)
            assertEquals(
                "https://cdn.example.test/image/7.jpg",
                comment.images.single().originalUrl,
            )
            assertEquals(listOf(7L), api.refHtmlCalls)
            assertEquals("https://www.nmbxd1.com/Home/Forum/ref", api.refHtmlUrls.single())

            // A second collection must be served by the local row, not the remote parser.
            val cached = repository.getReference(7).first()
            assertEquals(comment.id, cached.id)
            assertEquals("引用标题", cached.title)
            assertEquals(listOf(7L), api.refHtmlCalls)
        }
    }

    @Test
    fun aConfiguredRefHostIsUsedForTheHtmlFetch() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onRefHtml = { id -> referenceHtml(id) })
            val repository = ReferenceRepositoryImpl(api, db.database) {
                "https://ref-pin.test"
            }

            repository.getReference(11).first()

            assertEquals("https://ref-pin.test/Home/Forum/ref", api.refHtmlUrls.single())
        }
    }

    @Test
    fun remoteFailureIsPropagatedAndDoesNotWriteTheCache() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onRefHtml = { error("ref endpoint down") })
            val repository = ReferenceRepositoryImpl(api, db.database)

            val result = runCatching { repository.getReference(9).first() }

            assertTrue(result.isFailure)
            assertEquals("ref endpoint down", result.exceptionOrNull()?.message)
            assertEquals(1, api.refHtmlCalls.size)
            assertNull(
                db.database.commentQueries.getCommentById("nmb", "9").executeAsOneOrNull(),
            )
        }
    }

    @Test
    fun parsedReferenceCarriesAuthorAndImages() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(onRefHtml = { referenceHtml(7) })
            val repository = ReferenceRepositoryImpl(api, db.database)

            val comment = repository.getReference(7).first()

            assertEquals("无名氏", comment.author.name)
            assertEquals("abc", comment.author.id)
            assertTrue(comment.content.contains("正文"))
        }
    }

    private fun referenceHtml(id: Long): String = """
        <a href="/t/42" class="h-threads-info-id">No.$id</a>
        <span class="h-threads-info-title">引用标题</span>
        <span class="h-threads-info-email">无名氏</span>
        <span class="h-threads-info-uid">ID:abc</span>
        <span class="h-threads-info-createdat">2026-07-16(四)10:20:30</span>
        <div class="h-threads-content">正文 &amp; 引用</div>
        <a class="h-threads-img-a" href="//cdn.example.test/image/$id.jpg">image</a>
    """.trimIndent()
}
