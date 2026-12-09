package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import androidx.compose.runtime.Immutable

/** One service's decision, as the settings row renders it. */
enum class ConsentStatus(val label: String) {
    Consented("已同意"),
    Declined("已拒绝"),
    NotAsked("尚未询问"),
}

/**
 * Settings → 网络 → 第三方服务.
 *
 * This slice exists because the first-run gate and the transport gate are not enough on
 * their own: a user who declined (or accepted) must be able to change their mind later, and
 * the gate's own copy points here. The list is the domain catalog ([ThreadThirdPartyServices]),
 * so a service added in a later release appears without touching this file, and the status of
 * each row is the repository's answer — never a local guess.
 */
@Immutable
data class SettingsConsent(
    val services: List<ThirdPartyService> = ThreadThirdPartyServices,
    val state: ConsentState = ConsentState(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val loadError: String? = null,
    /** Service whose answer is being written; its control is inert until it answers. */
    val pendingServiceId: String? = null,
    val feedback: SettingsFeedback? = null,
    val revision: Long = 0L,
) {
    val controlsEnabled: Boolean get() = loaded && !loading && pendingServiceId == null

    fun status(service: ThirdPartyService): ConsentStatus = when {
        state.isConsented(service.id) -> ConsentStatus.Consented
        state.isAsked(service.id) -> ConsentStatus.Declined
        else -> ConsentStatus.NotAsked
    }

    /** `true` when the transport gate would let this service's hosts through right now. */
    fun allows(service: ThirdPartyService): Boolean = state.allows(service)
}

sealed interface ConsentEvent : SettingsEvent {
    data object ConsentRequested : ConsentEvent
    data class ConsentLoaded(val state: ConsentState) : ConsentEvent
    data class ConsentLoadFailed(val message: String) : ConsentEvent

    /** Grants or revokes one service; [consented] is the state the reader asked for. */
    data class ConsentAnswerChanged(val serviceId: String, val consented: Boolean) : ConsentEvent

    data class ConsentSaveSucceeded(
        val serviceId: String,
        val revision: Long,
        val state: ConsentState,
    ) : ConsentEvent

    data class ConsentSaveFailed(
        val serviceId: String,
        val revision: Long,
        val message: String?,
    ) : ConsentEvent

    data object DismissConsentFeedback : ConsentEvent
}

/**
 * Pure reducer for the consent slice.
 *
 * The answer is **not** applied optimistically: a consent toggle is a privacy decision, and a
 * row that says 已同意 before the repository confirmed it would be a promise the transport gate
 * might not honour. The row shows a pending state instead, and only a confirmed write changes
 * the status. A failure therefore leaves the previous status untouched and surfaces the reason.
 */
internal object SettingsConsentReducer {

    fun reduce(state: SettingsState, event: ConsentEvent): SettingsReduction = when (event) {
        ConsentEvent.ConsentRequested -> onRequested(state)
        is ConsentEvent.ConsentLoaded -> onLoaded(state, event.state)
        is ConsentEvent.ConsentLoadFailed -> onLoadFailed(state, event.message)
        is ConsentEvent.ConsentAnswerChanged -> onAnswer(state, event)
        is ConsentEvent.ConsentSaveSucceeded -> onSaveSucceeded(state, event)
        is ConsentEvent.ConsentSaveFailed -> onSaveFailed(state, event)
        ConsentEvent.DismissConsentFeedback -> withConsent(state) { it.copy(feedback = null) }
    }

    private fun onRequested(state: SettingsState): SettingsReduction {
        val consent = state.consent
        if (consent.loaded || consent.loading) return state.reduction()
        return withConsent(
            state,
            SettingsEffect.LoadConsent,
        ) { it.copy(loading = true, loadError = null) }
    }

    private fun onLoaded(state: SettingsState, consentState: ConsentState): SettingsReduction =
        withConsent(state) {
            it.copy(state = consentState, loaded = true, loading = false, loadError = null)
        }

    private fun onLoadFailed(state: SettingsState, message: String): SettingsReduction =
        withConsent(state) {
            it.copy(loading = false, loadError = message)
        }

    private fun onAnswer(
        state: SettingsState,
        event: ConsentEvent.ConsentAnswerChanged,
    ): SettingsReduction {
        val consent = state.consent
        if (!consent.loaded) return state.reduction()
        if (consent.pendingServiceId != null) return state.reduction()
        val service = consent.services.firstOrNull { it.id == event.serviceId }
            ?: return state.reduction()
        // Answering the same state twice would be a pointless write (and a pointless churn
        // of the settings flow every observer listens to).
        val alreadyConsented = consent.state.isConsented(service.id)
        if (alreadyConsented == event.consented && consent.state.isAsked(service.id)) {
            return state.reduction()
        }
        val revision = consent.revision + 1
        return SettingsReduction(
            state.copy(
                consent = consent.copy(
                    pendingServiceId = service.id,
                    revision = revision,
                    feedback = null,
                ),
            ),
            listOf(
                SettingsEffect.SaveConsent(
                    service = service,
                    consented = event.consented,
                    revision = revision,
                ),
            ),
        )
    }

    private fun onSaveSucceeded(
        state: SettingsState,
        event: ConsentEvent.ConsentSaveSucceeded,
    ): SettingsReduction = withConsent(state) {
        if (event.revision != it.revision) {
            // A newer answer is in flight; keep its pending marker, but the stored set is
            // still the truth this one confirmed.
            it.copy(state = event.state)
        } else {
            it.copy(
                state = event.state,
                pendingServiceId = null,
                feedback = SettingsFeedback.Saved,
            )
        }
    }

    private fun onSaveFailed(
        state: SettingsState,
        event: ConsentEvent.ConsentSaveFailed,
    ): SettingsReduction = withConsent(state) {
        if (event.revision != it.revision) {
            it
        } else {
            it.copy(
                pendingServiceId = null,
                feedback = SettingsFeedback.Failed(
                    event.message ?: "第三方服务设置未保存",
                ),
            )
        }
    }

    private fun withConsent(
        state: SettingsState,
        vararg effects: SettingsEffect,
        update: (SettingsConsent) -> SettingsConsent,
    ): SettingsReduction {
        val next = update(state.consent)
        val nextState = if (next == state.consent) state else state.copy(consent = next)
        return SettingsReduction(nextState, effects.toList())
    }
}
