package ai.saniou.thread.data.repository

import ai.saniou.thread.data.source.tieba.TiebaParameterProvider
import ai.saniou.thread.data.source.tieba.TiebaThreadStoreSync
import ai.saniou.thread.data.source.tieba.model.CommonResponse
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.model.bookmark.Bookmark
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * A floor bookmark must reach Tieba's official store as (tid, pid), not as the thread twice.
 *
 * The repository used to skip `Comment` bookmarks and pass `threadId` as `postId` for topic
 * ones; the official `addstore` then collected the thread instead of the saved floor. This
 * pins the payload the store now sends.
 */
class BookmarkFloorSyncTest {

    @Test
    fun aFloorBookmarkCollectsTheRealThreadAndPost() = runBlocking {
        val payloads = mutableListOf<String>()
        TestDb().use { db ->
            val repository = BookmarkRepositoryImpl(db.database, threadStore(payloads))

            repository.addBookmark(
                Bookmark.Quote(
                    id = "tieba.Comment.9001",
                    createdAt = Instant.fromEpochMilliseconds(1_000),
                    tags = emptyList(),
                    content = "楼层摘录",
                    sourceId = "9001",
                    sourceType = "tieba.Comment",
                    topicId = "42",
                    postId = "9001",
                    floor = 7,
                ),
            )
        }

        assertEquals(1, payloads.size)
        val payload = payloads.single()
        assertTrue(payload.contains("\"tid\":\"42\""), "the parent thread id is sent: $payload")
        assertTrue(payload.contains("\"pid\":\"9001\""), "the saved floor is sent: $payload")
    }

    @Test
    fun aLegacyFloorBookmarkWithoutParentTopicIsNotGuessed() = runBlocking {
        val payloads = mutableListOf<String>()
        TestDb().use { db ->
            val repository = BookmarkRepositoryImpl(db.database, threadStore(payloads))
            repository.addBookmark(
                Bookmark.Quote(
                    id = "tieba.Comment.9001",
                    createdAt = Instant.fromEpochMilliseconds(1_000),
                    tags = emptyList(),
                    content = "旧收藏",
                    sourceId = "9001",
                    sourceType = "tieba.Comment",
                ),
            )
        }
        assertTrue(payloads.isEmpty(), "no topic id means no remote write to invent one")
    }

    private fun threadStore(payloads: MutableList<String>): TiebaThreadStoreSync {
        val api = Proxy.newProxyInstance(
            OfficialTiebaApi::class.java.classLoader,
            arrayOf(OfficialTiebaApi::class.java),
        ) { _, method, args ->
            if (method.name == "addStore") {
                payloads += args!![0] as String
                CommonResponse()
            } else {
                error("Unexpected call to OfficialTiebaApi.${method.name}")
            }
        } as OfficialTiebaApi
        return TiebaThreadStoreSync(
            api = api,
            webApi = unimplementedProxy<WebTiebaApi>(),
            parameterProvider = TiebaParameterProvider(NoopAccountRepository()),
        )
    }
}