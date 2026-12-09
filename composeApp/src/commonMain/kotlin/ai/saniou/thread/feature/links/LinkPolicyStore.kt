package ai.saniou.thread.feature.links

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Settings keys of the link policy; one document each so a bad rule list cannot lose the default. */
object LinkPolicySettingsKeys {
    const val Preference = "link_open_preference_v1"
    const val Rules = "link_rules_v1"
}

/**
 * Loads, persists and executes [LinkPolicyState].
 *
 * The store is optional everywhere it is used: a host that passes null gets
 * [LinkOpenPreference.Ask] with no rules, which is exactly the behaviour of an
 * app that has never been configured — no fabricated "trusted" defaults.
 *
 * [openInApp] and [openExternal] are the two real destinations. They are injected
 * rather than reached for, so a test can assert which one a given link used.
 */
class LinkPolicyStore(
    private val settings: SettingsRepository?,
    private val scope: CoroutineScope,
    private val openInApp: (String) -> Unit,
    private val openExternal: (String) -> Unit,
) {
    private val mutableState = MutableStateFlow(LinkPolicyState())
    val state: StateFlow<LinkPolicyState> = mutableState.asStateFlow()

    fun start() {
        val repository = settings ?: run {
            mutableState.update { it.copy(loaded = true) }
            return
        }
        scope.launch {
            val preference = runCatching {
                repository.getValue<LinkOpenPreference>(LinkPolicySettingsKeys.Preference)
            }.getOrNull()
            val rules = runCatching {
                repository.getValue<LinkRules>(LinkPolicySettingsKeys.Rules)
            }.getOrNull()
            dispatch(
                LinkPolicyEvent.Loaded(
                    preference = preference ?: LinkOpenPreference.Ask,
                    rules = rules ?: LinkRules.Empty,
                ),
            )
        }
        // No live subscription to the rule key on purpose: this store is the only
        // writer of it (`SetRules` exists solely so a future settings surface can
        // go through here), so an observer would only ever re-read its own write
        // and would keep a collector alive for the whole process.
    }

    /** Asks the policy what to do with [url]; opens straight away when the preference answers. */
    fun request(url: String) {
        dispatch(LinkPolicyEvent.Request(url))
    }

    /** The confirm sheet's 取消. Nothing opens. */
    fun cancel() {
        dispatch(LinkPolicyEvent.Cancel)
    }

    /** The confirm sheet's destination choice. */
    fun resolve(choice: LinkOpenChoice) {
        dispatch(LinkPolicyEvent.Resolve(choice))
    }

    /** Remembers "以后都这样" from the confirm sheet and then opens the pending link. */
    fun rememberAndResolve(preference: LinkOpenPreference) {
        dispatch(LinkPolicyEvent.SetPreference(preference))
        preference.choice?.let { dispatch(LinkPolicyEvent.Resolve(it)) }
    }

    fun dispatch(event: LinkPolicyEvent) {
        val reduction = LinkPolicyReducer.reduce(mutableState.value, event)
        mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: LinkPolicyEffect) {
        when (effect) {
            is LinkPolicyEffect.Open -> when (effect.choice) {
                LinkOpenChoice.InApp -> openInApp(effect.url)
                LinkOpenChoice.System -> openExternal(effect.url)
            }

            is LinkPolicyEffect.PersistPreference -> {
                val repository = settings ?: return
                scope.launch {
                    runCatching {
                        repository.saveValue(LinkPolicySettingsKeys.Preference, effect.preference)
                    }
                }
            }

            is LinkPolicyEffect.PersistRules -> {
                val repository = settings ?: return
                scope.launch {
                    runCatching { repository.saveValue(LinkPolicySettingsKeys.Rules, effect.rules) }
                }
            }
        }
    }
}
