package ai.saniou.thread.v2.settings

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
class SettingsNetworkCdnReducerV2Test {

    private fun loadedCdn(
        settings: CdnSettingsV2 = CdnSettingsV2(),
        hosts: List<CdnHostV2> = testHosts,
        currentBase: String = CdnManagerOfficial,
    ): CdnStateV2 = CdnStateV2(
        directory = CdnDirectoryV2(
            hosts = hosts,
            currentBase = currentBase,
        ),
        settings = settings,
        lastSaved = settings,
        overrideDraft = settings.overrideBase,
        loaded = true,
    )

    private fun stateWith(cdn: CdnStateV2): SettingsStateV2 =
        loadedSettingsState().copy(cdn = cdn)

    private fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        SettingsReducerV2.reduce(state, event)

    @Test
    fun acceptingTheMirrorPromptSavesConsentAndAskedTogether() {
        val reduction = reduce(stateWith(loadedCdn()), CdnEventV2.CdnConsentChanged(true))

        val effect = assertIs<SettingsEffectV2.SaveCdn>(reduction.effects.single())
        assertTrue(effect.settings.mirrorsConsented)
        assertTrue(effect.settings.asked, "an answered prompt must not be asked again")
    }

    @Test
    fun decliningRecordsTheAnswerWithoutEnablingMirrors() {
        val reduction = reduce(stateWith(loadedCdn()), CdnEventV2.CdnConsentChanged(false))

        val effect = assertIs<SettingsEffectV2.SaveCdn>(reduction.effects.single())
        assertFalse(effect.settings.mirrorsConsented)
        assertTrue(effect.settings.asked)
    }

    @Test
    fun pickingAHostPinsItAndPickingOfficialClearsThePin() {
        val consented = loadedCdn(CdnSettingsV2(mirrorsConsented = true, asked = true))
        val pinned = reduce(
            stateWith(consented),
            CdnEventV2.CdnHostSelected("https://best-mirror.test"),
        )
        assertEquals(
            "https://best-mirror.test",
            assertIs<SettingsEffectV2.SaveCdn>(pinned.effects.single()).settings.overrideBase,
        )

        val pinnedState = reduce(
            stateWith(consented),
            CdnEventV2.CdnHostSelected("https://best-mirror.test"),
        ).state
        val unpinned = reduce(
            pinnedState,
            CdnEventV2.CdnHostSelected(""),
        )
        assertEquals(
            "",
            assertIs<SettingsEffectV2.SaveCdn>(unpinned.effects.single()).settings.overrideBase,
        )
    }

    @Test
    fun anInvalidOverrideIsReportedWithoutSaving() {
        val typed = reduce(
            stateWith(loadedCdn()),
            CdnEventV2.CdnOverrideChanged("http://insecure.test"),
        )
        assertEquals("地址必须以 https:// 开头", typed.state.cdn.overrideError)

        val committed = reduce(typed.state, CdnEventV2.CdnOverrideCommitted)

        assertTrue(committed.effects.isEmpty())
        assertIs<SettingsFeedbackV2.Failed>(committed.state.cdn.feedback)
    }

    @Test
    fun aValidOverrideIsSavedOnCommit() {
        val typed = reduce(
            stateWith(loadedCdn()),
            CdnEventV2.CdnOverrideChanged("https://pinned.test"),
        )
        val committed = reduce(typed.state, CdnEventV2.CdnOverrideCommitted)

        val effect = assertIs<SettingsEffectV2.SaveCdn>(committed.effects.single())
        assertEquals("https://pinned.test", effect.settings.overrideBase)
    }

    @Test
    fun aProbeReportsTheRealStatusAndADifferentTokenIsIgnored() {
        val requested = reduce(
            stateWith(loadedCdn()),
            CdnEventV2.CdnProbeRequested("https://image.nmb.best"),
        )
        val effect = assertIs<SettingsEffectV2.ProbeCdn>(requested.effects.single())

        val stale = reduce(
            requested.state,
            CdnEventV2.CdnProbeSucceeded(999, effect.url, 500, 1),
        )
        assertIs<CdnProbePhaseV2.Running>(stale.state.cdn.probePhase)

        val answered = reduce(
            requested.state,
            CdnEventV2.CdnProbeSucceeded(effect.token, effect.url, 200, 31),
        )
        val phase = assertIs<CdnProbePhaseV2.Success>(answered.state.cdn.probePhase)
        assertEquals(200, phase.statusCode)
        assertEquals(31, phase.latencyMillis)
    }

    @Test
    fun aFailedProbeShowsTheTransportMessage() {
        val requested = reduce(
            stateWith(loadedCdn()),
            CdnEventV2.CdnProbeRequested("https://image.nmb.best"),
        )
        val token = assertIs<SettingsEffectV2.ProbeCdn>(requested.effects.single()).token

        val failed = reduce(
            requested.state,
            CdnEventV2.CdnProbeFailed(token, "https://image.nmb.best", "ConnectException: refused"),
        )

        val phase = assertIs<CdnProbePhaseV2.Failure>(failed.state.cdn.probePhase)
        assertTrue(phase.message.contains("refused"))
    }

    @Test
    fun aSavedPayloadReplacesTheDirectorySoTheUiNeverGuessesTheBase() {
        val saving = reduce(
            stateWith(loadedCdn(CdnSettingsV2(asked = true))),
            CdnEventV2.CdnConsentChanged(true),
        )
        val effect = assertIs<SettingsEffectV2.SaveCdn>(saving.effects.single())

        val payload = CdnPayloadV2(
            directory = CdnDirectoryV2(
                hosts = testHosts,
                currentBase = "https://best-mirror.test",
            ),
            settings = CdnSettingsV2(mirrorsConsented = true, asked = true),
        )
        val landed = SettingsReducerV2.reduce(
            saving.state,
            CdnEventV2.CdnSaveSucceeded(effect.revision, payload),
        )

        assertEquals("https://best-mirror.test", landed.state.cdn.directory.currentBase)
        assertFalse(landed.state.cdn.saving)
    }

    @Test
    fun aFailedSaveRollsBackToTheLastConfirmedSettings() {
        val saved = reduce(
            stateWith(loadedCdn(CdnSettingsV2(mirrorsConsented = false, asked = false))),
            CdnEventV2.CdnConsentChanged(true),
        ).state
        val revision = saved.cdn.revision

        val failed = SettingsReducerV2.reduce(
            saved,
            CdnEventV2.CdnSaveFailed(revision, "写入失败"),
        )

        assertFalse(failed.state.cdn.settings.mirrorsConsented)
        assertFalse(failed.state.cdn.saving)
        assertIs<SettingsFeedbackV2.Failed>(failed.state.cdn.feedback)
    }

    @Test
    fun thePromptIsOnlyNeededBeforeTheQuestionWasAnswered() {
        assertTrue(loadedCdn().needsConsentPrompt)
        assertFalse(loadedCdn(CdnSettingsV2(asked = true)).needsConsentPrompt)
        assertFalse(
            loadedCdn(CdnSettingsV2(mirrorsConsented = true, asked = true)).needsConsentPrompt,
        )
    }

    private companion object {
        const val CdnManagerOfficial = "https://image.nmb.best"
    }
}

internal val testHosts: List<CdnHostV2> = listOf(
    CdnHostV2(url = "https://small-mirror.test", weight = 0.1, isCurrent = false),
    CdnHostV2(url = "https://best-mirror.test", weight = 0.9, isCurrent = false),
)
