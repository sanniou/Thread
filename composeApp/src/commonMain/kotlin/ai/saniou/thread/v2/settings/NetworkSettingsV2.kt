package ai.saniou.thread.v2.settings

import ai.saniou.thread.data.network.NetworkSettingsKeys
import ai.saniou.thread.network.doh.DohHealthSnapshot
import ai.saniou.thread.network.doh.DohProvider
import androidx.compose.runtime.Immutable

/**
 * DoH providers Settings -> 网络 offers.
 *
 * [storageKey] is the persisted value of `network_doh_provider`; it is stable and
 * deliberately independent of the enum name so renaming the enum cannot orphan a
 * stored preference. An unknown or missing key resolves to [Off] — Settings never
 * pretends a resolver is configured when the stored value is not one we know.
 */
enum class NetworkDohProviderV2(val storageKey: String, val label: String) {
    Off("off", "关闭"),
    Cloudflare("cloudflare", "Cloudflare"),
    Google("google", "Google"),
    DnsPod("dnspod", "DNSPod"),
    DnsPub("dnspub", "腾讯 DNS"),
    AliDns("alidns", "阿里 DNS"),
    Quad9("quad9", "Quad9"),
    CanadianShield("canadianshield", "Canadian Shield"),
    AdGuard("adguard", "AdGuard"),
    Custom("custom", "自定义"),
    ;

    val isDohEnabled: Boolean
        get() = this != Off

    companion object {
        /** Order the Settings control presents; Off first because it is the default. */
        val options: List<NetworkDohProviderV2> = entries.toList()

        fun fromStorageKey(key: String?): NetworkDohProviderV2 {
            val normalized = key?.trim()?.lowercase()
            return entries.firstOrNull { it.storageKey == normalized } ?: Off
        }
    }
}

/**
 * Proxy kinds the HTTP layer can apply.
 *
 * [storageKey] is the persisted `network_proxy_type`. Only HTTP and SOCKS are offered:
 * those are the two proxy kinds OkHttp (JVM/Android) accepts. Darwin and JS engines
 * ignore the setting, which the capabilities note states instead of pretending.
 */
enum class NetworkProxyTypeV2(val storageKey: String, val label: String) {
    Off("off", "关闭"),
    Http("http", "HTTP"),
    Socks("socks", "SOCKS5"),
    ;

    val isEnabled: Boolean
        get() = this != Off

    companion object {
        val options: List<NetworkProxyTypeV2> = entries.toList()

        fun fromStorageKey(key: String?): NetworkProxyTypeV2 {
            val normalized = key?.trim()?.lowercase()
            return entries.firstOrNull { it.storageKey == normalized } ?: Off
        }
    }
}

/**
 * Persisted key names; aliased to the data-layer constants so the Settings page and
 * `SettingsNetworkPolicyStore` can never drift onto different strings.
 */
object NetworkSettingsKeysV2 {
    const val PROVIDER: String = NetworkSettingsKeys.PROVIDER
    const val CUSTOM_URL: String = NetworkSettingsKeys.CUSTOM_URL
    const val IMAGE_CDN: String = NetworkSettingsKeys.IMAGE_CDN
    const val IMAGE_CDN_BASE: String = NetworkSettingsKeys.IMAGE_CDN_BASE
    const val PROXY_TYPE: String = NetworkSettingsKeys.PROXY_TYPE
    const val PROXY_HOST: String = NetworkSettingsKeys.PROXY_HOST
    const val PROXY_PORT: String = NetworkSettingsKeys.PROXY_PORT
    const val PROXY_USERNAME: String = NetworkSettingsKeys.PROXY_USERNAME
    const val PROXY_PASSWORD: String = NetworkSettingsKeys.PROXY_PASSWORD
    const val TIMEOUT_CONNECT: String = NetworkSettingsKeys.TIMEOUT_CONNECT
    const val TIMEOUT_REQUEST: String = NetworkSettingsKeys.TIMEOUT_REQUEST
    const val SOURCE_TIMEOUT_PREFIX: String = NetworkSettingsKeys.SOURCE_TIMEOUT_PREFIX
    const val RATE_CONCURRENCY: String = NetworkSettingsKeys.RATE_CONCURRENCY
    const val RATE_WINDOW_REQUESTS: String = NetworkSettingsKeys.RATE_WINDOW_REQUESTS
    const val EDGE_SELECT: String = NetworkSettingsKeys.EDGE_SELECT
    const val VPN_GUARD: String = NetworkSettingsKeys.VPN_GUARD
}

/**
 * Sources whose request timeout can be overridden independently in Settings.
 *
 * These are the three built-in clients that own a `sourceId` (see `Di`); the reader and the
 * media downloader share the global budget, so offering them a row would be a lie.
 */
val SOURCE_TIMEOUT_IDS_V2: List<Pair<String, String>> = listOf(
    "nmb" to "NMB",
    "tieba" to "贴吧",
    "discourse" to "Discourse",
)

/** Timeout presets offered by the two steppers. Values are milliseconds. */
val CONNECT_TIMEOUT_OPTIONS_MS_V2: List<Long> = listOf(10_000, 15_000, 30_000)
val REQUEST_TIMEOUT_OPTIONS_MS_V2: List<Long> = listOf(30_000, 60_000, 120_000, 300_000)

/** 0 means "follow the global request budget". */
val SOURCE_TIMEOUT_OPTIONS_MS_V2: List<Long> = listOf(0L, 60_000, 120_000, 300_000)

/** Requests per 10s window; 0 disables the window (the default). */
val RATE_WINDOW_OPTIONS_V2: List<Int> = listOf(0, 30, 60, 120)

/** In-flight requests per host. */
val RATE_CONCURRENCY_OPTIONS_V2: List<Int> = listOf(1, 2, 4, 8)

/**
 * Host the built-in "测试解析" action resolves.
 *
 * `linux.do` is the forum this app is built around, so the address is stable and
 * meaningful; the record type is A. The host is a constant, not user input, so the
 * diagnostic cannot be repurposed into an arbitrary DNS lookup tool.
 */
const val DOH_TEST_HOSTNAME: String = "linux.do"

/**
 * URL checks for the two free-text network settings.
 *
 * They are pre-checks with human-readable Chinese messages; the production
 * adapter still builds a real `DohProvider` (which validates independently) before
 * touching the network, so a value that slips through here fails loudly instead of
 * being saved as if it worked. Rules mirror what `DohProvider` requires: absolute
 * https, a host, no query string. A `#` fragment is rejected too because it would
 * be dropped silently by the resolver.
 */
object NetworkValidationV2 {

    fun validateDohEndpoint(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return "请输入自定义 DoH 地址"
        return absoluteHttpsError(value, "地址必须以 https:// 开头")
    }

    /**
     * A per-source image host: absolute https origin only, no path, no query.
     *
     * The NMB loader appends `/thumb/...` or `/image/...`, so a path in the base would be
     * silently replaced; rejecting it here is the difference between a saved value and a
     * working one. Blank is valid and means "automatic".
     */
    fun validateCdnHostBase(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        val error = absoluteHttpsError(value, "地址必须以 https:// 开头")
        if (error != null) return error
        val rest = value.substring("https://".length)
        if (rest.contains('/')) return "只填主机名，不要带路径"
        return null
    }

    /** Blank is valid: an empty CDN base means "do not rewrite image URLs". */
    fun validateCdnBase(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        return absoluteHttpsError(value, "地址必须以 https:// 开头")
    }

    /**
     * Host is a bare hostname or IP: the engine builds the socket address, so a
     * scheme, path or port embedded in the text would be silently ignored.
     */
    fun validateProxyHost(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return "请输入代理主机"
        if (value.any { it.isWhitespace() }) return "代理主机不能包含空格"
        if (value.contains("://")) return "代理主机不要带协议前缀"
        if (value.contains('/')) return "代理主机不要带路径"
        if (value.count { it == ':' } > 1) return "代理主机不要带端口"
        return null
    }

    /** Port must be a whole number in 1..65535; blank is reported as missing. */
    fun validateProxyPort(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return "请输入代理端口"
        val port = value.toIntOrNull() ?: return "端口必须是数字"
        if (port !in 1..65_535) return "端口需在 1–65535 之间"
        return null
    }

    private fun absoluteHttpsError(value: String, missingScheme: String): String? {
        if (!value.startsWith("https://", ignoreCase = true)) return missingScheme
        if (value.any { it.isWhitespace() }) return "地址不能包含空格"
        val rest = value.substring("https://".length)
        if (rest.isEmpty()) return "地址缺少主机名"
        if (rest.contains('?')) return "地址不能带查询参数"
        if (rest.contains('#')) return "地址不能带 # 片段"
        val authority = rest.substringBefore('/')
        if (authority.isEmpty() || authority.startsWith(':') || authority.endsWith(':')) {
            return "地址缺少主机名"
        }
        return null
    }
}

/**
 * The four persisted network values plus the derived endpoint.
 *
 * [dohEndpoint] is the URL the resolver would actually call, or `null` when DoH is
 * off / the custom URL is not usable yet. It is derived, never stored separately, so
 * a persisted provider and a persisted URL cannot disagree.
 */
@Immutable
data class NetworkSettingsV2(
    val provider: NetworkDohProviderV2 = NetworkDohProviderV2.Off,
    val customUrl: String = "",
    val imageCdnEnabled: Boolean = false,
    val imageCdnBase: String = "",
    val proxyType: NetworkProxyTypeV2 = NetworkProxyTypeV2.Off,
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val proxyUsername: String = "",
    val proxyPassword: String = "",
    val timeoutConnectMillis: Long = 15_000,
    val timeoutRequestMillis: Long = 60_000,
    /** Source id -> request budget in ms; `0` (or absent) means "follow the global value". */
    val sourceTimeoutMillis: Map<String, Long> = emptyMap(),
    val rateConcurrency: Int = 4,
    val rateWindowRequests: Int = 0,
    /** Measured edge ordering (`network.edgeSelect`); off by default. */
    val edgeSelectionEnabled: Boolean = false,
    /** Pause measured ordering while a VPN/TUN adapter is up (`network.vpnGuard`). */
    val vpnGuardEnabled: Boolean = false,
) {
    val customUrlError: String?
        get() = if (provider == NetworkDohProviderV2.Custom) {
            NetworkValidationV2.validateDohEndpoint(customUrl)
        } else {
            null
        }

    val cdnBaseError: String?
        get() = NetworkValidationV2.validateCdnBase(imageCdnBase)

    /** `null` when the proxy is off or the persisted values are usable. */
    val proxyError: String?
        get() = if (!proxyType.isEnabled) {
            null
        } else {
            NetworkValidationV2.validateProxyHost(proxyHost)
                ?: NetworkValidationV2.validateProxyPort(proxyPort.toString())
        }

    val dohEndpoint: String?
        get() = when (provider) {
            NetworkDohProviderV2.Off -> null
            NetworkDohProviderV2.Cloudflare -> DohProvider.CLOUDFLARE_ENDPOINT
            NetworkDohProviderV2.Google -> DohProvider.GOOGLE_ENDPOINT
            NetworkDohProviderV2.DnsPod -> DohProvider.DNSPOD_ENDPOINT
            NetworkDohProviderV2.DnsPub -> DohProvider.DNS_PUB_ENDPOINT
            NetworkDohProviderV2.AliDns -> DohProvider.ALIDNS_ENDPOINT
            NetworkDohProviderV2.Quad9 -> DohProvider.QUAD9_ENDPOINT
            NetworkDohProviderV2.CanadianShield -> DohProvider.CANADIAN_SHIELD_ENDPOINT
            NetworkDohProviderV2.AdGuard -> DohProvider.ADGUARD_ENDPOINT
            NetworkDohProviderV2.Custom ->
                customUrl.trim().takeIf { NetworkValidationV2.validateDohEndpoint(it) == null }
        }

    companion object {
        val Default: NetworkSettingsV2 = NetworkSettingsV2()
    }
}

/** One real DoH answer, already measured; produced by the port, never invented by the UI. */
@Immutable
data class DohTestResult(
    /** Provider name reported by the resolver that answered. */
    val providerLabel: String,
    val hostname: String,
    /** Address literals only (`A` records); CNAME/HTTPS chain records are filtered out. */
    val addresses: List<String>,
    val latencyMillis: Long,
)

/** Outcome of the real "测试代理" request; produced by the port, never invented by the UI. */
@Immutable
data class ProxyTestResultV2(
    val success: Boolean,
    val statusCode: Int?,
    val latencyMillis: Long,
    val detail: String,
)

sealed interface ProxyTestPhaseV2 {
    data object Idle : ProxyTestPhaseV2
    data object Running : ProxyTestPhaseV2
    data class Success(val result: ProxyTestResultV2) : ProxyTestPhaseV2
    data class Failure(val message: String) : ProxyTestPhaseV2
}

/** Diagnostic lifecycle for "测试解析"; one phase per section, not one per provider. */
sealed interface DohTestPhaseV2 {
    data object Idle : DohTestPhaseV2
    data object Running : DohTestPhaseV2
    data class Success(val result: DohTestResult) : DohTestPhaseV2
    data class Failure(val message: String) : DohTestPhaseV2
}

/**
 * Network slice of [SettingsStateV2].
 *
 * [settings] is the persisted truth; [customUrlDraft]/[cdnBaseDraft] are the text
 * being typed. Discrete controls (provider, CDN toggle) save immediately and roll
 * back on failure like the appearance rows; free-text controls need an explicit
 * commit so a half-typed URL is never written to the repository. [dirty] is exactly
 * "a draft differs from the persisted value" and drives the save buttons.
 */
@Immutable
data class NetworkStateV2(
    val settings: NetworkSettingsV2 = NetworkSettingsV2(),
    val lastSaved: NetworkSettingsV2 = NetworkSettingsV2(),
    val customUrlDraft: String = "",
    val cdnBaseDraft: String = "",
    val proxyHostDraft: String = "",
    val proxyPortDraft: String = "",
    val proxyUsernameDraft: String = "",
    val proxyPasswordDraft: String = "",
    val revision: Long = 0L,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val loadError: String? = null,
    val testPhase: DohTestPhaseV2 = DohTestPhaseV2.Idle,
    val testToken: Long = 0L,
    val proxyTestPhase: ProxyTestPhaseV2 = ProxyTestPhaseV2.Idle,
    val proxyTestToken: Long = 0L,
    val feedback: SettingsFeedbackV2? = null,
    /** Real engine lookups recorded by the shared resolver; `null` until one happens. */
    val engineHealth: DohHealthSnapshot? = null,
) {
    val provider: NetworkDohProviderV2
        get() = settings.provider

    /** Live validation of the draft, so the error follows the typed text. */
    val customUrlError: String?
        get() = if (provider == NetworkDohProviderV2.Custom) {
            NetworkValidationV2.validateDohEndpoint(customUrlDraft)
        } else {
            null
        }

    val cdnBaseError: String?
        get() = NetworkValidationV2.validateCdnBase(cdnBaseDraft)

    val customUrlDirty: Boolean
        get() = customUrlDraft.trim() != settings.customUrl

    val cdnBaseDirty: Boolean
        get() = cdnBaseDraft.trim() != settings.imageCdnBase

    val proxyHostError: String?
        get() = if (settings.proxyType.isEnabled) {
            NetworkValidationV2.validateProxyHost(proxyHostDraft)
        } else {
            null
        }

    val proxyPortError: String?
        get() = if (settings.proxyType.isEnabled) {
            NetworkValidationV2.validateProxyPort(proxyPortDraft)
        } else {
            null
        }

    val proxyHostDirty: Boolean
        get() = proxyHostDraft.trim() != settings.proxyHost

    val proxyPortDirty: Boolean
        get() = proxyPortDraft.trim().toIntOrNull() != settings.proxyPort ||
            (proxyPortDraft.trim().toIntOrNull() == null && proxyPortDraft.isNotBlank())

    val proxyCredentialsDirty: Boolean
        get() = proxyUsernameDraft.trim() != settings.proxyUsername ||
            proxyPasswordDraft != settings.proxyPassword

    val proxyDirty: Boolean
        get() = settings.proxyType.isEnabled &&
            (proxyHostDirty || proxyPortDirty || proxyCredentialsDirty)

    val dirty: Boolean
        get() = customUrlDirty || cdnBaseDirty || proxyDirty

    val canSaveCustomUrl: Boolean
        get() = customUrlDirty && customUrlError == null && !saving

    val canSaveCdnBase: Boolean
        get() = cdnBaseDirty && cdnBaseError == null && !saving

    val canSaveProxy: Boolean
        get() = proxyDirty && proxyHostError == null && proxyPortError == null && !saving

    /** The diagnostic needs a resolvable endpoint; a running test cannot be restarted. */
    val canTestDoh: Boolean
        get() = provider.isDohEnabled && customUrlError == null && testPhase != DohTestPhaseV2.Running

    /** Endpoint for the next test: the draft when custom, so testing precedes saving. */
    val testEndpoint: String?
        get() = when (provider) {
            NetworkDohProviderV2.Off -> null
            NetworkDohProviderV2.Custom ->
                customUrlDraft.trim().takeIf { NetworkValidationV2.validateDohEndpoint(it) == null }
            else -> settings.dohEndpoint
        }

    val controlsEnabled: Boolean
        get() = loaded && !saving

    /**
     * The proxy as it would be saved right now, or `null` while the fields are not a usable
     * proxy. The test action uses this so it exercises the typed values, not the stored ones.
     */
    val proxyCandidate: ai.saniou.thread.network.HttpProxyConfig?
        get() {
            if (!settings.proxyType.isEnabled) return null
            if (proxyHostError != null || proxyPortError != null) return null
            return ai.saniou.thread.network.HttpProxyConfig.of(
                type = if (settings.proxyType == NetworkProxyTypeV2.Socks) {
                    ai.saniou.thread.network.HttpProxyType.Socks
                } else {
                    ai.saniou.thread.network.HttpProxyType.Http
                },
                host = proxyHostDraft,
                port = proxyPortDraft.trim().toIntOrNull() ?: 0,
                username = proxyUsernameDraft,
                password = proxyPasswordDraft,
            )
        }

    val canTestProxy: Boolean
        get() = loaded && proxyCandidate != null && proxyTestPhase != ProxyTestPhaseV2.Running
}
