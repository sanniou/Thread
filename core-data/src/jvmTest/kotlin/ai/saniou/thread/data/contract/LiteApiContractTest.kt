package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.remote.createLiteApiInterface
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Contract tests for [ai.saniou.thread.data.source.tieba.remote.LiteApiInterface].
 *
 * `wallpapers()` targets an absolute GitHub Pages URL; `streamUrl()` is a `@Streaming @Url`
 * endpoint that hands back an unexecuted [io.ktor.client.statement.HttpStatement].
 */
class LiteApiContractTest {

    @Test
    fun wallpapersFetchesAbsoluteJsonUrlAndDecodesStringList() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/TiebaLite/wallpapers.json",
                status = 200,
                body = """["https://img.example/one.jpg","https://img.example/two.jpg"]""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createLiteApiInterface()

            val wallpapers = api.wallpapers()
            assertEquals(
                listOf("https://img.example/one.jpg", "https://img.example/two.jpg"),
                wallpapers,
            )

            val recorded = contract.harness.requests.single()
            assertEquals("GET", recorded.method)
            assertEquals("/TiebaLite/wallpapers.json", recorded.path)
            assertEquals("", recorded.query)
            // The URL carries no credentials and the interface adds no auth marker.
            assertNull(recorded.header("authorization"))

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun streamUrlUsesAbsoluteUrlAndReturnsUnexecutedStatement() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/cdn/wallpaper.bin",
                status = 200,
                body = "binary-fixture",
                contentType = ContentType.Text.Plain,
            ),
        ).use { contract ->
            val api = contract.ktorfit.createLiteApiInterface()

            val statement = api.streamUrl("https://cdn.example/cdn/wallpaper.bin")
            // Nothing is sent until the caller executes the statement.
            assertEquals(0, contract.harness.requests.size)

            val content = statement.execute { it.bodyAsText() }
            assertEquals("binary-fixture", content)

            val recorded = contract.harness.requests.single()
            assertEquals("GET", recorded.method)
            assertEquals("/cdn/wallpaper.bin", recorded.path)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun serverErrorWithNonJsonBodySurfacesDecodingFailure() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/TiebaLite/wallpapers.json",
                status = 500,
                body = "<html>upstream unavailable</html>",
                contentType = ContentType.Text.Html,
            ),
        ).use { contract ->
            val api = contract.ktorfit.createLiteApiInterface()

            val failure = assertFails { api.wallpapers() }
            assertNotNull(failure.message)

            contract.harness.assertExhausted()
        }
    }
}
