package ai.saniou.thread.data.paging

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * RemoteKey 命名空间必须把"会改变分页内容"的输入全部折进 `type`，否则切换过滤条件时
 * 会读到上一个条件的 `nextKey`，从旧游标继续，跳过或重复一整页。
 */
class RemoteKeyTypesTest {

    @Test
    fun theSameFiltersInAnyOrderNameTheSameNamespace() {
        val a = pagingRemoteKeyType("thread", "source" to "tieba", "thread" to "42", "po" to true)
        val b = pagingRemoteKeyType("thread", "thread" to "42", "po" to true, "source" to "tieba")

        assertEquals(a, b)
        assertEquals("thread:po=1&source=tieba&thread=42", a)
    }

    @Test
    fun aDifferentFilterNamesADifferentNamespace() {
        val all = pagingRemoteKeyType("thread", "source" to "tieba", "thread" to "42", "po" to false)
        val poOnly = pagingRemoteKeyType("thread", "source" to "tieba", "thread" to "42", "po" to true)
        val reversed = pagingRemoteKeyType(
            "thread",
            "source" to "tieba",
            "thread" to "42",
            "po" to false,
            "reverse" to true,
        )

        assertNotEquals(all, poOnly)
        assertNotEquals(all, reversed)
        // 同一 thread 的不同表面（帖子列表 vs 回复列表）也不能撞车
        assertNotEquals(
            pagingRemoteKeyType("thread", "source" to "tieba", "thread" to "42"),
            pagingRemoteKeyType("channel", "source" to "tieba", "thread" to "42"),
        )
    }

    @Test
    fun removingASourceDropsEveryNamespaceThatNamesIt() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        try {
            val tiebaThread = pagingRemoteKeyType(
                "thread",
                "source" to "tieba",
                "thread" to "42",
                "po" to false,
            )
            val tiebaChannel = pagingRemoteKeyType("channel", "source" to "tieba", "channel" to "7")
            val nmbThread = pagingRemoteKeyType(
                "thread",
                "source" to "nmb",
                "thread" to "42",
                "po" to false,
            )
            // 源 ID 作为命名空间最后一段（`trend:source=tieba`）：不能因为后面没有 `&` 而漏删
            val trailing = pagingRemoteKeyType("trend", "source" to "tieba")
            // 命名空间里没有 source 组件的键（订阅键）不属于任何源，删除源时保留
            val subscriptionKey = pagingRemoteKeyType("subscription", "key" to "tieba")

            val all = listOf(tiebaThread, tiebaChannel, nmbThread, trailing, subscriptionKey)
            all.forEachIndexed { index, type ->
                database.remoteKeyQueries.insertOrReplace(
                    targetId = "row-$index",
                    type = type,
                    prevKey = null,
                    nextKey = "next-$index",
                    lastUpdated = index.toLong(),
                )
            }

            database.remoteKeyQueries.deleteBySource("tieba")

            val remaining = all.filterIndexed { index, type ->
                database.remoteKeyQueries.remoteKeyByTargetId(
                    targetId = "row-$index",
                    type = type,
                ).executeAsOneOrNull() != null
            }

            assertEquals(listOf(nmbThread, subscriptionKey), remaining)
            assertTrue(
                database.remoteKeyQueries.remoteKeyByTargetId("row-2", nmbThread).executeAsOneOrNull() != null,
            )
        } finally {
            driver.close()
        }
    }
}
