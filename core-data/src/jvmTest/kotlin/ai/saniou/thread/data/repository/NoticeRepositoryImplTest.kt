package ai.saniou.thread.data.repository

import ai.saniou.thread.data.source.nmb.remote.dto.NmbNotice
import ai.saniou.thread.network.SaniouResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoticeRepositoryImplTest {
    @Test
    fun successfulFetchCachesNoticeAndCreatesInboxEventThenThrottles() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(
                onNotice = { SaniouResult.Success(NmbNotice("hello", 1, true)) },
            )
            val settings = SettingsRepositoryImpl(db.database)
            val repository = NoticeRepositoryImpl(api, db.database, settings)
            assertEquals(null, repository.getLatestNotice().first())

            repository.fetchAndCacheNotice()

            assertEquals(1, api.noticeCalls)
            val notice = assertNotNull(repository.getLatestNotice().first())
            assertEquals("hello", notice.content)
            val id = "hello".hashCode().toString()
            val event = assertNotNull(db.database.inboxEventQueries.getInboxEvent("notice:nmb:$id").executeAsOneOrNull())
            assertEquals("ANNOUNCEMENT", event.kind)
            assertEquals("社区公告", event.title)
            assertEquals(null, event.readAt)

            repository.fetchAndCacheNotice()
            assertEquals(1, api.noticeCalls, "fetch is throttled for one day")
        }
    }

    @Test
    fun disabledNoticeIsCachedButDoesNotCreateInboxEvent() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(
                onNotice = { SaniouResult.Success(NmbNotice("disabled", 1, false)) },
            )
            val repository = NoticeRepositoryImpl(api, db.database, SettingsRepositoryImpl(db.database))

            repository.fetchAndCacheNotice()

            assertEquals(null, repository.getLatestNotice().first())
            assertTrue(db.database.noticeQueries.getEnabledNotices().executeAsList().isEmpty())
            assertEquals(0L, db.database.inboxEventQueries.getInboxSummary().executeAsOne().totalCount)
            assertEquals(
                null,
                db.database.inboxEventQueries.getInboxEvent("notice:nmb:${"disabled".hashCode()}").executeAsOneOrNull(),
            )
        }
    }

    @Test
    fun apiErrorPropagatesAndLeavesCacheUntouched() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(
                onNotice = { @Suppress("UNCHECKED_CAST") (SaniouResult.Error(IllegalStateException("offline")) as SaniouResult<NmbNotice>) },
            )
            val repository = NoticeRepositoryImpl(api, db.database, SettingsRepositoryImpl(db.database))

            val error = assertFailsWith<IllegalStateException> { repository.fetchAndCacheNotice() }

            assertEquals("offline", error.message)
            assertTrue(db.database.noticeQueries.getEnabledNotices().executeAsList().isEmpty())
            assertEquals(null, repository.getLatestNotice().first())
        }
    }

    @Test
    fun markAsReadHidesLatestNoticeAndMarksItsInboxEvent() = runBlocking {
        TestDb().use { db ->
            val api = FakeNmbXdApi(
                onNotice = { SaniouResult.Success(NmbNotice("read me", 1, true)) },
            )
            val repository = NoticeRepositoryImpl(api, db.database, SettingsRepositoryImpl(db.database))
            repository.fetchAndCacheNotice()
            val id = "read me".hashCode().toString()
            assertNotNull(repository.getLatestNotice().first())

            repository.markAsRead(id)

            assertNull(repository.getLatestNotice().first())
            val event = assertNotNull(db.database.inboxEventQueries.getInboxEvent("notice:nmb:$id").executeAsOneOrNull())
            assertNotNull(event.readAt)
            Unit
        }
    }
}
