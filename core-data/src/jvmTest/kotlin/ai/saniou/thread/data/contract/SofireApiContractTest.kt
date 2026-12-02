package ai.saniou.thread.data.contract

import ai.saniou.thread.data.source.tieba.remote.createSofireApi
import io.ktor.http.HttpMethod
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull

/**
 * Contract test for [ai.saniou.thread.data.source.tieba.remote.SofireApi]: an `@Url` POST with
 * a `skey` query, a raw string body and caller-supplied headers.
 */
class SofireApiContractTest {

    @Test
    fun postSendsUrlQueryRawBodyAndHeaderMap() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/api/sofire/sign",
                status = 200,
                body = """{"data":"signed-payload","request_id":7,"skey":"fixture-skey"}""",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createSofireApi()

            val response = api.post(
                url = "https://sofire.example/api/sofire/sign",
                skey = "fixture-skey",
                body = """{"query":"fixture"}""",
                headers = mapOf("X-Sofire-Sign" to "fixture-sign", "X-Client" to "thread"),
            )
            assertEquals("signed-payload", response.data)
            assertEquals(7L, response.requestId)
            assertEquals("fixture-skey", response.skey)

            val recorded = contract.harness.requests.single()
            assertEquals("POST", recorded.method)
            assertEquals("/api/sofire/sign", recorded.path)
            assertEquals("fixture-skey", parseQueryString(recorded.query)["skey"])
            assertEquals("fixture-sign", recorded.header("x-sofire-sign"))
            assertEquals("thread", recorded.header("x-client"))
            assertEquals("""{"query":"fixture"}""", recorded.bodyText)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun serverErrorWithNonJsonBodySurfacesDecodingFailure() = runTest {
        ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Post,
                path = "/api/sofire/sign",
                status = 503,
                body = "service unavailable",
            ),
        ).use { contract ->
            val api = contract.ktorfit.createSofireApi()

            val failure = assertFails {
                api.post(
                    url = "https://sofire.example/api/sofire/sign",
                    skey = "fixture-skey",
                    body = "{}",
                    headers = emptyMap(),
                )
            }
            assertNotNull(failure.message)

            contract.harness.assertExhausted()
        }
    }
}
