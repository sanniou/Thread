package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.content.BodyEmojiSizeV2
import ai.saniou.coreui.v2.theme.ThreadAccentV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadFontFamilyV2
import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceFont
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.domain.model.settings.NestedTreeDefault
import ai.saniou.thread.domain.model.settings.PostEmojiSize
import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsReducerV2Test {

    private fun reduce(
        state: SettingsStateV2,
        event: SettingsEventV2,
    ): SettingsReductionV2 = SettingsReducerV2.reduce(state, event)

    @Test
    fun aRefusedExternalLinkIsShownInsteadOfSwallowed() {
        val failed = reduce(
            loadedSettingsState(),
            SettingsEventV2.ExternalOpenFailed("没有已注册的浏览器"),
        )

        val feedback = assertIs<SettingsFeedbackV2.Failed>(failed.state.feedback)
        assertTrue(feedback.message.contains("没有已注册的浏览器"))
        assertTrue(feedback.isError)
        assertTrue(failed.effects.isEmpty())
    }

    @Test
    fun themeSelectionIsOptimisticAndSavesAmoledAsAmoled() {
        val reduction = reduce(loadedSettingsState(), SettingsEventV2.ThemeSelected(ThemeChoiceV2.Amoled))

        assertEquals(ThemeChoiceV2.Amoled, reduction.state.themeSelection)
        assertTrue(reduction.state.saving)
        assertEquals(1L, reduction.state.revision)
        val effect = assertIs<SettingsEffectV2.Save>(reduction.effects.single())
        assertEquals(ThemeMode.AMOLED, effect.preferences.themeMode)
        assertEquals(ThemeChoiceV2.Amoled, effect.themeSelection)
    }

    @Test
    fun fontAndAccentSelectionsPersistTheDomainValue() {
        val font = reduce(
            loadedSettingsState(),
            SettingsEventV2.FontFamilySelected(ThreadFontFamilyV2.Serif),
        )
        assertEquals(ThreadFontFamilyV2.Serif, font.state.appearance.fontFamily)
        val fontSave = assertIs<SettingsEffectV2.Save>(font.effects.single())
        assertEquals(InterfaceFont.SERIF, fontSave.preferences.fontFamily)

        val accent = reduce(
            font.state,
            SettingsEventV2.AccentSelected(ThreadAccentV2.Teal),
        )
        assertEquals(ThreadAccentV2.Teal, accent.state.appearance.accent)
        val accentSave = assertIs<SettingsEffectV2.Save>(accent.effects.single())
        assertEquals(AccentScheme.TEAL, accentSave.preferences.accent)
        // The appearance edit must not disturb the other persisted choices.
        assertEquals(InterfaceFont.SERIF, accentSave.preferences.fontFamily)
    }

    @Test
    fun reselectingTheCurrentFontOrAccentDoesNotWriteAgain() {
        val state = loadedSettingsState()
        assertTrue(
            reduce(state, SettingsEventV2.FontFamilySelected(ThreadFontFamilyV2.System))
                .effects.isEmpty(),
        )
        assertTrue(
            reduce(state, SettingsEventV2.AccentSelected(ThreadAccentV2.Default))
                .effects.isEmpty(),
        )
    }

    @Test
    fun savedEventClearsTheSavingFlagAndShowsConfirmation() {
        val pending = reduce(
            loadedSettingsState(),
            SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite),
        ).state
        val saved = SettingsSnapshotV2(DarkPreferences, ThemeChoiceV2.Graphite)

        val reduction = reduce(pending, SettingsEventV2.SaveSucceeded(pending.revision, saved))

        assertFalse(reduction.state.saving)
        assertNull(reduction.state.feedback?.takeIf { it.isError })
        assertEquals(SettingsFeedbackV2.Saved, reduction.state.feedback)
        assertEquals(saved, reduction.state.lastSaved)
    }

    @Test
    fun failedSaveRollsBackToTheLastConfirmedSnapshot() {
        val initial = loadedSettingsState()
        val pending = reduce(initial, SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite)).state

        val reduction = reduce(
            pending,
            SettingsEventV2.SaveFailed(pending.revision, "磁盘已满"),
        )

        assertEquals(initial.preferences, reduction.state.preferences)
        assertEquals(ThemeChoiceV2.System, reduction.state.themeSelection)
        assertFalse(reduction.state.saving)
        assertEquals(SettingsFeedbackV2.Failed("磁盘已满"), reduction.state.feedback)
    }

    @Test
    fun successThenLaterFailureRollsBackToTheSuccessfulSnapshot() {
        val first = reduce(
            loadedSettingsState(),
            SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite),
        )
        val firstSaved = SettingsSnapshotV2(DarkPreferences, ThemeChoiceV2.Graphite)
        val confirmed = reduce(
            first.state,
            SettingsEventV2.SaveSucceeded(first.state.revision, firstSaved),
        ).state

        val second = reduce(
            confirmed,
            SettingsEventV2.DensitySelected(ThreadDensityV2.Spacious),
        ).state
        val rolledBack = reduce(
            second,
            SettingsEventV2.SaveFailed(second.revision, null),
        ).state

        assertEquals(DarkPreferences, rolledBack.preferences)
        assertEquals(ThemeChoiceV2.Graphite, rolledBack.themeSelection)
        assertEquals(
            SettingsFeedbackV2.Failed("设置未保存，已恢复上一次的值"),
            rolledBack.feedback,
        )
    }

    @Test
    fun staleFailureDoesNotUndoNewerOptimisticEdits() {
        val first = reduce(
            loadedSettingsState(),
            SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite),
        ).state
        val second = reduce(
            first,
            SettingsEventV2.FontScaleStep(1),
        ).state

        val reduction = reduce(second, SettingsEventV2.SaveFailed(first.revision, "old"))

        assertEquals(second, reduction.state)
        assertNull(reduction.state.feedback)
    }

    @Test
    fun resetRequiresConfirmationAndRestoresDefaultsOptimistically() {
        val dark = loadedSettingsState(DarkPreferences)
        val requested = reduce(dark, SettingsEventV2.RequestReset).state
        assertTrue(requested.showResetConfirm)
        val cancelled = reduce(requested, SettingsEventV2.CancelReset).state
        assertFalse(cancelled.showResetConfirm)

        val confirmed = reduce(requested, SettingsEventV2.ConfirmReset)
        assertFalse(confirmed.state.showResetConfirm)
        assertEquals(AppearancePreferences(), confirmed.state.preferences)
        assertEquals(ThemeChoiceV2.System, confirmed.state.themeSelection)
        assertTrue(confirmed.state.saving)
        val effect = assertIs<SettingsEffectV2.Reset>(confirmed.effects.single())
        assertEquals(AppearancePreferences(), effect.preferences)

        val done = reduce(
            confirmed.state,
            SettingsEventV2.ResetSucceeded(confirmed.state.revision, confirmed.state.lastSaved),
        )
        assertEquals(SettingsFeedbackV2.Reset, done.state.feedback)
    }

    @Test
    fun failedResetKeepsTheLastConfirmedAppearance() {
        val dark = loadedSettingsState(DarkPreferences)
        val pending = reduce(
            reduce(dark, SettingsEventV2.RequestReset).state,
            SettingsEventV2.ConfirmReset,
        ).state

        val rolledBack = reduce(
            pending,
            SettingsEventV2.ResetFailed(pending.revision, "重置失败"),
        ).state

        assertEquals(DarkPreferences, rolledBack.preferences)
        assertEquals(ThemeChoiceV2.Graphite, rolledBack.themeSelection)
        assertEquals(SettingsFeedbackV2.Failed("重置失败"), rolledBack.feedback)
    }

    @Test
    fun sourcesRequestLoadsOnceAndPopulatesTheRealList() {
        val requested = reduce(loadedSettingsState(), SettingsEventV2.SourcesRequested)
        assertTrue(requested.state.sourcesLoading)
        assertEquals(listOf(SettingsEffectV2.LoadSources), requested.effects)

        val duplicate = reduce(requested.state, SettingsEventV2.SourcesRequested)
        assertTrue(duplicate.effects.isEmpty())

        val loaded = reduce(requested.state, SettingsEventV2.SourcesLoaded(testSettingsSources))
        assertFalse(loaded.state.sourcesLoading)
        assertTrue(loaded.state.sourcesLoaded)
        assertEquals(testSettingsSources, loaded.state.sources)
        assertNull(loaded.state.sourceError)
    }

    @Test
    fun sourcesErrorStaysReadableAndDoesNotInventRows() {
        val requested = reduce(loadedSettingsState(), SettingsEventV2.SourcesRequested).state
        val failed = reduce(requested, SettingsEventV2.SourcesFailed("目录不可用")).state

        assertEquals("目录不可用", failed.sourceError)
        assertTrue(failed.sources.isEmpty())
        assertTrue(failed.sourcesLoaded)
    }

    @Test
    fun loadedAmoledPreferencesKeepTheAmoledSelection() {
        val amoled = loadedSettingsState(
            AppearancePreferences(themeMode = ThemeMode.AMOLED),
            ThemeChoiceV2.Amoled,
        )
        val reduction = reduce(
            amoled,
            SettingsEventV2.PreferencesLoaded(AppearancePreferences(themeMode = ThemeMode.AMOLED)),
        )

        assertEquals(ThemeChoiceV2.Amoled, reduction.state.themeSelection)
        assertEquals(ThemeMode.AMOLED, reduction.state.preferences.themeMode)
    }

    @Test
    fun loadedDarkPreferencesResolveToGraphite() {
        val reduction = reduce(
            loadedSettingsState(theme = ThemeChoiceV2.Amoled),
            SettingsEventV2.PreferencesLoaded(DarkPreferences),
        )

        assertEquals(ThemeChoiceV2.Graphite, reduction.state.themeSelection)
        assertEquals(DarkPreferences, reduction.state.preferences)
    }

    @Test
    fun emissionDuringSaveDoesNotOverwriteTheOptimisticValue() {
        val pending = reduce(
            loadedSettingsState(),
            SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite),
        ).state
        val reduction = reduce(pending, SettingsEventV2.PreferencesLoaded(AppearancePreferences()))

        assertEquals(ThemeChoiceV2.Graphite, reduction.state.themeSelection)
        assertTrue(reduction.state.saving)
    }

    @Test
    fun steppersClampAtTheirBoundsAndStopEmittingSaves() {
        val maxWidth = loadedSettingsState(
            AppearancePreferences(readerWidthDp = 1_080, readerLineHeight = 2.2f, fontScale = 1.4f),
        )
        assertTrue(reduce(maxWidth, SettingsEventV2.ReaderWidthStep(1)).effects.isEmpty())
        assertTrue(reduce(maxWidth, SettingsEventV2.ReaderLineHeightStep(1)).effects.isEmpty())
        assertTrue(reduce(maxWidth, SettingsEventV2.FontScaleStep(1)).effects.isEmpty())

        val minWidth = loadedSettingsState(
            AppearancePreferences(readerWidthDp = 520, readerLineHeight = 1.2f, fontScale = 0.85f),
        )
        assertTrue(reduce(minWidth, SettingsEventV2.ReaderWidthStep(-1)).effects.isEmpty())
        assertTrue(reduce(minWidth, SettingsEventV2.ReaderLineHeightStep(-1)).effects.isEmpty())
        assertTrue(reduce(minWidth, SettingsEventV2.FontScaleStep(-1)).effects.isEmpty())

        val wider = reduce(minWidth, SettingsEventV2.ReaderWidthStep(1)).state
        assertEquals(560, wider.preferences.readerWidthDp)
        assertEquals(1.2f, wider.preferences.readerLineHeight, 0.0001f)

        val taller = reduce(minWidth, SettingsEventV2.ReaderLineHeightStep(1)).state
        assertEquals(1.25f, taller.preferences.readerLineHeight, 0.0001f)

        val fontStep = reduce(minWidth, SettingsEventV2.FontScaleStep(1)).state
        assertEquals(0.9f, fontStep.preferences.fontScale, 0.0001f)
    }

    @Test
    fun densityAndMotionChangesSaveTheDomainEnums() {
        val density = reduce(
            loadedSettingsState(),
            SettingsEventV2.DensitySelected(ThreadDensityV2.Compact),
        )
        val densityEffect = assertIs<SettingsEffectV2.Save>(density.effects.single())
        assertEquals(InterfaceDensity.COMPACT, densityEffect.preferences.density)

        val motion = reduce(
            loadedSettingsState(),
            SettingsEventV2.MotionSelected(true),
        )
        val motionEffect = assertIs<SettingsEffectV2.Save>(motion.effects.single())
        assertEquals(MotionMode.REDUCED, motionEffect.preferences.motionMode)
        assertTrue(motion.state.appearance.reducedMotion)
    }

    @Test
    fun feedbackCanBeDismissed() {
        val pending = reduce(
            loadedSettingsState(),
            SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite),
        ).state
        val failed = reduce(
            pending,
            SettingsEventV2.SaveFailed(pending.revision, "x"),
        ).state
        val cleared = reduce(failed, SettingsEventV2.DismissFeedback).state
        assertNull(cleared.feedback)
    }

    /* --------------------------------------------------------------------- */
    /* Store behavior: the same port the production adapter implements.       */
    /* --------------------------------------------------------------------- */

    @Test
    fun storeLoadsPreferencesAndSourcesFromThePort() = runTest {
        val dependencies = FakeSettingsDependenciesV2(initial = DarkPreferences)
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertTrue(store.state.value.loaded)
        assertEquals(DarkPreferences, store.state.value.preferences)
        assertEquals(ThemeChoiceV2.Graphite, store.state.value.themeSelection)
        assertEquals(testSettingsSources, store.state.value.sources)
    }

    @Test
    fun storePersistsChangesAndReportsSaved() = runTest {
        val dependencies = FakeSettingsDependenciesV2()
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.ThemeSelected(ThemeChoiceV2.Graphite))
        runCurrent()

        assertEquals(ThemeMode.DARK, dependencies.saved.last().themeMode)
        assertEquals(SettingsFeedbackV2.Saved, store.state.value.feedback)
        assertFalse(store.state.value.saving)
    }

    @Test
    fun storeKeepsAmoledSelectedAfterThePortEchoesItBack() = runTest {
        val dependencies = FakeSettingsDependenciesV2()
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.ThemeSelected(ThemeChoiceV2.Amoled))
        runCurrent()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        assertEquals(ThemeChoiceV2.Amoled, store.state.value.themeSelection)
        assertEquals(ThemeMode.AMOLED, store.state.value.preferences.themeMode)
        assertEquals(SettingsFeedbackV2.Saved, store.state.value.feedback)
    }

    @Test
    fun storeRollsBackWhenThePortRejectsTheSave() = runTest {
        val dependencies = FakeSettingsDependenciesV2(
            saveResult = Result.failure(IllegalStateException("磁盘不可写")),
        )
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.ThemeSelected(ThemeChoiceV2.Amoled))
        runCurrent()

        assertEquals(ThemeChoiceV2.System, store.state.value.themeSelection)
        assertEquals(SettingsFeedbackV2.Failed("磁盘不可写"), store.state.value.feedback)
    }

    @Test
    fun storeResetsThroughThePort() = runTest {
        val dependencies = FakeSettingsDependenciesV2(initial = DarkPreferences)
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.RequestReset)
        store.dispatch(SettingsEventV2.ConfirmReset)
        runCurrent()

        assertEquals(1, dependencies.resetCount)
        assertEquals(AppearancePreferences(), store.state.value.preferences)
        assertEquals(SettingsFeedbackV2.Reset, store.state.value.feedback)
    }

    @Test
    fun storeSurfacesCatalogFailureWithoutFabricatingSources() = runTest {
        val dependencies = FakeSettingsDependenciesV2(
            sourcesFailure = IllegalStateException("catalog unavailable"),
        )
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertTrue(store.state.value.sourcesLoaded)
        assertTrue(store.state.value.sources.isEmpty())
        assertEquals("catalog unavailable", store.state.value.sourceError)
    }

    @Test
    fun resetWritesTheSystemDefaultAndClearsTheNetworkSlice() {
        val before = loadedSettingsState(
            AppearancePreferences(
                themeMode = ThemeMode.DARK,
                density = InterfaceDensity.SPACIOUS,
                fontScale = 1.4f,
            ),
            ThemeChoiceV2.Graphite,
        ).let { loaded ->
            loaded.copy(
                network = NetworkStateV2(
                    settings = NetworkSettingsV2(
                        provider = NetworkDohProviderV2.Cloudflare,
                        proxyType = NetworkProxyTypeV2.Socks,
                    ),
                    loaded = true,
                ),
            )
        }

        val asked = reduce(before, SettingsEventV2.RequestReset).state
        val confirmed = reduce(asked, SettingsEventV2.ConfirmReset)
        assertEquals(ThemeChoiceV2.System, confirmed.state.themeSelection)
        assertEquals(AppearancePreferences(), confirmed.state.preferences)
        val effect = assertIs<SettingsEffectV2.Reset>(confirmed.effects.single())

        val done = reduce(
            confirmed.state,
            SettingsEventV2.ResetSucceeded(
                effect.revision,
                SettingsSnapshotV2(AppearancePreferences(), ThemeChoiceV2.System),
            ),
        ).state
        assertEquals(SettingsFeedbackV2.Reset, done.feedback)

        val networkReset = reduce(
            done,
            SettingsEventV2.NetworkResetApplied(NetworkSettingsV2.Default),
        ).state
        assertEquals(NetworkSettingsV2.Default, networkReset.network.settings)
        assertEquals(NetworkSettingsV2.Default, networkReset.network.lastSaved)
        assertEquals(SettingsFeedbackV2.Reset, networkReset.feedback)
    }

    @Test
    fun readingAndTreeChoicesPersistEveryFieldWithOneSave() {
        val content = reduce(
            loadedSettingsState(),
            SettingsEventV2.ShowImagesChanged(false),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(false, content.showPostImages)

        val video = reduce(
            loadedSettingsState(),
            SettingsEventV2.ShowVideoChanged(false),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(false, video.showPostVideo)

        val links = reduce(
            loadedSettingsState(),
            SettingsEventV2.LinkPreviewsChanged(false),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(false, links.showLinkPreviews)

        val emoji = reduce(
            loadedSettingsState(),
            SettingsEventV2.EmojiSizeSelected(BodyEmojiSizeV2.Large),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(PostEmojiSize.LARGE, emoji.postEmojiSize)

        val pangu = reduce(
            loadedSettingsState(),
            SettingsEventV2.PanguSpacingChanged(true),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertTrue(pangu.panguSpacing)

        val tree = reduce(
            loadedSettingsState(),
            SettingsEventV2.NestedTreeDefaultChanged(true),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(NestedTreeDefault.EXPANDED, tree.nestedTreeDefault)

        val auto = reduce(
            loadedSettingsState(),
            SettingsEventV2.NestedTreeAutoLoadChanged(false),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertFalse(auto.nestedTreeAutoLoad)
    }

    @Test
    fun navigationLayoutAndOrderPersistAsDomainValues() {
        val layout = reduce(
            loadedSettingsState(),
            SettingsEventV2.NavLayoutSelected(ThreadNavLayoutV2.Rail),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(NavigationLayout.RAIL, layout.navLayout)

        val moved = reduce(
            loadedSettingsState(),
            SettingsEventV2.NavOrderMoved("home", direction = 1),
        ).let { assertIs<SettingsEffectV2.Save>(it.effects.single()).preferences }
        assertEquals(listOf("channels", "home", "feed", "library", "inbox"), moved.navOrder)

        // Moving the last row down is a no-op, not a write.
        val atEnd = reduce(
            loadedSettingsState(AppearancePreferences(navOrder = moved.navOrder)),
            SettingsEventV2.NavOrderMoved("inbox", direction = 1),
        )
        assertTrue(atEnd.effects.isEmpty())
    }

    @Test
    fun windowOpacityStepsWithinTheSupportedRangeAndPersists() {
        val lowered = reduce(
            loadedSettingsState(),
            SettingsEventV2.WindowOpacityStep(-1),
        )
        val loweredEffect = assertIs<SettingsEffectV2.Save>(lowered.effects.single())
        assertEquals(95, loweredEffect.preferences.windowOpacityPercent)

        val floor = reduce(
            loadedSettingsState(AppearancePreferences(windowOpacityPercent = 70)),
            SettingsEventV2.WindowOpacityStep(-1),
        )
        // Already at the 70% floor: no write, no overflow below the contract.
        assertTrue(floor.effects.isEmpty())
    }

    @Test
    fun aConflictingShortcutIsExplainedAndNeverSaved() {
        val reduction = reduce(
            loadedSettingsState(),
            SettingsEventV2.ShortcutRebindRequested(
                actionId = "search",
                slot = null,
                chordSpec = "pm+R",
            ),
        )
        assertTrue(reduction.effects.isEmpty())
        assertIs<SettingsFeedbackV2.Failed>(reduction.state.feedback)
        assertTrue(
            (reduction.state.feedback as SettingsFeedbackV2.Failed).message.contains("刷新"),
        )
    }

    @Test
    fun shortcutSlotResetOnlyDropsThatDestination() {
        val state = loadedSettingsState(
            AppearancePreferences(
                shortcutOverrides = mapOf(
                    "destination#0" to "alt+Q",
                    "destination#1" to "alt+W",
                    "palette" to "none+Q",
                ),
            ),
        )
        val reduction = reduce(
            state,
            SettingsEventV2.ShortcutResetRequested("destination", slot = 0),
        )
        val saved = assertIs<SettingsEffectV2.Save>(reduction.effects.single()).preferences
        assertEquals(
            mapOf("destination#1" to "alt+W", "palette" to "none+Q"),
            saved.shortcutOverrides,
        )
    }
}
