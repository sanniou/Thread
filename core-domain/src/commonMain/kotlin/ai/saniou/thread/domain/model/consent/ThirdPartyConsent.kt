package ai.saniou.thread.domain.model.consent

/**
 * A service this client talks to that is **not** operated by the source itself.
 *
 * The list is the contract, not the settings page: an id that ships must never change, or
 * every existing user is asked to consent again for a service they already agreed to. Adding
 * a service appends an entry; the startup check then asks about the new id only, because
 * "asked" and "consented" are recorded per id (see [ConsentState]).
 *
 * Reference: lightdao `lib/data/third_party_consent.dart` records exactly this pair of sets
 * and uses the same stable-id rule. The list here names Thread's own third parties, so it is
 * not a copy: Thread's own update check, its image CDN mirrors and its DoH resolvers.
 */
data class ThirdPartyService(
    /** Stable storage id. Never change an existing value. */
    val id: String,
    /** Name shown in the consent page. */
    val name: String,
    /** One sentence: what it is and which hosts it reaches. */
    val summary: String,
    /**
     * Whether the service is on unless the user opts out.
     *
     * Nothing that carries user content off-device may default to on, so this is `false` for
     * every entry that is not strictly required for the app to function.
     */
    val enabledByDefault: Boolean = false,
)

/**
 * Which services the user has been *asked* about and which they *agreed* to.
 *
 * The two sets are deliberately separate: an explicit decline must not be re-asked on every
 * launch, while a service added in a later release has an id in neither set and so is asked
 * about exactly once.
 */
data class ConsentState(
    val asked: Set<String> = emptySet(),
    val consented: Set<String> = emptySet(),
) {
    fun isAsked(id: String): Boolean = id in asked

    fun isConsented(id: String): Boolean = id in consented

    /**
     * `true` when [service] may be used right now: consented, or enabled by default and never
     * declined. A declined default-on service stays off.
     */
    fun allows(service: ThirdPartyService): Boolean =
        isConsented(service.id) || (service.enabledByDefault && !isAsked(service.id))

    /** Ids in [catalog] the user has never been asked about, in catalog order. */
    fun unasked(catalog: List<ThirdPartyService>): List<ThirdPartyService> =
        catalog.filter { !isAsked(it.id) }

    /**
     * Records an answer for exactly [answered] and leaves every other id untouched, so a
     * consent page that only shows the new services cannot silently re-consent an old one.
     */
    fun answered(answered: Collection<ThirdPartyService>, consented: Boolean): ConsentState {
        val ids = answered.mapTo(mutableSetOf()) { it.id }
        return ConsentState(
            asked = asked + ids,
            consented = if (consented) this.consented + ids else this.consented - ids,
        )
    }
}

/**
 * Every third party Thread can reach. Keep in sync with the transports that actually use
 * them: an entry that no code path uses is a prompt asking for a permission nothing needs.
 */
val ThreadThirdPartyServices: List<ThirdPartyService> = listOf(
    ThirdPartyService(
        id = ConsentServiceIds.Update,
        name = "GitHub 更新检查",
        summary = "检查新版本并下载安装包（api.github.com、github.com）",
        enabledByDefault = false,
    ),
    ThirdPartyService(
        id = ConsentServiceIds.DnsOverHttps,
        name = "加密 DNS（DoH）",
        summary = "域名解析交给 Cloudflare / Google / DNSPod / AdGuard 等解析服务",
        enabledByDefault = false,
    ),
)

/** Stable ids. These strings are persisted; changing one re-asks every user. */
object ConsentServiceIds {
    const val Update: String = "update"
    const val DnsOverHttps: String = "doh"

    /**
     * Image-mirror consent deliberately lives under its own key pair
     * (`NetworkSettingsKeys.CDN_MIRROR_CONSENT` / `ASKED`) instead of this catalog.
     *
     * It is per-host pin, not a service toggle, and the pin is a URL the user typed, so it
     * cannot be one of these ids. One implementation owns it: `SettingsCdnPolicyStore`. This
     * catalog must not grow a second "cdn" id — two truths for one permission is how a
     * declined mirror gets used anyway.
     */
}

/**
 * Thrown when a code path needs a third-party service the user has not consented to.
 *
 * Throwing instead of returning an empty result is the whole point: a caller that forgets to
 * explain the refusal still shows the user a real reason instead of "no results".
 */
class ConsentRequiredException(
    val service: ThirdPartyService,
) : Exception(
    "需要使用第三方服务「${service.name}」，请先在「设置 - 网络 - 第三方服务」里同意",
)
