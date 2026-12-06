package ai.saniou.thread.data.database

import ai.saniou.thread.db.Database
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseMigrationTest {
    @Test
    fun migratesVersionOneReaderStateWithoutRecreatingDatabase() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

        Database.Schema.synchronous().migrate(driver, oldVersion = 1L, newVersion = 3L)
        val database = createDatabase(driver)
        database.articleQueries.upsertArticleUserState(
            articleId = "migrated",
            isRead = 1L,
            isBookmarked = 1L,
            updatedAt = 42L,
        )

        val state = database.articleQueries.getArticleUserState("migrated").executeAsOne()
        assertEquals(1L, state.isRead)
        assertEquals(1L, state.isBookmarked)
        assertEquals(42L, state.updatedAt)
        database.channelQueries.upsertChannelVisit("nmb", "4", 99L)
        assertEquals(99L, database.channelQueries.getChannelVisit("nmb", "4").executeAsOne().visitedAt)
        driver.close()
    }

    @Test
    fun addsVersionFourPagingIndexesWithoutRecreatingCachedContent() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.executeStatement(
            """
            CREATE TABLE ArticleEntity (
                feedSourceId TEXT NOT NULL,
                publishDate INTEGER NOT NULL,
                isRead INTEGER NOT NULL,
                isBookmarked INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            CREATE TABLE Subscription (
                subscriptionKey TEXT NOT NULL,
                subscriptionTime INTEGER NOT NULL,
                topicId TEXT NOT NULL
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            CREATE TABLE Comment (
                sourceId TEXT NOT NULL,
                topicId TEXT NOT NULL,
                floor INTEGER NOT NULL,
                userHash TEXT NOT NULL,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            CREATE TABLE Topic (
                sourceId TEXT NOT NULL,
                channelId TEXT NOT NULL,
                authorId TEXT NOT NULL,
                lastReplyAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )

        Database.Schema.synchronous().migrate(driver, oldVersion = 3L, newVersion = 4L)

        val expected = setOf(
            "idx_article_source_published",
            "idx_article_unread_published",
            "idx_article_bookmarked_published",
            "idx_subscription_key_time",
            "idx_comment_topic_floor",
            "idx_comment_source_user_created",
            "idx_topic_source_channel_reply",
            "idx_topic_source_author_reply",
        )
        assertTrue(driver.indexNames().containsAll(expected))
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }

    @Test
    fun addsVersionFiveInboxWithoutTouchingExistingTables() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().migrate(driver, oldVersion = 4L, newVersion = 5L)
        driver.executeStatement(
            """
            INSERT INTO InboxEventEntity(
                id, kind, sourceId, title, summary, occurredAt, muted, priority
            ) VALUES ('migration', 'SYSTEM', 'thread', 'Ready', '', 1, 0, 0)
            """.trimIndent(),
        )
        val count = driver.executeQuery(
            identifier = null,
            sql = "SELECT count(*) FROM InboxEventEntity",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0) ?: 0L)
            },
            parameters = 0,
        ).value
        assertEquals(1L, count)
        driver.close()
    }

    @Test
    fun addsVersionSixSocialGraphAndCollectionIndex() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().migrate(driver, oldVersion = 4L, newVersion = 6L)
        driver.executeStatement(
            """
            INSERT INTO SocialSourceEntity(id, displayName, baseUrl, enabled, lastSyncAt)
            VALUES ('mastodon', 'Mastodon', 'https://example.social', 1, NULL)
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            INSERT INTO SocialPostEntity(
                id, sourceId, authorId, authorName, body, createdAt
            ) VALUES ('1', 'mastodon', 'u1', 'Alice', 'hello graph', 10)
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            INSERT INTO ContentGraphEdgeEntity(
                fromKind, fromId, fromSourceId, fromParentId,
                toKind, toId, toSourceId, toParentId,
                relation, weight, createdAt
            ) VALUES (
                'SOCIAL_POST', '1', 'mastodon', '',
                'SOCIAL_POST', '0', 'mastodon', '',
                'REPLY_TO', 1.0, 10
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            INSERT INTO SmartCollectionIndexEntity(
                contentKey, contentKind, contentId, sourceId, sourceName,
                title, body, author, publishedAt
            ) VALUES (
                'SOCIAL_POST:mastodon:1', 'SOCIAL_POST', '1', 'mastodon', 'Mastodon',
                'Alice', 'hello graph', 'Alice', 10
            )
            """.trimIndent(),
        )
        val socialCount = driver.executeQuery(
            identifier = null,
            sql = "SELECT count(*) FROM SocialPostEntity",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0) ?: 0L)
            },
            parameters = 0,
        ).value
        val edgeCount = driver.executeQuery(
            identifier = null,
            sql = "SELECT count(*) FROM ContentGraphEdgeEntity",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0) ?: 0L)
            },
            parameters = 0,
        ).value
        assertEquals(1L, socialCount)
        assertEquals(1L, edgeCount)
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }


    @Test
    fun addsVersionTenLibraryColumnsAndMyRepliesWithoutLosingRows() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // The version-9 shapes (no floor/name/reminder, no resume position).
        driver.executeStatement(
            """
            CREATE TABLE Bookmark (
                id TEXT NOT NULL PRIMARY KEY,
                type TEXT NOT NULL,
                createdAt INTEGER NOT NULL,
                content TEXT,
                url TEXT,
                sourceId TEXT,
                sourceType TEXT,
                title TEXT,
                description TEXT,
                favicon TEXT,
                width INTEGER,
                height INTEGER,
                mimeType TEXT,
                duration INTEGER
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            CREATE TABLE History (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                itemId TEXT NOT NULL,
                sourceId TEXT NOT NULL,
                accessTime INTEGER NOT NULL,
                UNIQUE(type, itemId, sourceId)
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            "INSERT INTO Bookmark(id, type, createdAt, content, sourceId, sourceType) " +
                "VALUES ('tieba.Comment.9001', 'QUOTE', 10, '摘录', '9001', 'tieba.Comment')",
        )
        driver.executeStatement(
            "INSERT INTO History(type, itemId, sourceId, accessTime) " +
                "VALUES ('post', '42', 'tieba', 10)",
        )

        Database.Schema.synchronous().migrate(driver, oldVersion = 9L, newVersion = 10L)

        // The legacy rows survive; the new columns read as NULL/0.
        driver.executeStatement(
            "UPDATE Bookmark SET topicId = '42', floor = 7, name = '名字' " +
                "WHERE id = 'tieba.Comment.9001'",
        )
        val bookmark = driver.executeQuery(
            identifier = null,
            sql = "SELECT topicId, postId, floor, name, reminderAt FROM Bookmark",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(
                    listOf(
                        cursor.getString(0),
                        cursor.getString(1),
                        cursor.getLong(2),
                        cursor.getString(3),
                        cursor.getLong(4),
                    ),
                )
            },
            parameters = 0,
        ).value
        assertEquals("42", bookmark[0])
        assertEquals(7L, bookmark[2])
        assertEquals("名字", bookmark[3])
        assertNull(bookmark[4])

        val history = driver.executeQuery(
            identifier = null,
            sql = "SELECT position, poOnly, reverse FROM History",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(
                    listOf(cursor.getLong(0), cursor.getLong(1), cursor.getLong(2)),
                )
            },
            parameters = 0,
        ).value
        assertNull(history[0])
        assertEquals(0L, history[1])
        assertEquals(0L, history[2])

        driver.executeStatement(
            "INSERT INTO MyReply(id, sourceId, topicId, topicTitle, excerpt, createdAt) " +
                "VALUES ('r1', 'tieba', '42', '标题', '回复', 10)",
        )
        val replies = driver.executeQuery(
            identifier = null,
            sql = "SELECT count(*) FROM MyReply",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0))
            },
            parameters = 0,
        ).value
        assertEquals(1L, replies)
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }

    @Test
    fun addsVersionSevenContentBlocksWithoutRecreatingDatabase() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().migrate(driver, oldVersion = 6L, newVersion = 7L)
        driver.executeStatement(
            """
            INSERT INTO ContentBlockEntity(type, keywords, userId, userName, createdAt)
            VALUES ('KEYWORD', '["spam"]', NULL, NULL, 1)
            """.trimIndent(),
        )
        val count = driver.executeQuery(
            identifier = null,
            sql = "SELECT count(*) FROM ContentBlockEntity",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0) ?: 0L)
            },
            parameters = 0,
        ).value
        assertEquals(1L, count)
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }

    @Test
    fun addsVersionEightInboxActorWithoutRecreatingExistingRows() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // The version-7 table shape (no actorName yet).
        driver.executeStatement(
            """
            CREATE TABLE InboxEventEntity (
                id TEXT NOT NULL PRIMARY KEY,
                kind TEXT NOT NULL,
                sourceId TEXT NOT NULL,
                title TEXT NOT NULL,
                summary TEXT NOT NULL,
                contentKind TEXT,
                contentId TEXT,
                contentSourceId TEXT,
                parentId TEXT,
                canonicalUrl TEXT,
                occurredAt INTEGER NOT NULL,
                readAt INTEGER,
                muted INTEGER NOT NULL DEFAULT 0,
                priority INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            INSERT INTO InboxEventEntity(
                id, kind, sourceId, title, summary, occurredAt, muted, priority
            ) VALUES ('legacy', 'SYSTEM', 'thread', 'Ready', '', 1, 0, 0)
            """.trimIndent(),
        )
        Database.Schema.synchronous().migrate(driver, oldVersion = 7L, newVersion = 8L)
        // The pre-existing row survives with a NULL actor, which the UI shows as
        // "source did not report one".
        val legacyActor = driver.executeQuery(
            identifier = null,
            sql = "SELECT actorName FROM InboxEventEntity WHERE id = 'legacy'",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getString(0))
            },
            parameters = 0,
        ).value
        assertEquals(null, legacyActor)
        driver.executeStatement(
            """
            UPDATE InboxEventEntity SET actorName = '岛民甲' WHERE id = 'legacy'
            """.trimIndent(),
        )
        val actor = driver.executeQuery(
            identifier = null,
            sql = "SELECT actorName FROM InboxEventEntity WHERE id = 'legacy'",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getString(0))
            },
            parameters = 0,
        ).value
        assertEquals("岛民甲", actor)
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }

    @Test
    fun addsVersionNineReadLaterWithoutTouchingExistingTables() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().migrate(driver, oldVersion = 8L, newVersion = 9L)

        // The new table exists and is empty: there is no legacy read-later data.
        val emptyCount = driver.executeQuery(
            identifier = null,
            sql = "SELECT count(*) FROM ReadLater",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getLong(0) ?: 0L)
            },
            parameters = 0,
        ).value
        assertEquals(0L, emptyCount)

        // One row round-trips, so the columns and the keyset index are the ones the
        // repository reads.
        driver.executeStatement(
            """
            INSERT INTO ReadLater(id, sourceId, sourceType, targetId, title, excerpt, url, createdAt)
            VALUES ('nmb.Topic.t1', 'nmb', 'Topic', 't1', 'Title', NULL, NULL, 10)
            """.trimIndent(),
        )
        val stored = driver.executeQuery(
            identifier = null,
            sql = "SELECT title FROM ReadLater WHERE id = 'nmb.Topic.t1'",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(cursor.getString(0))
            },
            parameters = 0,
        ).value
        assertEquals("Title", stored)
        assertTrue(
            driver.indexNames().containsAll(
                setOf("idx_read_later_created_at", "idx_read_later_target"),
            ),
        )
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }

    @Test
    fun addsVersionTenContentBlockScopeWithoutLosingRules() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // The version-10 table shape: no scope columns yet, one global rule already stored.
        driver.executeStatement(
            """
            CREATE TABLE ContentBlockEntity (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                keywords TEXT NOT NULL DEFAULT '[]',
                userId TEXT,
                userName TEXT,
                createdAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        driver.executeStatement(
            """
            INSERT INTO ContentBlockEntity(type, keywords, userId, userName, createdAt)
            VALUES ('KEYWORD', '["剧透"]', NULL, NULL, 1)
            """.trimIndent(),
        )

        Database.Schema.synchronous().migrate(driver, oldVersion = 10L, newVersion = 11L)

        // The legacy rule survives and reads back as a global rule (`scopeKind` NULL), which is
        // exactly what it meant before scopes existed.
        val legacy = driver.executeQuery(
            identifier = null,
            sql = "SELECT keywords, scopeKind, scopeSourceId, scopeTargetId FROM ContentBlockEntity",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(
                    listOf(
                        cursor.getString(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getString(3),
                    ),
                )
            },
            parameters = 0,
        ).value
        assertEquals(listOf("""["剧透"]""", null, null, null), legacy)

        // A scoped rule round-trips through the new columns and the scope index exists.
        driver.executeStatement(
            """
            INSERT INTO ContentBlockEntity(type, keywords, userId, userName, createdAt, scopeKind, scopeSourceId, scopeTargetId)
            VALUES ('KEYWORD', '["a"]', NULL, NULL, 2, 'CHANNEL', 'discourse', '12')
            """.trimIndent(),
        )
        val scoped = driver.executeQuery(
            identifier = null,
            sql = "SELECT scopeKind, scopeSourceId, scopeTargetId FROM ContentBlockEntity WHERE createdAt = 2",
            mapper = { cursor ->
                cursor.next()
                QueryResult.Value(
                    listOf(cursor.getString(0), cursor.getString(1), cursor.getString(2)),
                )
            },
            parameters = 0,
        ).value
        assertEquals(listOf("CHANNEL", "discourse", "12"), scoped)
        assertTrue(driver.indexNames().contains("idx_content_block_scope"))
        assertEquals(11L, Database.Schema.version)
        driver.close()
    }

    private fun SqlDriver.executeStatement(sql: String) {
        execute(identifier = null, sql = sql, parameters = 0).value
    }

    private fun SqlDriver.indexNames(): Set<String> = executeQuery(
        identifier = null,
        sql = "SELECT name FROM sqlite_master WHERE type = 'index'",
        mapper = { cursor ->
            val names = buildSet {
                while (cursor.next().value) {
                    cursor.getString(0)?.let(::add)
                }
            }
            QueryResult.Value(names)
        },
        parameters = 0,
    ).value
}
