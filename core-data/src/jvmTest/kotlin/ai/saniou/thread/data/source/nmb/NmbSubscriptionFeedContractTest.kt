package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.contract.CONTRACT_BASE_URL
import ai.saniou.thread.data.contract.ConnectorContractHarness
import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.SaniouResult
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.parseQueryString
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Contract coverage for the cloud subscription read the Library sync uses.
 *
 * `GET feed?uuid=&page=` is the only NMB request the sync adds; the test pins the
 * path, the two query parameters and the empty-page shape, so a change in the
 * endpoint or the parameter names fails here instead of silently syncing nothing.
 */
class NmbSubscriptionFeedContractTest {

    @Test
    fun feedIsAGetWithUuidAndPageAndDecodesAnEmptyList() = runTest {
        val harness = ConnectorContractHarness(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/feed",
                status = HttpStatusCode.OK.value,
                body = "[]",
            ),
        )
        val client = SaniouHttpClient(harness.engine)
        try {
            val api = SaniouKtorfit(CONTRACT_BASE_URL, client).createNmbXdApi()

            val response = api.feed("uuid-42", 1)

            val request = harness.requests.single()
            assertEquals("GET", request.method)
            assertEquals("/feed", request.path)
            val query = parseQueryString(request.query)
            assertEquals("uuid-42", query["uuid"])
            assertEquals("1", query["page"])
            assertTrue(response is SaniouResult.Success, "an empty page is a success")
            assertTrue((response as SaniouResult.Success).data.isEmpty())
            harness.assertExhausted()
        } finally {
            client.close()
        }
    }

    @Test
    fun aServerErrorIsAFailedReadNotAnEmptySubscriptionList() = runTest {
        val harness = ConnectorContractHarness(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/feed",
                status = HttpStatusCode.InternalServerError.value,
                body = "{\"error\":\"boom\"}",
            ),
        )
        val client = SaniouHttpClient(harness.engine)
        try {
            val api = SaniouKtorfit(CONTRACT_BASE_URL, client).createNmbXdApi()

            val result = runCatching { api.feed("uuid-42", 1) }

            // Either the converter reports SaniouResult.Error or the call throws; both
            // are failures. What must not happen is an empty successful page.
            val failed = result.isFailure ||
                (result.getOrNull() is SaniouResult.Error)
            assertTrue(failed, "a 500 must not be read as an empty subscription page")
        } finally {
            client.close()
        }
    }
}
