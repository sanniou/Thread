package ai.saniou.thread.network.doh

/**
 * Maps the persisted `network_doh_provider` value to the real provider catalog.
 *
 * The storage keys are stable strings, independent of any enum name, so a UI rename
 * cannot orphan a saved preference. `custom` is deliberately absent: its endpoint is
 * the user's URL, so the caller builds [DohProvider] itself.
 *
 * This lives in `core-network` (not the Settings page) because both the settings
 * adapter and the HTTP-engine policy store must agree on the mapping; duplicating it
 * would let the resolver and the diagnostics disagree about what "cloudflare" means.
 */
object DohProviderCatalog {
    const val CUSTOM_KEY: String = "custom"

    private val byKey: Map<String, DohProvider> = mapOf(
        "cloudflare" to DohProvider.Cloudflare,
        "google" to DohProvider.Google,
        "dnspod" to DohProvider.DnsPod,
        "dnspub" to DohProvider.DnsPub,
        "alidns" to DohProvider.AliDns,
        "quad9" to DohProvider.Quad9,
        "canadianshield" to DohProvider.CanadianShield,
        "adguard" to DohProvider.AdGuard,
    )

    /** `null` for `off`, `custom`, blank or an unknown key — never a guessed provider. */
    fun byStorageKey(key: String?): DohProvider? =
        byKey[key?.trim()?.lowercase()]

    /**
     * The ordered engine chain for a selection: the chosen provider first, then the
     * remaining built-ins as failover. An empty list means DoH is off.
     *
     * The fallback order is the catalog order in [DohProvider.defaults]; a provider whose
     * endpoint already appears earlier is skipped so a chain never repeats an endpoint.
     */
    fun engineChain(selected: DohProvider?): List<DohProvider> {
        if (selected == null) return emptyList()
        return (listOf(selected) + DohProvider.defaults)
            .distinctBy { it.endpoint }
    }
}
