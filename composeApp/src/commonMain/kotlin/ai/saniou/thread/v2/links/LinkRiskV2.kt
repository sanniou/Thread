package ai.saniou.thread.v2.links

import androidx.compose.runtime.Immutable

/**
 * How risky one outbound link is.
 *
 * The ladder is the reference client's (CFluxDo `lib/utils/link_security.dart`:
 * `LinkRiskLevel.{internal,trusted,normal,risky,dangerous,blocked}`), reduced to
 * the tiers this app can actually act on. [Internal] never reaches the policy:
 * the shell resolves local content through `ContentLinkRepository` first.
 */
enum class LinkRiskV2(val label: String) {
    Trusted("可信站点"),
    Normal("外部链接"),
    Risky("可疑链接"),
    Dangerous("高风险链接"),
    Blocked("已阻止"),
}

/** What the user chose for one link, or for every link from now on. */
enum class LinkOpenChoiceV2 {
    /** Open inside the app's own browser destination. */
    InApp,

    /** Hand the URL to the OS handler (`xdg-open`, the default browser). */
    System,
}

/** The persisted default: ask every time, or always do one of the two. */
enum class LinkOpenPreferenceV2 {
    Ask,
    InApp,
    System,
    ;

    val choice: LinkOpenChoiceV2?
        get() = when (this) {
            Ask -> null
            InApp -> LinkOpenChoiceV2.InApp
            System -> LinkOpenChoiceV2.System
        }
}

/**
 * One rule set, evaluated in priority order blocked > dangerous > risky > trusted.
 *
 * Grammar (same shapes the reference client documents, one rule per line):
 * - `^https://example\.com/` — regular expression anchored at the start
 * - `**keyword` — the URL contains `keyword`
 * - `*.example.com` — any subdomain of `example.com`
 * - `example.com/path/` — that host and path prefix
 * - `example.com` — that host exactly
 *
 * A rule that cannot be compiled is ignored rather than throwing: a broken
 * user-editable pattern must not take the link opener down with it.
 */
@Immutable
data class LinkRulesV2(
    val blocked: List<String> = emptyList(),
    val dangerous: List<String> = emptyList(),
    val risky: List<String> = emptyList(),
    val trusted: List<String> = emptyList(),
) {
    /** Highest-priority tier [url] falls into; [LinkRiskV2.Normal] when no rule matches. */
    fun classify(url: String): LinkRiskV2 {
        val host = linkHostV2(url) ?: return LinkRiskV2.Normal
        return when {
            matches(blocked, url, host) -> LinkRiskV2.Blocked
            matches(dangerous, url, host) -> LinkRiskV2.Dangerous
            matches(risky, url, host) -> LinkRiskV2.Risky
            matches(trusted, url, host) -> LinkRiskV2.Trusted
            isLocalHost(host) -> LinkRiskV2.Risky
            else -> LinkRiskV2.Normal
        }
    }

    private fun matches(rules: List<String>, url: String, host: String): Boolean =
        rules.any { rule -> matchesRule(rule, url, host) }

    private fun matchesRule(rule: String, url: String, host: String): Boolean {
        val pattern = rule.trim()
        if (pattern.isEmpty()) return false
        return when {
            pattern.startsWith("^") -> runCatching {
                Regex(pattern).containsMatchIn(url)
            }.getOrDefault(false)

            pattern.startsWith("**") -> {
                val keyword = pattern.removePrefix("**").trim()
                keyword.isNotEmpty() && url.contains(keyword, ignoreCase = true)
            }

            pattern.startsWith("*.") -> {
                val suffix = pattern.removePrefix("*").lowercase()
                host.endsWith(suffix) && host.length > suffix.length
            }

            pattern.contains('/') -> {
                val ruleHost = pattern.substringBefore('/').lowercase()
                val path = "/" + pattern.substringAfter('/').removeSuffix("*")
                host == ruleHost && url.substringAfter(host, "").startsWith(path)
            }

            else -> host == pattern.lowercase()
        }
    }

    companion object {
        val Empty: LinkRulesV2 = LinkRulesV2()
    }
}

/**
 * Host of [url] without the scheme, lowercased, port stripped.
 *
 * A URL with no host (or a non-http scheme) returns null, so the policy never
 * invents a host it could then match a rule against.
 */
fun linkHostV2(url: String): String? {
    val withoutScheme = url.trim().substringAfter("://", missingDelimiterValue = "")
    if (withoutScheme.isEmpty()) return null
    val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    // Strip userinfo first: `user@host:8443` must yield `host`, and
    // `substringBefore('@', missingDelimiterValue = authority)` would silently
    // return the whole authority (port included) when there is no userinfo.
    val host = authority.substringAfterLast('@').substringBefore(':')
    return host.lowercase().takeIf { it.isNotBlank() }
}

/**
 * Loopback/private addresses are reachable only from this machine, which makes a
 * link to one of them a plausible phishing pivot. They are [LinkRiskV2.Risky],
 * not blocked: a self-hosted forum on `192.168.x.x` is a legitimate target.
 */
private fun isLocalHost(host: String): Boolean {
    if (host == "localhost" || host.endsWith(".local")) return true
    val octets = host.split('.').mapNotNull { it.toIntOrNull() }
    if (octets.size != 4 || octets.any { it !in 0..255 }) return false
    val (a, b) = octets
    return a == 127 ||
        a == 10 ||
        (a == 192 && b == 168) ||
        (a == 172 && b in 16..31) ||
        (a == 169 && b == 254)
}

/**
 * The one decision the opener makes for a link, given the current preference.
 *
 * [Ask] returns null: the caller must show the confirm sheet, because guessing
 * either way would either leave the app unexpectedly or open a risky page in it.
 */
fun resolveLinkOpenV2(
    risk: LinkRiskV2,
    preference: LinkOpenPreferenceV2,
): LinkOpenChoiceV2? = when {
    risk == LinkRiskV2.Blocked -> null
    // A risky or dangerous link always asks, even when the user picked a default:
    // a remembered "open in app" must not silently swallow a phishing warning.
    risk == LinkRiskV2.Risky || risk == LinkRiskV2.Dangerous -> null
    else -> preference.choice
}
