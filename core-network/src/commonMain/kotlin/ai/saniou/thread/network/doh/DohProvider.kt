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
        const val DNS_PUB_ENDPOINT = "https://dns.pub/dns-query"
        const val ALIDNS_ENDPOINT = "https://dns.alidns.com/dns-query"
        const val QUAD9_ENDPOINT = "https://dns.quad9.net/dns-query"
        const val CANADIAN_SHIELD_ENDPOINT = "https://private.canadianshield.cira.ca/dns-query"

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

        /**
         * Tencent's public resolver on its own host (DNSPod above is the same operator's
         * `doh.pub`). Bootstrap IPs are the operator's documented anycast addresses.
         */
        val DnsPub = DohProvider(
            name = "腾讯 DNS",
            endpoint = DNS_PUB_ENDPOINT,
            bootstrapIps = listOf("119.29.29.29", "119.28.28.28"),
        )

        val AliDns = DohProvider(
            name = "阿里 DNS",
            endpoint = ALIDNS_ENDPOINT,
            bootstrapIps = listOf(
                "223.5.5.5",
                "223.6.6.6",
                "2400:3200::1",
                "2400:3200:baba::1",
            ),
        )

        val Quad9 = DohProvider(
            name = "Quad9",
            endpoint = QUAD9_ENDPOINT,
            bootstrapIps = listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe", "2620:fe::9"),
        )

        /** CIRA's Canadian Shield; its documentation publishes no bootstrap IP list. */
        val CanadianShield = DohProvider(
            name = "Canadian Shield",
            endpoint = CANADIAN_SHIELD_ENDPOINT,
        )

        /**
         * Ordered default fallback chain used by [JsonDohResolver].
         *
         * The reference client (CFluxDo `network_settings_service.dart`) ships seven presets:
         * DNSPod, 腾讯 DNS, Cloudflare, Canadian Shield, 阿里 DNS, Quad9 and Google. This list
         * is that set plus AdGuard, which Thread already offered; the order is the reference
         * order so a failover walks the same providers a CFluxDo user would.
         */
        val defaults: List<DohProvider> = listOf(
            Cloudflare,
            Google,
            DnsPod,
            DnsPub,
            AliDns,
            Quad9,
            CanadianShield,
            AdGuard,
        )
    }
}
