package ai.saniou.thread.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The diagnostics row needs a log that cannot leak a session and cannot grow without bound.
 * Both properties are asserted here, not just described in a comment.
 */
class NetworkRequestLogTest {

    @Test
    fun theQueryStringAndFragmentAreDropped() {
        val log = NetworkRequestLog()

        log.record("GET", "https://linux.do/latest.json?api_key=secret&page=2#frag", 200, 12)

        val entry = log.entries.value.single()
        assertEquals("linux.do", entry.host)
        assertEquals("latest.json", entry.path)
        assertFalse(entry.toLine().contains("secret"))
        assertFalse(entry.toLine().contains("page=2"))
    }

    @Test
    fun theBufferIsBoundedAndKeepsTheNewestFirst() {
        val log = NetworkRequestLog(capacity = 3)

        repeat(5) { index -> log.record("GET", "https://linux.do/$index", 200, index.toLong()) }

        assertEquals(3, log.entries.value.size)
        assertEquals(listOf("4", "3", "2"), log.entries.value.map { it.path })
    }

    @Test
    fun aFailedRequestCarriesTheRealErrorAndIsNotSucceeded() {
        val log = NetworkRequestLog()

        log.record("GET", "https://linux.do/x", null, 30, error = "ConnectException: refused")

        val entry = log.entries.value.single()
        assertFalse(entry.succeeded)
        assertTrue(entry.toLine().contains("ConnectException"))
    }

    @Test
    fun exportTextIsEmptyWhenNothingHappened() {
        assertEquals("请求记录为空", NetworkRequestLog().exportText())
    }

    @Test
    fun exportTextListsEveryEntryNewestFirst() {
        val log = NetworkRequestLog()
        log.record("GET", "https://linux.do/first", 200, 10)
        log.record("POST", "https://api.nmb.best/second", 500, 20)

        val text = log.exportText()

        assertTrue(text.startsWith("Thread 网络请求记录（最近 2 条"))
        val lines = text.lines().filter { it.contains("linux.do") || it.contains("api.nmb.best") }
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("api.nmb.best"))
    }

    @Test
    fun clearDropsEverything() {
        val log = NetworkRequestLog()
        log.record("GET", "https://linux.do/x", 200, 1)

        log.clear()

        assertTrue(log.entries.value.isEmpty())
    }
}
