package ai.saniou.thread.v2.links

import androidx.compose.runtime.Immutable

/** True for the only two schemes the app will ever hand to a browser. */
fun isHttpUrlV2(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
}

/**
 * A link waiting for the user's answer.
 *
 * [risk] is carried so the sheet can say *why* it is asking; it is the same value
 * the reducer classified, not a second classification at render time.
 */
@Immutable
data class PendingLinkV2(
    val url: String,
    val risk: LinkRiskV2,
) {
    init {
        require(url.isNotBlank()) { "Pending link needs a URL" }
    }
}

/**
 * The whole link policy: the remembered default, the four rule lists, and the one
 * link currently waiting for an answer.
 *
 * [preference] is what "以后都这样" writes; [rules] is what decides the risk tier;
 * [pending] is non-null only while the confirm sheet is on screen. All three live
 * in `SettingsRepository`-backed state or in memory, never in a fabricated default.
 */
@Immutable
data class LinkPolicyStateV2(
    val preference: LinkOpenPreferenceV2 = LinkOpenPreferenceV2.Ask,
    val rules: LinkRulesV2 = LinkRulesV2.Empty,
    val loaded: Boolean = false,
    val pending: PendingLinkV2? = null,
) {
    fun riskOf(url: String): LinkRiskV2 = rules.classify(url)

    /**
     * The choice to make without asking, or null when the confirm sheet is required.
     * A blocked link always returns null: the sheet then only offers "取消".
     */
    fun resolve(url: String): LinkOpenChoiceV2? = resolveLinkOpenV2(riskOf(url), preference)
}

/** Link-policy intents; all mutations go through [LinkPolicyReducerV2]. */
sealed interface LinkPolicyEventV2 {
    data class Loaded(val preference: LinkOpenPreferenceV2, val rules: LinkRulesV2) : LinkPolicyEventV2
    data class SetPreference(val preference: LinkOpenPreferenceV2) : LinkPolicyEventV2
    data class SetRules(val rules: LinkRulesV2) : LinkPolicyEventV2

    /**
     * An outbound link wants to open. The reducer decides between opening straight
     * away (a remembered preference on a plain link) and raising [LinkPolicyStateV2.pending].
     */
    data class Request(val url: String) : LinkPolicyEventV2

    /** The confirm sheet was dismissed without choosing. Nothing opens. */
    data object Cancel : LinkPolicyEventV2

    /** The user picked a destination in the confirm sheet. */
    data class Resolve(val choice: LinkOpenChoiceV2) : LinkPolicyEventV2
}

/** A side effect the policy store runs; keeping it out of the reducer keeps the reducer pure. */
sealed interface LinkPolicyEffectV2 {
    data class PersistPreference(val preference: LinkOpenPreferenceV2) : LinkPolicyEffectV2
    data class PersistRules(val rules: LinkRulesV2) : LinkPolicyEffectV2

    /** Hand [url] to [choice]'s destination. Only ever emitted for an allowed link. */
    data class Open(val url: String, val choice: LinkOpenChoiceV2) : LinkPolicyEffectV2
}

@Immutable
data class LinkPolicyReductionV2(
    val state: LinkPolicyStateV2,
    val effects: List<LinkPolicyEffectV2> = emptyList(),
)

/**
 * Pure link-policy reducer.
 *
 * The rules that matter and are tested:
 * - `Loaded` is applied once: a late settings read must not overwrite a preference
 *   the user just changed in the confirm sheet.
 * - `Request` on a non-http(s) URL is ignored entirely — the policy never hands a
 *   `thread://` or `javascript:` string to a browser.
 * - `Request` raises `pending` when the risk requires asking, and emits `Open`
 *   immediately when the remembered preference already answers.
 * - `Resolve` on a blocked link opens nothing at all: the sheet offers only 取消,
 *   and even a programmatic resolve cannot bypass the block.
 */
object LinkPolicyReducerV2 {
    fun reduce(state: LinkPolicyStateV2, event: LinkPolicyEventV2): LinkPolicyReductionV2 =
        when (event) {
            is LinkPolicyEventV2.Loaded ->
                if (state.loaded) {
                    LinkPolicyReductionV2(state)
                } else {
                    LinkPolicyReductionV2(
                        state = state.copy(
                            preference = event.preference,
                            rules = event.rules,
                            loaded = true,
                        ),
                    )
                }

            is LinkPolicyEventV2.SetPreference -> LinkPolicyReductionV2(
                state = state.copy(preference = event.preference, loaded = true),
                effects = listOf(LinkPolicyEffectV2.PersistPreference(event.preference)),
            )

            is LinkPolicyEventV2.SetRules -> LinkPolicyReductionV2(
                state = state.copy(rules = event.rules, loaded = true),
                effects = listOf(LinkPolicyEffectV2.PersistRules(event.rules)),
            )

            is LinkPolicyEventV2.Request -> {
                val url = event.url.trim()
                if (!isHttpUrlV2(url)) {
                    LinkPolicyReductionV2(state)
                } else {
                    val risk = state.riskOf(url)
                    val choice = state.resolve(url)
                    if (choice == null) {
                        LinkPolicyReductionV2(state.copy(pending = PendingLinkV2(url, risk)))
                    } else {
                        LinkPolicyReductionV2(
                            state = state.copy(pending = null),
                            effects = listOf(LinkPolicyEffectV2.Open(url, choice)),
                        )
                    }
                }
            }

            LinkPolicyEventV2.Cancel -> LinkPolicyReductionV2(state.copy(pending = null))

            is LinkPolicyEventV2.Resolve -> {
                val pending = state.pending ?: return LinkPolicyReductionV2(state)
                if (pending.risk == LinkRiskV2.Blocked) {
                    LinkPolicyReductionV2(state.copy(pending = null))
                } else {
                    LinkPolicyReductionV2(
                        state = state.copy(pending = null),
                        effects = listOf(LinkPolicyEffectV2.Open(pending.url, event.choice)),
                    )
                }
            }
        }
}
