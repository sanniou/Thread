package ai.saniou.thread.network.doh

import io.ktor.http.Url

/**
 * A DNS-over-HTTPS (RFC 8484 JSON) provider.
 *
 * [endpoint] is the absolute HTTPS URL that answers `GET <endpoint>?name=<host>&type=<A|AAAA|HTTPS>`
 * with `Accept: application/dns-json`.
 *
 * [bootstrapIps] are literal IP addresses for the endpoint host, used by the CFluxDo reference
 * implementation to reach the resolver before DNS is available. They are metadata only: this
 * foundation does not open sockets to them (Ktor resolves the endpoint host through the platform
 * resolver). The constraint that follows from that is documented on [JsonDohResolver]: a provider
 * cannot be the one that resolves its own endpoint hostname, because that lookup needs the very
 * answer being requested. Callers bootstrapping a provider host must therefore either use a
 * different provider or system DNS.
 */
data class DohProvider(
    val name: String,
    val endpoint: String,
    val bootstrapIps: List<String> = emptyList(),
) {
    init {
        require(name.isNotBlank()) { "DoH provider name must not be blank" }
        val url = runCatching { Url(endpoint) }.getOrNull()
            ?: throw IllegalArgumentException("DoH endpoint is not a valid URL: $endpoint")
        require(url.protocol.name == "https") { "DoH endpoint must use https: $endpoint" }
        require(url.host.isNotBlank()) { "DoH endpoint must have a host: $endpoint" }
        require(url.parameters.isEmpty()) { "DoH endpoint must not carry a query string: $endpoint" }
        bootstrapIps.forEach { ip ->
            require(ip.isNotBlank() && !ip.contains("://") && !ip.contains('/') && !ip.contains(' ')) {
                "Bootstrap entry must be a literal IP address: $ip"
            }
        }
    }

    /** Hostname of [endpoint]; a resolver must not use this provider to resolve it. */
    val endpointHostname: String
        get() = Url(endpoint).host.lowercase()

    companion object {
        const val CLOUDFLARE_ENDPOINT = "https://cloudflare-dns.com/dns-query"
        const val GOOGLE_ENDPOINT = "https://dns.google/resolve"
        const val DNSPOD_ENDPOINT = "https://doh.pub/dns-query"
        const val ADGUARD_ENDPOINT = "https://dns.adguard-dns.com/dns-query"

        val Cloudflare = DohProvider(
            name = "Cloudflare",
            endpoint = CLOUDFLARE_ENDPOINT,
            bootstrapIps = listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001"),
        )

        val Google = DohProvider(
            name = "Google",
            endpoint = GOOGLE_ENDPOINT,
            bootstrapIps = listOf("8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844"),
        )

        val DnsPod = DohProvider(
            name = "DNSPod",
            endpoint = DNSPOD_ENDPOINT,
            bootstrapIps = listOf("1.12.12.12", "120.53.53.53"),
        )

        val AdGuard = DohProvider(
            name = "AdGuard",
            endpoint = ADGUARD_ENDPOINT,
        )

        /** Ordered default fallback chain used by [JsonDohResolver]. */
        val defaults: List<DohProvider> = listOf(Cloudflare, Google, DnsPod, AdGuard)
    }
}
