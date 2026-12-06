package ai.saniou.thread.data.consent

import ai.saniou.thread.domain.model.consent.ConsentServiceIds
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.network.ConsentRefusedException
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.ThirdPartyConsentGate
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Consent, enforced where it actually matters: the transport.
 *
 * A test that only checks the settings toggle cannot catch the defect this exists for — a page
 * that reads the flag but a background refresh that does not. These tests drive the real
 * `SaniouHttpClient` against a MockEngine, so the assertion is "the request never reached the
 * engine", not "a boolean is false".
 */
class ConsentTransportGateTest {

    @Test
    fun anUnconsentedHostIsRefusedBeforeTheEngineSeesIt() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls += 1
            respond("{}", HttpStatusCode.OK, headersOf())
        }
        val gate = fixedGate(ConsentState())
        val client = SaniouHttpClient(
            engine = engine,
            transport = ai.saniou.thread.network.SaniouTransportOptions(consentGate = gate),
        )

        val failure = assertFailsWith<ConsentRefusedException> {
            client.get("https://api.github.com/repos/sanniou/Thread/releases/latest")
        }

        assertEquals(0, calls)
        assertEquals("api.github.com", failure.host)
        // The message names the service and where to allow it, so a caller that just prints
        // `message` still tells the user what to do.
        assertEquals(true, failure.message.contains("GitHub 更新检查"))
    }

    @Test
    fun aConsentedHostReachesTheEngine() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls += 1
            respond("{}", HttpStatusCode.OK, headersOf())
        }
        val gate = fixedGate(ConsentState(consented = setOf(ConsentServiceIds.Update)))
        val client = SaniouHttpClient(
            engine = engine,
            transport = ai.saniou.thread.network.SaniouTransportOptions(consentGate = gate),
        )

        client.get("https://api.github.com/repos/sanniou/Thread/releases/latest")

        assertEquals(1, calls)
    }

    @Test
    fun theSourcesOwnHostIsNeverGated() = runTest {
        // The gate must not become a general-purpose firewall: a Tieba/NMB/Discourse request
        // is the app doing its job, and blocking it would look like a network failure.
        val gate = fixedGate(ConsentState())

        assertNull(gate.refusal("tieba.baidu.com", "tieba"))
        assertNull(gate.refusal("www.nmbxd1.com", "nmb"))
        assertNull(gate.refusal("linux.do", "discourse"))
        assertEquals(ConsentServiceIds.Update, gate.serviceFor("api.github.com"))
        assertEquals(ConsentServiceIds.Update, gate.serviceFor("github.com"))
        // A lookalike must not match: suffix matching is on dot boundaries.
        assertNull(gate.serviceFor("notgithub.com"))
    }

    @Test
    fun aDeclinedDefaultOnServiceStaysOff() {
        val service = ThirdPartyService(
            id = "test-default",
            name = "默认开启",
            summary = "",
            enabledByDefault = true,
        )
        val declined = ConsentState(asked = setOf(service.id), consented = emptySet())
        assertEquals(false, declined.allows(service))
        // Never asked: the default applies.
        assertEquals(true, ConsentState().allows(service))
    }

    @Test
    fun answeringNewServicesDoesNotReConsentOldOnes() {
        val old = ThirdPartyService(id = "old", name = "Old", summary = "")
        val added = ThirdPartyService(id = "new", name = "New", summary = "")
        val before = ConsentState(asked = setOf(old.id), consented = setOf(old.id))

        val after = before.answered(listOf(added), consented = false)

        assertEquals(setOf("old", "new"), after.asked)
        // The explicit decline of the new service must not withdraw the old consent.
        assertEquals(setOf("old"), after.consented)
        assertEquals(false, after.allows(added))
    }

    @Test
    fun everyCatalogIdIsStableAndUnique() {
        val ids = ThreadThirdPartyServices.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        // These strings are persisted; a rename silently asks every user again.
        assertEquals(setOf("update", "doh"), ids.toSet())
        ThreadThirdPartyServices.forEach { service ->
            assertEquals(true, service.name.isNotBlank())
            assertEquals(true, service.summary.isNotBlank())
            // Nothing that carries traffic off-device may be on by default.
            assertEquals(false, service.enabledByDefault)
        }
    }

    private fun fixedGate(state: ConsentState): ConsentTransportGate =
        ConsentTransportGate(
            repository = object : ai.saniou.thread.domain.repository.ConsentRepository {
                override fun observe() = MutableStateFlow(state)
                override suspend fun current() = state
                override suspend fun answer(
                    services: Collection<ThirdPartyService>,
                    consented: Boolean,
                ) = Unit
                override suspend fun allows(serviceId: String) = true
            },
            hosts = ConsentTransportGate.DefaultHosts,
            initial = state,
        )
}
