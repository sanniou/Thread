package ai.saniou.thread.data.cache

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The chat bookmark id map must survive a process restart and must not collide across keys. */
class ChatBookmarkIdStoreTest {

    @Test
    fun bookmarkIdsSurviveANewStoreInstanceAndStayKeyScoped() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        val store = SqliteChatBookmarkIdStore(database)

        store.put("forum", "9", "101", "501")

        // A new instance over the same database is what a restart produces.
        val reopened = SqliteChatBookmarkIdStore(database)
        assertEquals("501", reopened.get("forum", "9", "101"))
        assertNull(reopened.get("forum", "9", "102"))
        assertNull(reopened.get("other-forum", "9", "101"))

        store.remove("forum", "9", "101")
        assertNull(store.get("forum", "9", "101"))
    }
}
