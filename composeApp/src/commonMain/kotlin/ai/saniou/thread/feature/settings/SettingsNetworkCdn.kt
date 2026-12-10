package ai.saniou.thread.feature.settings

import ai.saniou.thread.data.manager.CdnManager
import androidx.compose.runtime.Immutable

/** One selectable image host with the weight the source API reported. */
@Immutable
data class CdnHost(
    val url: String,
    val weight: Double,
    val isCurrent: Boolean,
)

/** The real per-source CDN view: official base, what the API published and what is in use. */
@Immutable
data class CdnDirectory(
    val sourceId: String = "nmb",
    val sourceName: String = "NMB",
    val officialBase: String = CdnManager.OFFICIAL_BASE,
    val hosts: List<CdnHost> = emptyList(),
    val currentBase: String = CdnManager.OFFICIAL_BASE,
)

/** The persisted consent/pin settings; mirrors `CdnPolicy` in the data layer. */
@Immutable
data class CdnSettings(
    val mirrorsConsented: Boolean = false,
    val asked: Boolean = false,
    val overrideBase: String = "",
    /**
     * Independent host for NMB reference/content HTML fetches.
     *
     * Blank keeps the default ref host; this field never changes image or JSON API hosts.
     */
    val refOverrideBase: String = "",
)

/** Everything one load/save of the CDN slice answers. */
@Immutable
data class CdnPayload(
    val directory: CdnDirectory = CdnDirectory(),
    val settings: CdnSettings = CdnSettings(),
)

/** Real result of fetching one CDN host; [statusCode] is the HTTP answer, never invented. */
@Immutable
data class CdnProbeOutcome(
    val statusCode: Int?,
    val latencyMillis: Long,
    val message: String,
)

sealed interface CdnProbePhase {
    data object Idle : CdnProbePhase
    data class Running(val url: String) : CdnProbePhase
    data class Success(val url: String, val statusCode: Int, val latencyMillis: Long) : CdnProbePhase
    data class Failure(val url: String, val message: String) : CdnProbePhase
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
data class CdnState(
    val directory: CdnDirectory = CdnDirectory(),
    val settings: CdnSettings = CdnSettings(),
    val lastSaved: CdnSettings = CdnSettings(),
    val overrideDraft: String = "",
    val refDraft: String = "",
    val revision: Long = 0L,
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val loadError: String? = null,
    val feedback: SettingsFeedback? = null,
    val probePhase: CdnProbePhase = CdnProbePhase.Idle,
    val probeToken: Long = 0L,
) {
    val overrideError: String?
        get() = NetworkValidation.validateCdnHostBase(overrideDraft)

    val overrideDirty: Boolean
        get() = overrideDraft.trim() != settings.overrideBase

    val refError: String?
        get() = NetworkValidation.validateCdnHostBase(refDraft)

    val refDirty: Boolean
        get() = refDraft.trim() != settings.refOverrideBase

    val canSaveRef: Boolean
        get() = loaded && refDirty && refError == null && !saving

    val canSaveOverride: Boolean
        get() = loaded && overrideDirty && overrideError == null && !saving

    /** A never-answered prompt; an explicit decline keeps the section quiet. */
    val needsConsentPrompt: Boolean
        get() = !settings.asked && !settings.mirrorsConsented

    val controlsEnabled: Boolean
        get() = loaded && !saving
}

sealed interface CdnEvent : SettingsEvent {
    data object CdnRequested : CdnEvent
    data class CdnLoaded(val payload: CdnPayload) : CdnEvent
    data class CdnFailed(val message: String) : CdnEvent
    data class CdnConsentChanged(val consented: Boolean) : CdnEvent
    data class CdnHostSelected(val url: String) : CdnEvent
    data class CdnOverrideChanged(val value: String) : CdnEvent
    data object CdnOverrideCommitted : CdnEvent
    data class CdnRefOverrideChanged(val value: String) : CdnEvent
    data object CdnRefOverrideCommitted : CdnEvent
    data class CdnProbeRequested(val url: String) : CdnEvent
    data class CdnProbeSucceeded(
        val token: Long,
        val url: String,
        val statusCode: Int,
        val latencyMillis: Long,
    ) : CdnEvent
    data class CdnProbeFailed(val token: Long, val url: String, val message: String) : CdnEvent
    data class CdnSaveSucceeded(val revision: Long, val payload: CdnPayload) : CdnEvent
    data class CdnSaveFailed(val revision: Long, val message: String?) : CdnEvent
    data object DismissCdnFeedback : CdnEvent
}

/** Reducer for [CdnEvent]; routed from [SettingsReducer] like the other slices. */
internal object SettingsNetworkCdnReducer {

    fun reduce(state: SettingsState, event: CdnEvent): SettingsReduction = when (event) {
        CdnEvent.CdnRequested -> onRequested(state)
        is CdnEvent.CdnLoaded -> onLoaded(state, event.payload)
        is CdnEvent.CdnFailed -> state.reduction().copy(
            state = state.copy(cdn = state.cdn.copy(loading = false, loadError = event.message)),
        )
        is CdnEvent.CdnConsentChanged -> save(
            state,
            state.cdn.settings.copy(mirrorsConsented = event.consented, asked = true),
        )
        is CdnEvent.CdnHostSelected -> save(
            state,
            state.cdn.settings.copy(
                overrideBase = event.url.trim(),
                asked = true,
            ),
        )
        is CdnEvent.CdnOverrideChanged -> withCdn(state) {
            it.copy(overrideDraft = event.value, feedback = null)
        }
        CdnEvent.CdnOverrideCommitted -> onOverrideCommitted(state)
        is CdnEvent.CdnRefOverrideChanged -> withCdn(state) {
            it.copy(refDraft = event.value, feedback = null)
        }
        CdnEvent.CdnRefOverrideCommitted -> onRefOverrideCommitted(state)
        is CdnEvent.CdnProbeRequested -> onProbeRequested(state, event.url)
        is CdnEvent.CdnProbeSucceeded -> onProbeSucceeded(state, event)
        is CdnEvent.CdnProbeFailed -> onProbeFailed(state, event)
        is CdnEvent.CdnSaveSucceeded -> onSaveSucceeded(state, event.revision, event.payload)
        is CdnEvent.CdnSaveFailed -> onSaveFailed(state, event.revision, event.message)
        CdnEvent.DismissCdnFeedback -> withCdn(state) { it.copy(feedback = null) }
    }

    private fun onRequested(state: SettingsState): SettingsReduction {
        val cdn = state.cdn
        if (cdn.loaded || cdn.loading) return state.reduction()
        return withCdn(state, SettingsEffect.LoadCdn) { it.copy(loading = true) }
    }

    private fun onLoaded(state: SettingsState, payload: CdnPayload): SettingsReduction {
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
                refDraft = if (firstLoad || !it.refDirty) {
                    payload.settings.refOverrideBase
                } else {
                    it.refDraft
                },
                loading = false,
                loaded = true,
                loadError = null,
            )
        }
    }

    private fun onOverrideCommitted(state: SettingsState): SettingsReduction {
        val cdn = state.cdn
        cdn.overrideError?.let { error ->
            return withCdn(state) { it.copy(feedback = SettingsFeedback.Failed(error)) }
        }
        if (!cdn.overrideDirty) return state.reduction()
        return save(state, cdn.settings.copy(overrideBase = cdn.overrideDraft.trim()))
    }

    private fun onRefOverrideCommitted(state: SettingsState): SettingsReduction {
        val cdn = state.cdn
        cdn.refError?.let { error ->
            return withCdn(state) { it.copy(feedback = SettingsFeedback.Failed(error)) }
        }
        if (!cdn.refDirty) return state.reduction()
        return save(state, cdn.settings.copy(refOverrideBase = cdn.refDraft.trim()))
    }

    private fun onProbeRequested(state: SettingsState, url: String): SettingsReduction {
        val cdn = state.cdn
        if (cdn.probePhase is CdnProbePhase.Running) return state.reduction()
        if (NetworkValidation.validateCdnHostBase(url) != null) {
            return withCdn(state) {
                it.copy(probePhase = CdnProbePhase.Failure(url, "地址不是可用的 https 主机"))
            }
        }
        val token = cdn.probeToken + 1
        return SettingsReduction(
            state.copy(
                cdn = cdn.copy(
                    probeToken = token,
                    probePhase = CdnProbePhase.Running(url),
                    feedback = null,
                ),
            ),
            listOf(SettingsEffect.ProbeCdn(url, token)),
        )
    }

    private fun onProbeSucceeded(
        state: SettingsState,
        event: CdnEvent.CdnProbeSucceeded,
    ): SettingsReduction {
        if (event.token != state.cdn.probeToken) return state.reduction()
        return withCdn(state) {
            it.copy(
                probePhase = CdnProbePhase.Success(event.url, event.statusCode, event.latencyMillis),
            )
        }
    }

    private fun onProbeFailed(
        state: SettingsState,
        event: CdnEvent.CdnProbeFailed,
    ): SettingsReduction {
        if (event.token != state.cdn.probeToken) return state.reduction()
        return withCdn(state) {
            it.copy(probePhase = CdnProbePhase.Failure(event.url, event.message))
        }
    }

    private fun onSaveSucceeded(
        state: SettingsState,
        revision: Long,
        payload: CdnPayload,
    ): SettingsReduction {
        val latest = revision == state.cdn.revision
        return withCdn(state) {
            it.copy(
                settings = if (latest) payload.settings else it.settings,
                // The engine applied a host when the save landed; the directory is the
                // adapter's re-read of the manager, so it is never a guess.
                directory = if (latest) payload.directory else it.directory,
                lastSaved = payload.settings,
                saving = if (latest) false else it.saving,
                feedback = if (latest) SettingsFeedback.Saved else it.feedback,
            )
        }
    }

    private fun onSaveFailed(
        state: SettingsState,
        revision: Long,
        message: String?,
    ): SettingsReduction {
        if (revision != state.cdn.revision) return state.reduction()
        return withCdn(state) {
            it.copy(
                settings = it.lastSaved,
                saving = false,
                feedback = SettingsFeedback.Failed(message ?: "CDN 设置未保存，已恢复上一次的值"),
            )
        }
    }

    private fun save(state: SettingsState, next: CdnSettings): SettingsReduction {
        val cdn = state.cdn
        if (!cdn.loaded || next == cdn.settings) return state.reduction()
        val revision = cdn.revision + 1
        return SettingsReduction(
            state.copy(
                cdn = cdn.copy(settings = next, revision = revision, saving = true, feedback = null),
            ),
            listOf(SettingsEffect.SaveCdn(next, revision)),
        )
    }

    private fun withCdn(
        state: SettingsState,
        vararg effects: SettingsEffect,
        update: (CdnState) -> CdnState,
    ): SettingsReduction {
        val next = update(state.cdn)
        val nextState = if (next == state.cdn) state else state.copy(cdn = next)
        return SettingsReduction(nextState, effects.toList())
    }
}
