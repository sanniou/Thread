package ai.saniou.thread.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory

/** Plain platform engine: exactly what the target used before any network policy existed. */
expect val HttpEngineFactory: HttpClientEngineFactory<*>

/**
 * An engine instance that honours [policy] for name resolution and proxying.
 *
 * JVM/Android (OkHttp) install a DoH-backed `Dns` and a dynamic `ProxySelector`; iOS (Darwin)
 * and JS (browser) cannot configure either from Ktor, so they return their default engine and
 * [networkEngineCapabilities] reports that honestly.
 */
expect fun createSaniouHttpEngine(policy: NetworkPolicyProvider): HttpClientEngine

/**
 * Policy-free engine for probe clients (DoH resolution, proxy tests) that must not consult
 * the settings they are testing. Transport guards are installed by the client, and redirect
 * following stays disabled so a probe reports the first real status.
 */
expect fun createSaniouHttpEngineWithoutPolicy(): HttpClientEngine
