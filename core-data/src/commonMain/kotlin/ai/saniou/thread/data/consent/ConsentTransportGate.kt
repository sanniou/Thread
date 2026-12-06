package ai.saniou.thread.data.consent

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.domain.model.consent.ConsentServiceIds
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.domain.repository.ConsentRepository
import ai.saniou.thread.network.ThirdPartyConsentGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Consent enforced at the transport layer.
 *
 * The gate is synchronous because the request pipeline is: it reads a cached snapshot that a
 * background collector keeps current, so a Settings save applies to the next request without
 * making every request wait on the settings database.
 *
 * Host mapping is explicit and narrow on purpose. A gate that guessed "is this host third
 * party?" would either block the source's own API (breaking the app) or wave through a mirror
 * (defeating the point). Each service lists exactly the hosts it reaches; anything not listed
 * is the source's own traffic and is not gated.
 *
 * **A service with no consented entry refuses its hosts.** That is the safe direction: the
 * failure is a visible "needs permission" message, never a silent request to a third party.
 */
class ConsentTransportGate(
    private val repository: ConsentRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
    /** Host suffix → service id. Suffix match so `api.github.com` covers `github.com`. */
    private val hosts: Map<String, String> = DefaultHosts,
    /** Answers for hosts when the snapshot has not loaded yet (tests, first frame). */
    private val initial: ConsentState = ConsentState(),
) : ThirdPartyConsentGate {

    private val state = MutableStateFlow(initial)
    private val observation = scope.launch {
        repository.observe().catch { /* keep the last good snapshot */ }.collect { state.value = it }
    }

    /** Latest snapshot; exposed so a test can await the collector instead of racing it. */
    val consent: StateFlow<ConsentState> = state.asStateFlow()

    override fun refusal(host: String, sourceId: String?): String? {
        val serviceId = serviceFor(host) ?: return null
        val service = ThreadThirdPartyServices.firstOrNull { it.id == serviceId } ?: return null
        if (state.value.allows(service)) return null
        return "需要使用第三方服务「${service.name}」，请先在「设置 - 网络 - 第三方服务」里同意"
    }

    /** The service whose hosts contain [host], if any. */
    fun serviceFor(host: String): String? {
        val normalized = host.lowercase().substringBefore(':')
        return hosts.entries
            .firstOrNull { (suffix, _) ->
                normalized == suffix || normalized.endsWith(".$suffix")
            }
            ?.value
    }

    fun close() {
        observation.cancel()
        scope.cancel()
    }

    companion object {
        /**
         * Hosts each consent-gated service reaches.
         *
         * `github.com` covers `api.github.com`, `objects.githubusercontent.com` covers release
         * asset downloads (GitHub redirects there, and the redirect guard re-checks the gate per
         * hop, so the asset host must be listed too).
         */
        val DefaultHosts: Map<String, String> = mapOf(
            "api.github.com" to ConsentServiceIds.Update,
            "github.com" to ConsentServiceIds.Update,
            "objects.githubusercontent.com" to ConsentServiceIds.Update,
            // DoH endpoints: the resolvers themselves only answer when DoH is enabled, and
            // enabling DoH in Settings is the consent action, so the hosts are listed to make
            // a declined DoH service actually block its resolvers.
            "cloudflare-dns.com" to ConsentServiceIds.DnsOverHttps,
            "dns.google" to ConsentServiceIds.DnsOverHttps,
            "doh.pub" to ConsentServiceIds.DnsOverHttps,
            "dns.alidns.com" to ConsentServiceIds.DnsOverHttps,
            "doh.li" to ConsentServiceIds.DnsOverHttps,
        )
    }
}
