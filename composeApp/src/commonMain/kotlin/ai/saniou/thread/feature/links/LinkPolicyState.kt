package ai.saniou.thread.feature.links

import androidx.compose.runtime.Immutable

/** True for the only two schemes the app will ever hand to a browser. */
fun isHttpUrl(url: String): Boolean {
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
data class PendingLink(
    val url: String,
    val risk: LinkRisk,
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
data class LinkPolicyState(
    val preference: LinkOpenPreference = LinkOpenPreference.Ask,
    val rules: LinkRules = LinkRules.Empty,
    val loaded: Boolean = false,
    val pending: PendingLink? = null,
) {
    fun riskOf(url: String): LinkRisk = rules.classify(url)

    /**
     * The choice to make without asking, or null when the confirm sheet is required.
     * A blocked link always returns null: the sheet then only offers "取消".
     */
    fun resolve(url: String): LinkOpenChoice? = resolveLinkOpen(riskOf(url), preference)
}

/** Link-policy intents; all mutations go through [LinkPolicyReducer]. */
sealed interface LinkPolicyEvent {
    data class Loaded(val preference: LinkOpenPreference, val rules: LinkRules) : LinkPolicyEvent
    data class SetPreference(val preference: LinkOpenPreference) : LinkPolicyEvent
    data class SetRules(val rules: LinkRules) : LinkPolicyEvent

    /**
     * An outbound link wants to open. The reducer decides between opening straight
     * away (a remembered preference on a plain link) and raising [LinkPolicyState.pending].
     */
    data class Request(val url: String) : LinkPolicyEvent

    /** The confirm sheet was dismissed without choosing. Nothing opens. */
    data object Cancel : LinkPolicyEvent

    /** The user picked a destination in the confirm sheet. */
    data class Resolve(val choice: LinkOpenChoice) : LinkPolicyEvent
}

/** A side effect the policy store runs; keeping it out of the reducer keeps the reducer pure. */
sealed interface LinkPolicyEffect {
    data class PersistPreference(val preference: LinkOpenPreference) : LinkPolicyEffect
    data class PersistRules(val rules: LinkRules) : LinkPolicyEffect

    /** Hand [url] to [choice]'s destination. Only ever emitted for an allowed link. */
    data class Open(val url: String, val choice: LinkOpenChoice) : LinkPolicyEffect
}

@Immutable
data class LinkPolicyReduction(
    val state: LinkPolicyState,
    val effects: List<LinkPolicyEffect> = emptyList(),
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
object LinkPolicyReducer {
    fun reduce(state: LinkPolicyState, event: LinkPolicyEvent): LinkPolicyReduction =
        when (event) {
            is LinkPolicyEvent.Loaded ->
                if (state.loaded) {
                    LinkPolicyReduction(state)
                } else {
                    LinkPolicyReduction(
                        state = state.copy(
                            preference = event.preference,
                            rules = event.rules,
                            loaded = true,
                        ),
                    )
                }

            is LinkPolicyEvent.SetPreference -> LinkPolicyReduction(
                state = state.copy(preference = event.preference, loaded = true),
                effects = listOf(LinkPolicyEffect.PersistPreference(event.preference)),
            )

            is LinkPolicyEvent.SetRules -> LinkPolicyReduction(
                state = state.copy(rules = event.rules, loaded = true),
                effects = listOf(LinkPolicyEffect.PersistRules(event.rules)),
            )

            is LinkPolicyEvent.Request -> {
                val url = event.url.trim()
                if (!isHttpUrl(url)) {
                    LinkPolicyReduction(state)
                } else {
                    val risk = state.riskOf(url)
                    val choice = state.resolve(url)
                    if (choice == null) {
                        LinkPolicyReduction(state.copy(pending = PendingLink(url, risk)))
                    } else {
                        LinkPolicyReduction(
                            state = state.copy(pending = null),
                            effects = listOf(LinkPolicyEffect.Open(url, choice)),
                        )
                    }
                }
            }

            LinkPolicyEvent.Cancel -> LinkPolicyReduction(state.copy(pending = null))

            is LinkPolicyEvent.Resolve -> {
                val pending = state.pending ?: return LinkPolicyReduction(state)
                if (pending.risk == LinkRisk.Blocked) {
                    LinkPolicyReduction(state.copy(pending = null))
                } else {
                    LinkPolicyReduction(
                        state = state.copy(pending = null),
                        effects = listOf(LinkPolicyEffect.Open(pending.url, event.choice)),
                    )
                }
            }
        }
}
