package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.network.SettingsNetworkPolicyStore
import ai.saniou.thread.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `network.edgeSelect` / `network.vpnGuard` observation port. These read the same objects
 * the engine reads (`SettingsNetworkPolicyStore`), so an empty list means "nothing measured
 * yet", never "the wiring is fake".
 */
class DomainNetworkEdgeDiagnosticsV2Test {

    @Test
    fun edgeOrdersAndVpnComeFromTheLivePolicyStore() = runTest {
        val store = SettingsNetworkPolicyStore(
            settingsRepository = EmptySettingsRepository(),
            scope = CoroutineScope(coroutineContext + SupervisorJob()),
        )
        val adapter = DomainNetworkDiagnosticsV2(
            policyStore = store,
            operationsRepository = null,
            productActionExecutor = null,
        )

        val orders = adapter.edgeOrders().getOrThrow()
        adapter.clearEdgeOrders().getOrThrow()
        val vpn = adapter.refreshVpnGuard().getOrThrow()

        assertTrue(orders.isEmpty(), "a fresh selector has measured nothing")
        assertTrue(vpn.supported, "the JVM detector must report itself as supported")
        assertTrue(vpn.checkedAtMillis != null, "a scan must be stamped")
        store.close()
    }

    @Test
    fun aGraphWithoutAPolicyStoreFailsTheScanInsteadOfClaimingOne() = runTest {
        val adapter = DomainNetworkDiagnosticsV2(
            policyStore = null,
            operationsRepository = null,
            productActionExecutor = null,
        )

        assertTrue(adapter.refreshVpnGuard().isFailure)
        assertTrue(adapter.edgeOrders().getOrThrow().isEmpty())
        adapter.clearEdgeOrders().getOrThrow()
        assertNull(adapter.observeVpnGuard().firstOrNull())
    }
}

/** Minimal settings store: no keys, no emissions; enough for the policy store to construct. */
private class EmptySettingsRepository : SettingsRepository {
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) = Unit

    override suspend fun <T : Any> getValue(key: String, type: KType): T? = null

    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> = flowOf(null)
}
