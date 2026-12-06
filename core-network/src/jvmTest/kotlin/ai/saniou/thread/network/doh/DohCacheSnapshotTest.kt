package ai.saniou.thread.network.doh

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Settings shows the DoH cache the resolver is actually using; these tests pin that the
 * snapshot comes from the live map (and that clear really empties it).
 */
class DohCacheSnapshotTest {

    @Test
    fun aResolvedAnswerAppearsInTheSnapshot() = runTest {
        val engine = MockEngine {
            respond(
                """{"Status":0,"Answer":[{"name":"linux.do","type":1,"TTL":120,"data":"104.21.1.1"}]}""",
                headers = headersOf(HttpHeaders.ContentType, "application/dns-json"),
            )
        }
        val resolver = JsonDohResolver(
            httpClient = ai.saniou.thread.network.SaniouHttpClient(engine),
            providers = listOf(DohProvider.Cloudflare),
            now = { 1_000 },
        )

        resolver.resolve("linux.do").getOrThrow()
        val entries = resolver.cacheEntries()

        assertEquals(1, entries.size)
        assertEquals("linux.do", entries.single().hostname)
        assertEquals("A", entries.single().recordType)
        assertEquals(listOf("104.21.1.1"), entries.single().addresses)
        assertTrue(entries.single().remainingTtlMillis > 0)
    }

    @Test
    fun anExpiredEntryIsNotReported() = runTest {
        var now = 0L
        val engine = MockEngine {
            respond(
                """{"Status":0,"Answer":[{"name":"linux.do","type":1,"TTL":1,"data":"104.21.1.1"}]}""",
                headers = headersOf(HttpHeaders.ContentType, "application/dns-json"),
            )
        }
        val resolver = JsonDohResolver(
            httpClient = ai.saniou.thread.network.SaniouHttpClient(engine),
            providers = listOf(DohProvider.Cloudflare),
            now = { now },
        )

        resolver.resolve("linux.do").getOrThrow()
        now = 5_000

        assertTrue(resolver.cacheEntries().isEmpty())
    }

    @Test
    fun clearEmptiesTheLiveCache() = runTest {
        val engine = MockEngine {
            respond(
                """{"Status":0,"Answer":[{"name":"linux.do","type":1,"TTL":600,"data":"104.21.1.1"}]}""",
                headers = headersOf(HttpHeaders.ContentType, "application/dns-json"),
            )
        }
        val resolver = JsonDohResolver(
            httpClient = ai.saniou.thread.network.SaniouHttpClient(engine),
            providers = listOf(DohProvider.Cloudflare),
        )

        resolver.resolve("linux.do").getOrThrow()
        resolver.clearCache()

        assertTrue(resolver.cacheEntries().isEmpty())
    }
}
