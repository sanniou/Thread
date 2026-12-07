package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import androidx.compose.runtime.Immutable

/** One service's decision, as the settings row renders it. */
enum class ConsentStatusV2(val label: String) {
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
data class SettingsConsentV2(
    val services: List<ThirdPartyService> = ThreadThirdPartyServices,
    val state: ConsentState = ConsentState(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val loadError: String? = null,
    /** Service whose answer is being written; its control is inert until it answers. */
    val pendingServiceId: String? = null,
    val feedback: SettingsFeedbackV2? = null,
    val revision: Long = 0L,
) {
    val controlsEnabled: Boolean get() = loaded && !loading && pendingServiceId == null

    fun status(service: ThirdPartyService): ConsentStatusV2 = when {
        state.isConsented(service.id) -> ConsentStatusV2.Consented
        state.isAsked(service.id) -> ConsentStatusV2.Declined
        else -> ConsentStatusV2.NotAsked
    }

    /** `true` when the transport gate would let this service's hosts through right now. */
    fun allows(service: ThirdPartyService): Boolean = state.allows(service)
}

sealed interface ConsentEventV2 : SettingsEventV2 {
    data object ConsentRequested : ConsentEventV2
    data class ConsentLoaded(val state: ConsentState) : ConsentEventV2
    data class ConsentLoadFailed(val message: String) : ConsentEventV2

    /** Grants or revokes one service; [consented] is the state the reader asked for. */
    data class ConsentAnswerChanged(val serviceId: String, val consented: Boolean) : ConsentEventV2

    data class ConsentSaveSucceeded(
        val serviceId: String,
        val revision: Long,
        val state: ConsentState,
    ) : ConsentEventV2

    data class ConsentSaveFailed(
        val serviceId: String,
        val revision: Long,
        val message: String?,
    ) : ConsentEventV2

    data object DismissConsentFeedback : ConsentEventV2
}

/**
 * Pure reducer for the consent slice.
 *
 * The answer is **not** applied optimistically: a consent toggle is a privacy decision, and a
 * row that says 已同意 before the repository confirmed it would be a promise the transport gate
 * might not honour. The row shows a pending state instead, and only a confirmed write changes
 * the status. A failure therefore leaves the previous status untouched and surfaces the reason.
 */
internal object SettingsConsentReducerV2 {

    fun reduce(state: SettingsStateV2, event: ConsentEventV2): SettingsReductionV2 = when (event) {
        ConsentEventV2.ConsentRequested -> onRequested(state)
        is ConsentEventV2.ConsentLoaded -> onLoaded(state, event.state)
        is ConsentEventV2.ConsentLoadFailed -> onLoadFailed(state, event.message)
        is ConsentEventV2.ConsentAnswerChanged -> onAnswer(state, event)
        is ConsentEventV2.ConsentSaveSucceeded -> onSaveSucceeded(state, event)
        is ConsentEventV2.ConsentSaveFailed -> onSaveFailed(state, event)
        ConsentEventV2.DismissConsentFeedback -> withConsent(state) { it.copy(feedback = null) }
    }

    private fun onRequested(state: SettingsStateV2): SettingsReductionV2 {
        val consent = state.consent
        if (consent.loaded || consent.loading) return state.reduction()
        return withConsent(
            state,
            SettingsEffectV2.LoadConsent,
        ) { it.copy(loading = true, loadError = null) }
    }

    private fun onLoaded(state: SettingsStateV2, consentState: ConsentState): SettingsReductionV2 =
        withConsent(state) {
            it.copy(state = consentState, loaded = true, loading = false, loadError = null)
        }

    private fun onLoadFailed(state: SettingsStateV2, message: String): SettingsReductionV2 =
        withConsent(state) {
            it.copy(loading = false, loadError = message)
        }

    private fun onAnswer(
        state: SettingsStateV2,
        event: ConsentEventV2.ConsentAnswerChanged,
    ): SettingsReductionV2 {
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
        return SettingsReductionV2(
            state.copy(
                consent = consent.copy(
                    pendingServiceId = service.id,
                    revision = revision,
                    feedback = null,
                ),
            ),
            listOf(
                SettingsEffectV2.SaveConsent(
                    service = service,
                    consented = event.consented,
                    revision = revision,
                ),
            ),
        )
    }

    private fun onSaveSucceeded(
        state: SettingsStateV2,
        event: ConsentEventV2.ConsentSaveSucceeded,
    ): SettingsReductionV2 = withConsent(state) {
        if (event.revision != it.revision) {
            // A newer answer is in flight; keep its pending marker, but the stored set is
            // still the truth this one confirmed.
            it.copy(state = event.state)
        } else {
            it.copy(
                state = event.state,
                pendingServiceId = null,
                feedback = SettingsFeedbackV2.Saved,
            )
        }
    }

    private fun onSaveFailed(
        state: SettingsStateV2,
        event: ConsentEventV2.ConsentSaveFailed,
    ): SettingsReductionV2 = withConsent(state) {
        if (event.revision != it.revision) {
            it
        } else {
            it.copy(
                pendingServiceId = null,
                feedback = SettingsFeedbackV2.Failed(
                    event.message ?: "第三方服务设置未保存",
                ),
            )
        }
    }

    private fun withConsent(
        state: SettingsStateV2,
        vararg effects: SettingsEffectV2,
        update: (SettingsConsentV2) -> SettingsConsentV2,
    ): SettingsReductionV2 {
        val next = update(state.consent)
        val nextState = if (next == state.consent) state else state.copy(consent = next)
        return SettingsReductionV2(nextState, effects.toList())
    }
}
