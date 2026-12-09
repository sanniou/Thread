package ai.saniou.thread.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The consent gate is the row the audit called "missing": mirrors must not be used before an
 * explicit yes, and every save has to reach the loader. These are reducer-level assertions on
 * that contract (the UI smoke test proves the controls dispatch them).
 */
class SettingsNetworkCdnReducerTest {

    private fun loadedCdn(
        settings: CdnSettings = CdnSettings(),
        hosts: List<CdnHost> = testHosts,
        currentBase: String = CdnManagerOfficial,
    ): CdnState = CdnState(
        directory = CdnDirectory(
            hosts = hosts,
            currentBase = currentBase,
        ),
        settings = settings,
        lastSaved = settings,
        overrideDraft = settings.overrideBase,
        loaded = true,
    )

    private fun stateWith(cdn: CdnState): SettingsState =
        loadedSettingsState().copy(cdn = cdn)

    private fun reduce(state: SettingsState, event: SettingsEvent): SettingsReduction =
        SettingsReducer.reduce(state, event)

    @Test
    fun acceptingTheMirrorPromptSavesConsentAndAskedTogether() {
        val reduction = reduce(stateWith(loadedCdn()), CdnEvent.CdnConsentChanged(true))

        val effect = assertIs<SettingsEffect.SaveCdn>(reduction.effects.single())
        assertTrue(effect.settings.mirrorsConsented)
        assertTrue(effect.settings.asked, "an answered prompt must not be asked again")
    }

    @Test
    fun decliningRecordsTheAnswerWithoutEnablingMirrors() {
        val reduction = reduce(stateWith(loadedCdn()), CdnEvent.CdnConsentChanged(false))

        val effect = assertIs<SettingsEffect.SaveCdn>(reduction.effects.single())
        assertFalse(effect.settings.mirrorsConsented)
        assertTrue(effect.settings.asked)
    }

    @Test
    fun pickingAHostPinsItAndPickingOfficialClearsThePin() {
        val consented = loadedCdn(CdnSettings(mirrorsConsented = true, asked = true))
        val pinned = reduce(
            stateWith(consented),
            CdnEvent.CdnHostSelected("https://best-mirror.test"),
        )
        assertEquals(
            "https://best-mirror.test",
            assertIs<SettingsEffect.SaveCdn>(pinned.effects.single()).settings.overrideBase,
        )

        val pinnedState = reduce(
            stateWith(consented),
            CdnEvent.CdnHostSelected("https://best-mirror.test"),
        ).state
        val unpinned = reduce(
            pinnedState,
            CdnEvent.CdnHostSelected(""),
        )
        assertEquals(
            "",
            assertIs<SettingsEffect.SaveCdn>(unpinned.effects.single()).settings.overrideBase,
        )
    }

    @Test
    fun anInvalidOverrideIsReportedWithoutSaving() {
        val typed = reduce(
            stateWith(loadedCdn()),
            CdnEvent.CdnOverrideChanged("http://insecure.test"),
        )
        assertEquals("地址必须以 https:// 开头", typed.state.cdn.overrideError)

        val committed = reduce(typed.state, CdnEvent.CdnOverrideCommitted)

        assertTrue(committed.effects.isEmpty())
        assertIs<SettingsFeedback.Failed>(committed.state.cdn.feedback)
    }

    @Test
    fun aValidOverrideIsSavedOnCommit() {
        val typed = reduce(
            stateWith(loadedCdn()),
            CdnEvent.CdnOverrideChanged("https://pinned.test"),
        )
        val committed = reduce(typed.state, CdnEvent.CdnOverrideCommitted)

        val effect = assertIs<SettingsEffect.SaveCdn>(committed.effects.single())
        assertEquals("https://pinned.test", effect.settings.overrideBase)
    }

    @Test
    fun aProbeReportsTheRealStatusAndADifferentTokenIsIgnored() {
        val requested = reduce(
            stateWith(loadedCdn()),
            CdnEvent.CdnProbeRequested("https://image.nmb.best"),
        )
        val effect = assertIs<SettingsEffect.ProbeCdn>(requested.effects.single())

        val stale = reduce(
            requested.state,
            CdnEvent.CdnProbeSucceeded(999, effect.url, 500, 1),
        )
        assertIs<CdnProbePhase.Running>(stale.state.cdn.probePhase)

        val answered = reduce(
            requested.state,
            CdnEvent.CdnProbeSucceeded(effect.token, effect.url, 200, 31),
        )
        val phase = assertIs<CdnProbePhase.Success>(answered.state.cdn.probePhase)
        assertEquals(200, phase.statusCode)
        assertEquals(31, phase.latencyMillis)
    }

    @Test
    fun aFailedProbeShowsTheTransportMessage() {
        val requested = reduce(
            stateWith(loadedCdn()),
            CdnEvent.CdnProbeRequested("https://image.nmb.best"),
        )
        val token = assertIs<SettingsEffect.ProbeCdn>(requested.effects.single()).token

        val failed = reduce(
            requested.state,
            CdnEvent.CdnProbeFailed(token, "https://image.nmb.best", "ConnectException: refused"),
        )

        val phase = assertIs<CdnProbePhase.Failure>(failed.state.cdn.probePhase)
        assertTrue(phase.message.contains("refused"))
    }

    @Test
    fun aSavedPayloadReplacesTheDirectorySoTheUiNeverGuessesTheBase() {
        val saving = reduce(
            stateWith(loadedCdn(CdnSettings(asked = true))),
            CdnEvent.CdnConsentChanged(true),
        )
        val effect = assertIs<SettingsEffect.SaveCdn>(saving.effects.single())

        val payload = CdnPayload(
            directory = CdnDirectory(
                hosts = testHosts,
                currentBase = "https://best-mirror.test",
            ),
            settings = CdnSettings(mirrorsConsented = true, asked = true),
        )
        val landed = SettingsReducer.reduce(
            saving.state,
            CdnEvent.CdnSaveSucceeded(effect.revision, payload),
        )

        assertEquals("https://best-mirror.test", landed.state.cdn.directory.currentBase)
        assertFalse(landed.state.cdn.saving)
    }

    @Test
    fun aFailedSaveRollsBackToTheLastConfirmedSettings() {
        val saved = reduce(
            stateWith(loadedCdn(CdnSettings(mirrorsConsented = false, asked = false))),
            CdnEvent.CdnConsentChanged(true),
        ).state
        val revision = saved.cdn.revision

        val failed = SettingsReducer.reduce(
            saved,
            CdnEvent.CdnSaveFailed(revision, "写入失败"),
        )

        assertFalse(failed.state.cdn.settings.mirrorsConsented)
        assertFalse(failed.state.cdn.saving)
        assertIs<SettingsFeedback.Failed>(failed.state.cdn.feedback)
    }

    @Test
    fun thePromptIsOnlyNeededBeforeTheQuestionWasAnswered() {
        assertTrue(loadedCdn().needsConsentPrompt)
        assertFalse(loadedCdn(CdnSettings(asked = true)).needsConsentPrompt)
        assertFalse(
            loadedCdn(CdnSettings(mirrorsConsented = true, asked = true)).needsConsentPrompt,
        )
    }

    private companion object {
        const val CdnManagerOfficial = "https://image.nmb.best"
    }
}

internal val testHosts: List<CdnHost> = listOf(
    CdnHost(url = "https://small-mirror.test", weight = 0.1, isCurrent = false),
    CdnHost(url = "https://best-mirror.test", weight = 0.9, isCurrent = false),
)
