package ai.saniou.thread.data.repository

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class InboxRepositoryImplTest {
    @Test
    fun offsetPagesAreNewestFirstSkipMutedAndCarryTheTotal() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val repository = InboxRepositoryImpl(database)

        repository.setSourceMuted("muted-source", true)
        repository.upsert(
            InboxEvent(
                id = "old",
                kind = InboxKind.REPLY,
                sourceId = "muted-source",
                title = "Old muted",
                summary = "hidden",
                reference = null,
                occurredAt = Instant.fromEpochMilliseconds(100),
            ),
        )
        repository.upsert(
            InboxEvent(
                id = "middle",
                kind = InboxKind.SYSTEM,
                sourceId = "forum",
                title = "Middle",
                summary = "visible",
                reference = null,
                occurredAt = Instant.fromEpochMilliseconds(200),
                readAt = Instant.fromEpochMilliseconds(250),
            ),
        )
        repository.upsert(
            InboxEvent(
                id = "newest",
                kind = InboxKind.MENTION,
                sourceId = "forum",
                title = "Newest",
                summary = "visible",
                reference = null,
                occurredAt = Instant.fromEpochMilliseconds(300),
                actorName = "岛民甲",
            ),
        )

        val first = repository.getInboxPage(InboxFilter(), limit = 1, offset = 0)
        assertEquals(listOf("newest"), first.items.map { it.id })
        assertEquals(2, first.total)
        assertEquals("岛民甲", first.items.single().actorName)

        val second = repository.getInboxPage(InboxFilter(), limit = 1, offset = 1)
        assertEquals(listOf("middle"), second.items.map { it.id })
        assertTrue(second.items.single().isRead)
        assertNull(second.items.single().actorName)

        // Muted rows are included only when the filter asks for them.
        val includingMuted = repository.getInboxPage(
            InboxFilter(includeMuted = true),
            limit = 10,
            offset = 0,
        )
        assertEquals(listOf("newest", "middle", "old"), includingMuted.items.map { it.id })
        assertEquals(3, includingMuted.total)

        driver.close()
    }

    @Test
    fun filterCountsCoverUnreadMentionAndTheSystemPair() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val repository = InboxRepositoryImpl(database)

        listOf(
            InboxKind.MENTION to false,
            InboxKind.REPLY to true,
            InboxKind.SYSTEM to false,
            InboxKind.ANNOUNCEMENT to false,
        ).forEachIndexed { index, (kind, read) ->
            repository.upsert(
                InboxEvent(
                    id = "e$index",
                    kind = kind,
                    sourceId = "forum",
                    title = "Event $index",
                    summary = "",
                    reference = null,
                    occurredAt = Instant.fromEpochMilliseconds(index.toLong()),
                    readAt = if (read) Instant.fromEpochMilliseconds(1) else null,
                ),
            )
        }

        val counts = repository.getInboxFilterCounts()
        assertEquals(4, counts.all)
        assertEquals(3, counts.unread)
        assertEquals(1, counts.mentions)
        assertEquals(2, counts.system)

        val system = repository.getInboxPage(InboxFilter(systemOnly = true), limit = 10, offset = 0)
        assertEquals(listOf("e3", "e2"), system.items.map { it.id })

        val unread = repository.getInboxPage(InboxFilter(unreadOnly = true), limit = 10, offset = 0)
        assertEquals(3, unread.total)
        assertTrue(unread.items.none { it.isRead })

        val mentions = repository.getInboxPage(
            InboxFilter(kind = InboxKind.MENTION),
            limit = 10,
            offset = 0,
        )
        assertEquals(listOf("e0"), mentions.items.map { it.id })

        driver.close()
    }

    @Test
    fun mutedSourceIdsComeFromTheStoredPreferences() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val repository = InboxRepositoryImpl(database)

        assertEquals(emptySet(), repository.observeMutedSourceIds().first())
        repository.setSourceMuted("reader-a", true)
        repository.setSourceMuted("forum-b", false)
        repository.setSourceMuted("forum-b", true)
        repository.setSourceMuted("forum-b", false)

        assertEquals(setOf("reader-a"), repository.observeMutedSourceIds().first())
        driver.close()
    }

    @Test
    fun largeMixedInboxSupportsCountsMuteAndPaging() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val repository = InboxRepositoryImpl(database)

        repeat(240) { index ->
            val source = if (index % 2 == 0) "reader-a" else "forum-b"
            repository.upsert(
                InboxEvent(
                    id = "event-$index",
                    kind = if (index % 3 == 0) InboxKind.READER_UPDATE else InboxKind.REPLY,
                    sourceId = source,
                    title = "Update $index",
                    summary = "A searchable notification number $index",
                    reference = ContentReference(
                        kind = if (source.startsWith("reader")) ContentReferenceKind.ARTICLE else ContentReferenceKind.TOPIC,
                        id = index.toString(),
                        sourceId = source.takeUnless { it.startsWith("reader") },
                    ),
                    occurredAt = Instant.fromEpochMilliseconds(index.toLong()),
                ),
            )
        }

        val initial = repository.observeSummary().first { it.total == 240 }
        assertEquals(240, initial.unread)
        assertEquals(2, initial.sourceCounts.size)

        repository.markAllRead(InboxFilter(sourceId = "reader-a"))
        val halfRead = repository.observeSummary().first { it.unread == 120 }
        assertEquals(120, halfRead.sourceCounts.first { it.sourceId == "reader-a" }.total)

        repository.setSourceMuted("forum-b", true)
        val muted = repository.observeSummary().first { it.muted == 120 }
        assertEquals(0, muted.unread)
        assertTrue(muted.sourceCounts.first { it.sourceId == "forum-b" }.muted)

        repository.upsert(
            InboxEvent(
                id = "future",
                kind = InboxKind.SYSTEM,
                sourceId = "forum-b",
                title = "Future",
                summary = "inherits preference",
                reference = null,
                occurredAt = Instant.fromEpochMilliseconds(999),
            ),
        )
        assertEquals(1L, database.inboxEventQueries.getInboxEvent("future").executeAsOne().muted)

        val page = repository.getInboxPage(InboxFilter(includeMuted = true), limit = 40, offset = 200)
        assertEquals(40, page.items.size)
        assertEquals(241, page.total)
        assertFalse(page.items.map { it.id }.contains("future"))

        // The default page neither reads nor returns the muted source.
        val visible = repository.getInboxPage(InboxFilter(), limit = 240, offset = 0)
        assertEquals(120, visible.total)
        assertTrue(visible.items.none { it.sourceId == "forum-b" })

        driver.close()
    }

    @Test
    fun eventByIdReadsOneStoredRow() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val repository = InboxRepositoryImpl(database)

        repository.upsert(
            InboxEvent(
                id = "one",
                kind = InboxKind.ANNOUNCEMENT,
                sourceId = "nmb",
                title = "公告",
                summary = "内容",
                reference = ContentReference(
                    kind = ContentReferenceKind.ARTICLE,
                    id = "a1",
                    sourceId = "feed",
                    canonicalUrl = "https://example.test/a1",
                ),
                occurredAt = Instant.fromEpochMilliseconds(10),
            ),
        )

        val event = repository.getInboxEvent("one")
        assertEquals("https://example.test/a1", event?.reference?.canonicalUrl)
        assertEquals(ContentReferenceKind.ARTICLE, event?.reference?.kind)
        assertNull(repository.getInboxEvent("missing"))
        driver.close()
    }
    @Test
    fun syncedUpsertKeepsLocalReadAndMuteState() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val repository = InboxRepositoryImpl(database)

        fun event(readAt: Instant?, title: String = "服务器标题") = InboxEvent(
            id = "discourse:notif:1",
            kind = InboxKind.MENTION,
            sourceId = "discourse",
            title = title,
            summary = "",
            reference = null,
            occurredAt = Instant.fromEpochMilliseconds(100),
            readAt = readAt,
        )

        // First sync inserts an unread row.
        repository.upsertSynced(event(readAt = null))
        assertNull(repository.getInboxEvent("discourse:notif:1")?.readAt)

        // The reader marks it read and mutes the source; the next sync still reports
        // it unread, and both local flags must survive.
        repository.markRead("discourse:notif:1", read = true)
        repository.setSourceMuted("discourse", true)
        repository.upsertSynced(event(readAt = null, title = "更新后的标题"))

        val kept = requireNotNull(repository.getInboxEvent("discourse:notif:1"))
        assertTrue(kept.isRead)
        assertTrue(kept.muted)
        // Everything the server owns is still refreshed.
        assertEquals("更新后的标题", kept.title)

        // An unread local row does follow the server's read flag.
        repository.upsert(
            InboxEvent(
                id = "other:notif:1",
                kind = InboxKind.REPLY,
                sourceId = "other",
                title = "未读",
                summary = "",
                reference = null,
                occurredAt = Instant.fromEpochMilliseconds(200),
            ),
        )
        repository.upsertSynced(
            InboxEvent(
                id = "other:notif:1",
                kind = InboxKind.REPLY,
                sourceId = "other",
                title = "未读",
                summary = "",
                reference = null,
                occurredAt = Instant.fromEpochMilliseconds(200),
                readAt = Instant.fromEpochMilliseconds(300),
            ),
        )
        assertEquals(
            Instant.fromEpochMilliseconds(300),
            repository.getInboxEvent("other:notif:1")?.readAt,
        )
        driver.close()
    }

}
