package ai.saniou.thread.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.js.Js

actual val HttpEngineFactory: HttpClientEngineFactory<*> = Js

/**
 * The browser owns DNS and proxying for `fetch`, so neither can be configured from Ktor.
 * [networkEngineCapabilities] reports this instead of pretending.
 */
actual fun createSaniouHttpEngine(policy: NetworkPolicyProvider): HttpClientEngine =
    Js.create()

actual val networkEngineCapabilities: NetworkEngineCapabilities = NetworkEngineCapabilities(
    engineName = "Browser fetch",
    dohDns = false,
    proxy = false,
    ech = false,
)
