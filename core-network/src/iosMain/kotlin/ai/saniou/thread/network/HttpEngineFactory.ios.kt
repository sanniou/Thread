package ai.saniou.thread.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.Darwin

actual val HttpEngineFactory: HttpClientEngineFactory<*> = Darwin

/**
 * Ktor's Darwin engine (NSURLSession) exposes no DNS or proxy hook, so the policy is
 * accepted but cannot be applied: name resolution stays with the system resolver and
 * proxying with the OS. [networkEngineCapabilities] reports this instead of pretending.
 */
actual fun createSaniouHttpEngine(policy: NetworkPolicyProvider): HttpClientEngine =
    Darwin.create()

/** Same engine as [createSaniouHttpEngine]; this target has no policy hook to apply. */
actual fun createSaniouHttpEngineWithoutPolicy(): HttpClientEngine = Darwin.create()

actual val networkEngineCapabilities: NetworkEngineCapabilities = NetworkEngineCapabilities(
    engineName = "Darwin (NSURLSession)",
    dohDns = false,
    proxy = false,
    ech = false,
    edgeSelection = false,
    vpnDetection = false,
)
