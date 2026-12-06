package ai.saniou.thread.v2.settings

import ai.saniou.thread.data.manager.CdnManager
import androidx.compose.runtime.Immutable

/** One selectable image host with the weight the source API reported. */
@Immutable
data class CdnHostV2(
    val url: String,
    val weight: Double,
    val isCurrent: Boolean,
)

/** The real per-source CDN view: official base, what the API published and what is in use. */
@Immutable
data class CdnDirectoryV2(
    val sourceId: String = "nmb",
    val sourceName: String = "NMB",
    val officialBase: String = CdnManager.OFFICIAL_BASE,
    val hosts: List<CdnHostV2> = emptyList(),
    val currentBase: String = CdnManager.OFFICIAL_BASE,
)

/** The persisted consent/pin triple; mirrors `CdnPolicy` in the data layer. */
@Immutable
data class CdnSettingsV2(
    val mirrorsConsented: Boolean = false,
    val asked: Boolean = false,
    val overrideBase: String = "",
)

/** Everything one load/save of the CDN slice answers. */
@Immutable
data class CdnPayloadV2(
    val directory: CdnDirectoryV2 = CdnDirectoryV2(),
    val settings: CdnSettingsV2 = CdnSettingsV2(),
)

/** Real result of fetching one CDN host; [statusCode] is the HTTP answer, never invented. */
@Immutable
data class CdnProbeOutcomeV2(
    val statusCode: Int?,
    val latencyMillis: Long,
    val message: String,
)

sealed interface CdnProbePhaseV2 {
    data object Idle : CdnProbePhaseV2
    data class Running(val url: String) : CdnProbePhaseV2
    data class Success(val url: String, val statusCode: Int, val latencyMillis: Long) : CdnProbePhaseV2
    data class Failure(val url: String, val message: String) : CdnProbePhaseV2
}

/**
 * CDN slice of Settings.
 *
 * [settings] is the persisted truth, [overrideDraft] the text being typed. Consent and host
 * selection save immediately (they are the decision), the free-text override needs a commit.
 * [probePhase] is the real result of fetching the selected host — a host that has never been
 * probed shows no health instead of a green dot nobody measured.
 */
@Immutable
data class CdnStateV2(
    val directory: CdnDirectoryV2 = CdnDirectoryV2(),
    val settings: CdnSettingsV2 = CdnSettingsV2(),
    val lastSaved: CdnSettingsV2 = CdnSettingsV2(),
    val overrideDraft: String = "",
    val revision: Long = 0L,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val loadError: String? = null,
    val feedback: SettingsFeedbackV2? = null,
    val probePhase: CdnProbePhaseV2 = CdnProbePhaseV2.Idle,
    val probeToken: Long = 0L,
) {
    val overrideError: String?
        get() = NetworkValidationV2.validateCdnHostBase(overrideDraft)

    val overrideDirty: Boolean
        get() = overrideDraft.trim() != settings.overrideBase

    val canSaveOverride: Boolean
        get() = loaded && overrideDirty && overrideError == null && !saving

    /** A never-answered prompt; an explicit decline keeps the section quiet. */
    val needsConsentPrompt: Boolean
        get() = !settings.asked && !settings.mirrorsConsented

    val controlsEnabled: Boolean
        get() = loaded && !saving
}

sealed interface CdnEventV2 : SettingsEventV2 {
    data object CdnRequested : CdnEventV2
    data class CdnLoaded(val payload: CdnPayloadV2) : CdnEventV2
    data class CdnFailed(val message: String) : CdnEventV2
    data class CdnConsentChanged(val consented: Boolean) : CdnEventV2
    data class CdnHostSelected(val url: String) : CdnEventV2
    data class CdnOverrideChanged(val value: String) : CdnEventV2
    data object CdnOverrideCommitted : CdnEventV2
    data class CdnProbeRequested(val url: String) : CdnEventV2
    data class CdnProbeSucceeded(
        val token: Long,
        val url: String,
        val statusCode: Int,
        val latencyMillis: Long,
    ) : CdnEventV2
    data class CdnProbeFailed(val token: Long, val url: String, val message: String) : CdnEventV2
    data class CdnSaveSucceeded(val revision: Long, val payload: CdnPayloadV2) : CdnEventV2
    data class CdnSaveFailed(val revision: Long, val message: String?) : CdnEventV2
    data object DismissCdnFeedback : CdnEventV2
}

/** Reducer for [CdnEventV2]; routed from [SettingsReducerV2] like the other slices. */
internal object SettingsNetworkCdnReducerV2 {

    fun reduce(state: SettingsStateV2, event: CdnEventV2): SettingsReductionV2 = when (event) {
        CdnEventV2.CdnRequested -> onRequested(state)
        is CdnEventV2.CdnLoaded -> onLoaded(state, event.payload)
        is CdnEventV2.CdnFailed -> state.reduction().copy(
            state = state.copy(cdn = state.cdn.copy(loading = false, loadError = event.message)),
        )
        is CdnEventV2.CdnConsentChanged -> save(
            state,
            state.cdn.settings.copy(mirrorsConsented = event.consented, asked = true),
        )
        is CdnEventV2.CdnHostSelected -> save(
            state,
            state.cdn.settings.copy(
                overrideBase = event.url.trim(),
                asked = true,
            ),
        )
        is CdnEventV2.CdnOverrideChanged -> withCdn(state) {
            it.copy(overrideDraft = event.value, feedback = null)
        }
        CdnEventV2.CdnOverrideCommitted -> onOverrideCommitted(state)
        is CdnEventV2.CdnProbeRequested -> onProbeRequested(state, event.url)
        is CdnEventV2.CdnProbeSucceeded -> onProbeSucceeded(state, event)
        is CdnEventV2.CdnProbeFailed -> onProbeFailed(state, event)
        is CdnEventV2.CdnSaveSucceeded -> onSaveSucceeded(state, event.revision, event.payload)
        is CdnEventV2.CdnSaveFailed -> onSaveFailed(state, event.revision, event.message)
        CdnEventV2.DismissCdnFeedback -> withCdn(state) { it.copy(feedback = null) }
    }

    private fun onRequested(state: SettingsStateV2): SettingsReductionV2 {
        val cdn = state.cdn
        if (cdn.loaded || cdn.loading) return state.reduction()
        return withCdn(state, SettingsEffectV2.LoadCdn) { it.copy(loading = true) }
    }

    private fun onLoaded(state: SettingsStateV2, payload: CdnPayloadV2): SettingsReductionV2 {
        val cdn = state.cdn
        if (cdn.saving) return withCdn(state) { it.copy(loading = false, loaded = true) }
        val firstLoad = !cdn.loaded
        return withCdn(state) {
            it.copy(
                directory = payload.directory,
                settings = payload.settings,
                lastSaved = payload.settings,
                overrideDraft = if (firstLoad || !it.overrideDirty) {
                    payload.settings.overrideBase
                } else {
                    it.overrideDraft
                },
                loading = false,
                loaded = true,
                loadError = null,
            )
        }
    }

    private fun onOverrideCommitted(state: SettingsStateV2): SettingsReductionV2 {
        val cdn = state.cdn
        cdn.overrideError?.let { error ->
            return withCdn(state) { it.copy(feedback = SettingsFeedbackV2.Failed(error)) }
        }
        if (!cdn.overrideDirty) return state.reduction()
        return save(state, cdn.settings.copy(overrideBase = cdn.overrideDraft.trim()))
    }

    private fun onProbeRequested(state: SettingsStateV2, url: String): SettingsReductionV2 {
        val cdn = state.cdn
        if (cdn.probePhase is CdnProbePhaseV2.Running) return state.reduction()
        if (NetworkValidationV2.validateCdnHostBase(url) != null) {
            return withCdn(state) {
                it.copy(probePhase = CdnProbePhaseV2.Failure(url, "地址不是可用的 https 主机"))
            }
        }
        val token = cdn.probeToken + 1
        return SettingsReductionV2(
            state.copy(
                cdn = cdn.copy(
                    probeToken = token,
                    probePhase = CdnProbePhaseV2.Running(url),
                    feedback = null,
                ),
            ),
            listOf(SettingsEffectV2.ProbeCdn(url, token)),
        )
    }

    private fun onProbeSucceeded(
        state: SettingsStateV2,
        event: CdnEventV2.CdnProbeSucceeded,
    ): SettingsReductionV2 {
        if (event.token != state.cdn.probeToken) return state.reduction()
        return withCdn(state) {
            it.copy(
                probePhase = CdnProbePhaseV2.Success(event.url, event.statusCode, event.latencyMillis),
            )
        }
    }

    private fun onProbeFailed(
        state: SettingsStateV2,
        event: CdnEventV2.CdnProbeFailed,
    ): SettingsReductionV2 {
        if (event.token != state.cdn.probeToken) return state.reduction()
        return withCdn(state) {
            it.copy(probePhase = CdnProbePhaseV2.Failure(event.url, event.message))
        }
    }

    private fun onSaveSucceeded(
        state: SettingsStateV2,
        revision: Long,
        payload: CdnPayloadV2,
    ): SettingsReductionV2 {
        val latest = revision == state.cdn.revision
        return withCdn(state) {
            it.copy(
                settings = if (latest) payload.settings else it.settings,
                // The engine applied a host when the save landed; the directory is the
                // adapter's re-read of the manager, so it is never a guess.
                directory = if (latest) payload.directory else it.directory,
                lastSaved = payload.settings,
                saving = if (latest) false else it.saving,
                feedback = if (latest) SettingsFeedbackV2.Saved else it.feedback,
            )
        }
    }

    private fun onSaveFailed(
        state: SettingsStateV2,
        revision: Long,
        message: String?,
    ): SettingsReductionV2 {
        if (revision != state.cdn.revision) return state.reduction()
        return withCdn(state) {
            it.copy(
                settings = it.lastSaved,
                saving = false,
                feedback = SettingsFeedbackV2.Failed(message ?: "CDN 设置未保存，已恢复上一次的值"),
            )
        }
    }

    private fun save(state: SettingsStateV2, next: CdnSettingsV2): SettingsReductionV2 {
        val cdn = state.cdn
        if (!cdn.loaded || next == cdn.settings) return state.reduction()
        val revision = cdn.revision + 1
        return SettingsReductionV2(
            state.copy(
                cdn = cdn.copy(settings = next, revision = revision, saving = true, feedback = null),
            ),
            listOf(SettingsEffectV2.SaveCdn(next, revision)),
        )
    }

    private fun withCdn(
        state: SettingsStateV2,
        vararg effects: SettingsEffectV2,
        update: (CdnStateV2) -> CdnStateV2,
    ): SettingsReductionV2 {
        val next = update(state.cdn)
        val nextState = if (next == state.cdn) state else state.copy(cdn = next)
        return SettingsReductionV2(nextState, effects.toList())
    }
}
