package ai.saniou.thread.network

/**
 * What the engine actually wired on this target can do.
 *
 * Verified against the versions in `gradle/libs.versions.toml`:
 * - Ktor 3.6.2 / OkHttp 4.12.0 expose no ECH (Encrypted Client Hello) API: OkHttp's
 *   `ConnectionSpec` only carries TLS versions and cipher suites, and Ktor's TLS
 *   config has no ECH hook. [ech] is therefore `false` on every target and Settings
 *   says so instead of offering a switch that would do nothing.
 * - `io.ktor.client.engine.okhttp.OkHttpConfig` exposes `dns` (an `okhttp3.Dns`) and
 *   `proxy`/`proxySelector`, so JVM and Android can apply DoH and a proxy.
 * - Darwin (`NSURLSession`) and the browser `fetch` engine own name resolution and
 *   proxying; neither exposes a hook, so [dohDns] and [proxy] are `false` there.
 *
 * [engineName] is the concrete engine class shown in diagnostics, not a marketing name.
 */
data class NetworkEngineCapabilities(
    val engineName: String,
    val dohDns: Boolean,
    val proxy: Boolean,
    val ech: Boolean,
    /** The engine exposes a resolved address list Thread can reorder (`Dns.lookup`). */
    val edgeSelection: Boolean = false,
    /** The host's network adapters can be enumerated for the VPN guard. */
    val vpnDetection: Boolean = false,
)

/** Platform answer Settings renders; never inferred from the settings values. */
expect val networkEngineCapabilities: NetworkEngineCapabilities
