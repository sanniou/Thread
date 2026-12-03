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
}
