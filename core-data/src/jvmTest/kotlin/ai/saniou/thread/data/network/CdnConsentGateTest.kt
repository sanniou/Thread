package ai.saniou.thread.data.network

import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.SaniouTransportOptions
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The consent gate is the difference between "the app quietly sends every image to a
 * third-party mirror" and "the user agreed". These tests pin the default, the opt-in and the
 * explicit override, all through the real CdnManager and a recorded API response.
 */
class CdnConsentGateTest {

    @Test
    fun withoutConsentTheOfficialHostAlwaysWins() = runTest {
        withApi { api ->
            val manager = CdnManager(api, CdnPolicyProvider { CdnPolicy.OfficialOnly })

            val ok = manager.initialize()

            assertTrue(ok)
            assertEquals(CdnManager.OFFICIAL_BASE, manager.currentCdnUrl.value)
            // The list is still visible: the user must be able to see what they would opt into.
            assertEquals(2, manager.availableMirrors().size)
        }
    }

    @Test
    fun withConsentTheHighestWeightMirrorIsChosen() = runTest {
        withApi { api ->
            val manager = CdnManager(
                api,
                CdnPolicyProvider { CdnPolicy(mirrorsConsented = true, asked = true) },
            )

            manager.initialize()

            assertEquals("https://best-mirror.test", manager.currentCdnUrl.value)
        }
    }

    @Test
    fun anExplicitPinBeatsTheAutomaticChoice() = runTest {
        withApi { api ->
            val manager = CdnManager(
                api,
                CdnPolicyProvider {
                    CdnPolicy(
                        mirrorsConsented = true,
                        asked = true,
                        nmbOverrideBase = "https://pinned.test",
                    )
                },
            )

            manager.initialize()

            assertEquals("https://pinned.test", manager.currentCdnUrl.value)
        }
    }

    @Test
    fun decliningAfterConsentFallsBackToTheOfficialHost() = runTest {
        withApi { api ->
            var policy = CdnPolicy(mirrorsConsented = true, asked = true)
            val manager = CdnManager(api, CdnPolicyProvider { policy })
            manager.initialize()
            assertEquals("https://best-mirror.test", manager.currentCdnUrl.value)

            policy = CdnPolicy(mirrorsConsented = false, asked = true)
            manager.reloadPolicy()

            assertEquals(CdnManager.OFFICIAL_BASE, manager.currentCdnUrl.value)
        }
    }

    @Test
    fun onlyAbsoluteHttpsHostsCanBeSelected() {
        val manager = CdnManager(
            nmbXdApi = unreachableApi(),
            policyProvider = CdnPolicyProvider { CdnPolicy.OfficialOnly },
        )

        assertFalse(manager.selectBase("http://insecure.test"))
        assertFalse(manager.selectBase("https://with/path"))
        assertFalse(manager.selectBase(""))
        assertTrue(manager.selectBase("https://pinned.test/"))
        assertEquals("https://pinned.test", manager.currentCdnUrl.value)
    }

    @Test
    fun theImageUrlUsesTheSelectedHostAndKeepsThePath() {
        val manager = CdnManager(
            nmbXdApi = unreachableApi(),
            policyProvider = CdnPolicyProvider { CdnPolicy.OfficialOnly },
        )

        assertEquals(
            "https://image.nmb.best/thumb/abc.png",
            manager.buildImageUrl("abc", ".png", isThumb = true),
        )
        manager.selectBase("https://pinned.test")
        assertEquals(
            "https://pinned.test/image/abc.png",
            manager.buildImageUrl("abc", ".png", isThumb = false),
        )
    }

    private suspend fun withApi(block: suspend (ai.saniou.thread.data.source.nmb.remote.NmbXdApi) -> Unit) {
        val engine = MockEngine {
            respond(
                """[{"url":"https://small-mirror.test","rate":0.1},""" +
                    """{"url":"https://best-mirror.test","rate":0.9}]""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val client = SaniouHttpClient(
            engine,
            transport = SaniouTransportOptions(requestLog = null),
        )
        try {
            block(SaniouKtorfit("https://api.nmb.best/api/", client).createNmbXdApi())
        } finally {
            client.close()
        }
    }

    private fun unreachableApi(): ai.saniou.thread.data.source.nmb.remote.NmbXdApi {
        val client = SaniouHttpClient(
            MockEngine { respond("[]") },
            transport = SaniouTransportOptions(requestLog = null),
        )
        return SaniouKtorfit("https://api.nmb.best/api/", client).createNmbXdApi()
    }
}
