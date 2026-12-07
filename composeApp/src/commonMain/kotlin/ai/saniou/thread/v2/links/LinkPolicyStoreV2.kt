package ai.saniou.thread.v2.links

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
object LinkPolicySettingsKeysV2 {
    const val Preference = "link_open_preference_v1"
    const val Rules = "link_rules_v1"
}

/**
 * Loads, persists and executes [LinkPolicyStateV2].
 *
 * The store is optional everywhere it is used: a host that passes null gets
 * [LinkOpenPreferenceV2.Ask] with no rules, which is exactly the behaviour of an
 * app that has never been configured — no fabricated "trusted" defaults.
 *
 * [openInApp] and [openExternal] are the two real destinations. They are injected
 * rather than reached for, so a test can assert which one a given link used.
 */
class LinkPolicyStoreV2(
    private val settings: SettingsRepository?,
    private val scope: CoroutineScope,
    private val openInApp: (String) -> Unit,
    private val openExternal: (String) -> Unit,
) {
    private val mutableState = MutableStateFlow(LinkPolicyStateV2())
    val state: StateFlow<LinkPolicyStateV2> = mutableState.asStateFlow()

    fun start() {
        val repository = settings ?: run {
            mutableState.update { it.copy(loaded = true) }
            return
        }
        scope.launch {
            val preference = runCatching {
                repository.getValue<LinkOpenPreferenceV2>(LinkPolicySettingsKeysV2.Preference)
            }.getOrNull()
            val rules = runCatching {
                repository.getValue<LinkRulesV2>(LinkPolicySettingsKeysV2.Rules)
            }.getOrNull()
            dispatch(
                LinkPolicyEventV2.Loaded(
                    preference = preference ?: LinkOpenPreferenceV2.Ask,
                    rules = rules ?: LinkRulesV2.Empty,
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
        dispatch(LinkPolicyEventV2.Request(url))
    }

    /** The confirm sheet's 取消. Nothing opens. */
    fun cancel() {
        dispatch(LinkPolicyEventV2.Cancel)
    }

    /** The confirm sheet's destination choice. */
    fun resolve(choice: LinkOpenChoiceV2) {
        dispatch(LinkPolicyEventV2.Resolve(choice))
    }

    /** Remembers "以后都这样" from the confirm sheet and then opens the pending link. */
    fun rememberAndResolve(preference: LinkOpenPreferenceV2) {
        dispatch(LinkPolicyEventV2.SetPreference(preference))
        preference.choice?.let { dispatch(LinkPolicyEventV2.Resolve(it)) }
    }

    fun dispatch(event: LinkPolicyEventV2) {
        val reduction = LinkPolicyReducerV2.reduce(mutableState.value, event)
        mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: LinkPolicyEffectV2) {
        when (effect) {
            is LinkPolicyEffectV2.Open -> when (effect.choice) {
                LinkOpenChoiceV2.InApp -> openInApp(effect.url)
                LinkOpenChoiceV2.System -> openExternal(effect.url)
            }

            is LinkPolicyEffectV2.PersistPreference -> {
                val repository = settings ?: return
                scope.launch {
                    runCatching {
                        repository.saveValue(LinkPolicySettingsKeysV2.Preference, effect.preference)
                    }
                }
            }

            is LinkPolicyEffectV2.PersistRules -> {
                val repository = settings ?: return
                scope.launch {
                    runCatching { repository.saveValue(LinkPolicySettingsKeysV2.Rules, effect.rules) }
                }
            }
        }
    }
}
