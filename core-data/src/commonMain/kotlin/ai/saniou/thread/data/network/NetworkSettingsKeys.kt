package ai.saniou.thread.data.network

/**
 * Canonical storage keys for the Network settings slice.
 *
 * They live in the data layer because two independent consumers read them: the Settings
 * adapter (writes the user's choice) and [SettingsNetworkPolicyStore] (turns the persisted
 * values into the engine policy). Keeping one constant set prevents the two from drifting.
 */
object NetworkSettingsKeys {
    const val PROVIDER: String = "network_doh_provider"
    const val CUSTOM_URL: String = "network_doh_custom_url"
    const val IMAGE_CDN: String = "network_image_cdn"
    const val IMAGE_CDN_BASE: String = "network_image_cdn_base"
    const val PROXY_TYPE: String = "network_proxy_type"
    const val PROXY_HOST: String = "network_proxy_host"
    const val PROXY_PORT: String = "network_proxy_port"
    const val PROXY_USERNAME: String = "network_proxy_username"
    const val PROXY_PASSWORD: String = "network_proxy_password"

    /** Whole-call and handshake budgets, milliseconds. See `NetworkTimeouts`. */
    const val TIMEOUT_CONNECT: String = "network_timeout_connect_ms"
    const val TIMEOUT_REQUEST: String = "network_timeout_request_ms"

    /**
     * Per-source request-timeout override, milliseconds. One key per built-in source so a
     * single source can be made patient without slowing every other page down.
     */
    const val SOURCE_TIMEOUT_PREFIX: String = "network_timeout_source_"

    /** Per-host admission control, read by `RequestScheduler`. */
    const val RATE_CONCURRENCY: String = "network_rate_limit_concurrency"
    const val RATE_WINDOW_REQUESTS: String = "network_rate_limit_window_requests"

    /**
     * Measured edge ordering (`network.edgeSelect`). Off by default: a resolver answer is
     * used in its own order until the user asks for a measurement.
     */
    const val EDGE_SELECT: String = "network_edge_select"

    /** Pause measured ordering while a VPN/TUN adapter is up (`network.vpnGuard`). */
    const val VPN_GUARD: String = "network_vpn_guard"

    /**
     * Image-mirror consent, per source family. `CONSENT` absent means "never asked", which
     * the Settings section must distinguish from an explicit decline.
     */
    const val CDN_MIRROR_CONSENT: String = "network_cdn_mirror_consent"
    const val CDN_MIRROR_ASKED: String = "network_cdn_mirror_asked"

    /** User-chosen NMB image host (empty = automatic). Must be an absolute https origin. */
    const val CDN_NMB_BASE: String = "network_cdn_nmb_base"

    /**
     * Host used for NMB **reference/content HTML** fetches (`/Home/Forum/ref`).
     *
     * Independent from the image CDN and the JSON API host: the reference page is an HTML
     * route that only some mirrors serve, so pinning it must not move the API or images.
     * Blank means the current default host ([NMB_REF_DEFAULT_HOST]).
     */
    const val CDN_NMB_REF: String = "network_cdn_nmb_ref"
}
