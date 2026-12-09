package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.content.BodyEmojiSize
import ai.saniou.coreui.components.theme.ThreadAccent
import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.coreui.components.theme.ThreadFontFamily
import ai.saniou.coreui.components.theme.ThreadNavLayout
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
class SettingsReducerTest {

    private fun reduce(
        state: SettingsState,
        event: SettingsEvent,
    ): SettingsReduction = SettingsReducer.reduce(state, event)

    @Test
    fun aRefusedExternalLinkIsShownInsteadOfSwallowed() {
        val failed = reduce(
            loadedSettingsState(),
            SettingsEvent.ExternalOpenFailed("没有已注册的浏览器"),
        )

        val feedback = assertIs<SettingsFeedback.Failed>(failed.state.feedback)
        assertTrue(feedback.message.contains("没有已注册的浏览器"))
        assertTrue(feedback.isError)
        assertTrue(failed.effects.isEmpty())
    }

    @Test
    fun themeSelectionIsOptimisticAndSavesAmoledAsAmoled() {
        val reduction = reduce(loadedSettingsState(), SettingsEvent.ThemeSelected(ThemeChoice.Amoled))

        assertEquals(ThemeChoice.Amoled, reduction.state.themeSelection)
        assertTrue(reduction.state.saving)
        assertEquals(1L, reduction.state.revision)
        val effect = assertIs<SettingsEffect.Save>(reduction.effects.single())
        assertEquals(ThemeMode.AMOLED, effect.preferences.themeMode)
        assertEquals(ThemeChoice.Amoled, effect.themeSelection)
    }

    @Test
    fun fontAndAccentSelectionsPersistTheDomainValue() {
        val font = reduce(
            loadedSettingsState(),
            SettingsEvent.FontFamilySelected(ThreadFontFamily.Serif),
        )
        assertEquals(ThreadFontFamily.Serif, font.state.appearance.fontFamily)
        val fontSave = assertIs<SettingsEffect.Save>(font.effects.single())
        assertEquals(InterfaceFont.SERIF, fontSave.preferences.fontFamily)

        val accent = reduce(
            font.state,
            SettingsEvent.AccentSelected(ThreadAccent.Teal),
        )
        assertEquals(ThreadAccent.Teal, accent.state.appearance.accent)
        val accentSave = assertIs<SettingsEffect.Save>(accent.effects.single())
        assertEquals(AccentScheme.TEAL, accentSave.preferences.accent)
        // The appearance edit must not disturb the other persisted choices.
        assertEquals(InterfaceFont.SERIF, accentSave.preferences.fontFamily)
    }

    @Test
    fun reselectingTheCurrentFontOrAccentDoesNotWriteAgain() {
        val state = loadedSettingsState()
        assertTrue(
            reduce(state, SettingsEvent.FontFamilySelected(ThreadFontFamily.System))
                .effects.isEmpty(),
        )
        assertTrue(
            reduce(state, SettingsEvent.AccentSelected(ThreadAccent.Default))
                .effects.isEmpty(),
        )
    }

    @Test
    fun savedEventClearsTheSavingFlagAndShowsConfirmation() {
        val pending = reduce(
            loadedSettingsState(),
            SettingsEvent.ThemeSelected(ThemeChoice.Graphite),
        ).state
        val saved = SettingsSnapshot(DarkPreferences, ThemeChoice.Graphite)

        val reduction = reduce(pending, SettingsEvent.SaveSucceeded(pending.revision, saved))

        assertFalse(reduction.state.saving)
        assertNull(reduction.state.feedback?.takeIf { it.isError })
        assertEquals(SettingsFeedback.Saved, reduction.state.feedback)
        assertEquals(saved, reduction.state.lastSaved)
    }

    @Test
    fun failedSaveRollsBackToTheLastConfirmedSnapshot() {
        val initial = loadedSettingsState()
        val pending = reduce(initial, SettingsEvent.ThemeSelected(ThemeChoice.Graphite)).state

        val reduction = reduce(
            pending,
            SettingsEvent.SaveFailed(pending.revision, "磁盘已满"),
        )

        assertEquals(initial.preferences, reduction.state.preferences)
        assertEquals(ThemeChoice.System, reduction.state.themeSelection)
        assertFalse(reduction.state.saving)
        assertEquals(SettingsFeedback.Failed("磁盘已满"), reduction.state.feedback)
    }

    @Test
    fun successThenLaterFailureRollsBackToTheSuccessfulSnapshot() {
        val first = reduce(
            loadedSettingsState(),
            SettingsEvent.ThemeSelected(ThemeChoice.Graphite),
        )
        val firstSaved = SettingsSnapshot(DarkPreferences, ThemeChoice.Graphite)
        val confirmed = reduce(
            first.state,
            SettingsEvent.SaveSucceeded(first.state.revision, firstSaved),
        ).state

        val second = reduce(
            confirmed,
            SettingsEvent.DensitySelected(ThreadDensity.Spacious),
        ).state
        val rolledBack = reduce(
            second,
            SettingsEvent.SaveFailed(second.revision, null),
        ).state

        assertEquals(DarkPreferences, rolledBack.preferences)
        assertEquals(ThemeChoice.Graphite, rolledBack.themeSelection)
        assertEquals(
            SettingsFeedback.Failed("设置未保存，已恢复上一次的值"),
            rolledBack.feedback,
        )
    }

    @Test
    fun staleFailureDoesNotUndoNewerOptimisticEdits() {
        val first = reduce(
            loadedSettingsState(),
            SettingsEvent.ThemeSelected(ThemeChoice.Graphite),
        ).state
        val second = reduce(
            first,
            SettingsEvent.FontScaleStep(1),
        ).state

        val reduction = reduce(second, SettingsEvent.SaveFailed(first.revision, "old"))

        assertEquals(second, reduction.state)
        assertNull(reduction.state.feedback)
    }

    @Test
    fun resetRequiresConfirmationAndRestoresDefaultsOptimistically() {
        val dark = loadedSettingsState(DarkPreferences)
        val requested = reduce(dark, SettingsEvent.RequestReset).state
        assertTrue(requested.showResetConfirm)
        val cancelled = reduce(requested, SettingsEvent.CancelReset).state
        assertFalse(cancelled.showResetConfirm)

        val confirmed = reduce(requested, SettingsEvent.ConfirmReset)
        assertFalse(confirmed.state.showResetConfirm)
        assertEquals(AppearancePreferences(), confirmed.state.preferences)
        assertEquals(ThemeChoice.System, confirmed.state.themeSelection)
        assertTrue(confirmed.state.saving)
        val effect = assertIs<SettingsEffect.Reset>(confirmed.effects.single())
        assertEquals(AppearancePreferences(), effect.preferences)

        val done = reduce(
            confirmed.state,
            SettingsEvent.ResetSucceeded(confirmed.state.revision, confirmed.state.lastSaved),
        )
        assertEquals(SettingsFeedback.Reset, done.state.feedback)
    }

    @Test
    fun failedResetKeepsTheLastConfirmedAppearance() {
        val dark = loadedSettingsState(DarkPreferences)
        val pending = reduce(
            reduce(dark, SettingsEvent.RequestReset).state,
            SettingsEvent.ConfirmReset,
        ).state

        val rolledBack = reduce(
            pending,
            SettingsEvent.ResetFailed(pending.revision, "重置失败"),
        ).state

        assertEquals(DarkPreferences, rolledBack.preferences)
        assertEquals(ThemeChoice.Graphite, rolledBack.themeSelection)
        assertEquals(SettingsFeedback.Failed("重置失败"), rolledBack.feedback)
    }

    @Test
    fun sourcesRequestLoadsOnceAndPopulatesTheRealList() {
        val requested = reduce(loadedSettingsState(), SettingsEvent.SourcesRequested)
        assertTrue(requested.state.sourcesLoading)
        assertEquals(listOf(SettingsEffect.LoadSources), requested.effects)

        val duplicate = reduce(requested.state, SettingsEvent.SourcesRequested)
        assertTrue(duplicate.effects.isEmpty())

        val loaded = reduce(requested.state, SettingsEvent.SourcesLoaded(testSettingsSources))
        assertFalse(loaded.state.sourcesLoading)
        assertTrue(loaded.state.sourcesLoaded)
        assertEquals(testSettingsSources, loaded.state.sources)
        assertNull(loaded.state.sourceError)
    }

    @Test
    fun sourcesErrorStaysReadableAndDoesNotInventRows() {
        val requested = reduce(loadedSettingsState(), SettingsEvent.SourcesRequested).state
        val failed = reduce(requested, SettingsEvent.SourcesFailed("目录不可用")).state

        assertEquals("目录不可用", failed.sourceError)
        assertTrue(failed.sources.isEmpty())
        assertTrue(failed.sourcesLoaded)
    }

    @Test
    fun loadedAmoledPreferencesKeepTheAmoledSelection() {
        val amoled = loadedSettingsState(
            AppearancePreferences(themeMode = ThemeMode.AMOLED),
            ThemeChoice.Amoled,
        )
        val reduction = reduce(
            amoled,
            SettingsEvent.PreferencesLoaded(AppearancePreferences(themeMode = ThemeMode.AMOLED)),
        )

        assertEquals(ThemeChoice.Amoled, reduction.state.themeSelection)
        assertEquals(ThemeMode.AMOLED, reduction.state.preferences.themeMode)
    }

    @Test
    fun loadedDarkPreferencesResolveToGraphite() {
        val reduction = reduce(
            loadedSettingsState(theme = ThemeChoice.Amoled),
            SettingsEvent.PreferencesLoaded(DarkPreferences),
        )

        assertEquals(ThemeChoice.Graphite, reduction.state.themeSelection)
        assertEquals(DarkPreferences, reduction.state.preferences)
    }

    @Test
    fun emissionDuringSaveDoesNotOverwriteTheOptimisticValue() {
        val pending = reduce(
            loadedSettingsState(),
            SettingsEvent.ThemeSelected(ThemeChoice.Graphite),
        ).state
        val reduction = reduce(pending, SettingsEvent.PreferencesLoaded(AppearancePreferences()))

        assertEquals(ThemeChoice.Graphite, reduction.state.themeSelection)
        assertTrue(reduction.state.saving)
    }

    @Test
    fun steppersClampAtTheirBoundsAndStopEmittingSaves() {
        val maxWidth = loadedSettingsState(
            AppearancePreferences(readerWidthDp = 1_080, readerLineHeight = 2.2f, fontScale = 1.4f),
        )
        assertTrue(reduce(maxWidth, SettingsEvent.ReaderWidthStep(1)).effects.isEmpty())
        assertTrue(reduce(maxWidth, SettingsEvent.ReaderLineHeightStep(1)).effects.isEmpty())
        assertTrue(reduce(maxWidth, SettingsEvent.FontScaleStep(1)).effects.isEmpty())

        val minWidth = loadedSettingsState(
            AppearancePreferences(readerWidthDp = 520, readerLineHeight = 1.2f, fontScale = 0.85f),
        )
        assertTrue(reduce(minWidth, SettingsEvent.ReaderWidthStep(-1)).effects.isEmpty())
        assertTrue(reduce(minWidth, SettingsEvent.ReaderLineHeightStep(-1)).effects.isEmpty())
        assertTrue(reduce(minWidth, SettingsEvent.FontScaleStep(-1)).effects.isEmpty())

        val wider = reduce(minWidth, SettingsEvent.ReaderWidthStep(1)).state
        assertEquals(560, wider.preferences.readerWidthDp)
        assertEquals(1.2f, wider.preferences.readerLineHeight, 0.0001f)

        val taller = reduce(minWidth, SettingsEvent.ReaderLineHeightStep(1)).state
        assertEquals(1.25f, taller.preferences.readerLineHeight, 0.0001f)

        val fontStep = reduce(minWidth, SettingsEvent.FontScaleStep(1)).state
        assertEquals(0.9f, fontStep.preferences.fontScale, 0.0001f)
    }

    @Test
    fun densityAndMotionChangesSaveTheDomainEnums() {
        val density = reduce(
            loadedSettingsState(),
            SettingsEvent.DensitySelected(ThreadDensity.Compact),
        )
        val densityEffect = assertIs<SettingsEffect.Save>(density.effects.single())
        assertEquals(InterfaceDensity.COMPACT, densityEffect.preferences.density)

        val motion = reduce(
            loadedSettingsState(),
            SettingsEvent.MotionSelected(true),
        )
        val motionEffect = assertIs<SettingsEffect.Save>(motion.effects.single())
        assertEquals(MotionMode.REDUCED, motionEffect.preferences.motionMode)
        assertTrue(motion.state.appearance.reducedMotion)
    }

    @Test
    fun feedbackCanBeDismissed() {
        val pending = reduce(
            loadedSettingsState(),
            SettingsEvent.ThemeSelected(ThemeChoice.Graphite),
        ).state
        val failed = reduce(
            pending,
            SettingsEvent.SaveFailed(pending.revision, "x"),
        ).state
        val cleared = reduce(failed, SettingsEvent.DismissFeedback).state
        assertNull(cleared.feedback)
    }

    /* --------------------------------------------------------------------- */
    /* Store behavior: the same port the production adapter implements.       */
    /* --------------------------------------------------------------------- */

    @Test
    fun storeLoadsPreferencesAndSourcesFromThePort() = runTest {
        val dependencies = FakeSettingsDependencies(initial = DarkPreferences)
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertTrue(store.state.value.loaded)
        assertEquals(DarkPreferences, store.state.value.preferences)
        assertEquals(ThemeChoice.Graphite, store.state.value.themeSelection)
        assertEquals(testSettingsSources, store.state.value.sources)
    }

    @Test
    fun storePersistsChangesAndReportsSaved() = runTest {
        val dependencies = FakeSettingsDependencies()
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.ThemeSelected(ThemeChoice.Graphite))
        runCurrent()

        assertEquals(ThemeMode.DARK, dependencies.saved.last().themeMode)
        assertEquals(SettingsFeedback.Saved, store.state.value.feedback)
        assertFalse(store.state.value.saving)
    }

    @Test
    fun storeKeepsAmoledSelectedAfterThePortEchoesItBack() = runTest {
        val dependencies = FakeSettingsDependencies()
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.ThemeSelected(ThemeChoice.Amoled))
        runCurrent()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        assertEquals(ThemeChoice.Amoled, store.state.value.themeSelection)
        assertEquals(ThemeMode.AMOLED, store.state.value.preferences.themeMode)
        assertEquals(SettingsFeedback.Saved, store.state.value.feedback)
    }

    @Test
    fun storeRollsBackWhenThePortRejectsTheSave() = runTest {
        val dependencies = FakeSettingsDependencies(
            saveResult = Result.failure(IllegalStateException("磁盘不可写")),
        )
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.ThemeSelected(ThemeChoice.Amoled))
        runCurrent()

        assertEquals(ThemeChoice.System, store.state.value.themeSelection)
        assertEquals(SettingsFeedback.Failed("磁盘不可写"), store.state.value.feedback)
    }

    @Test
    fun storeResetsThroughThePort() = runTest {
        val dependencies = FakeSettingsDependencies(initial = DarkPreferences)
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.RequestReset)
        store.dispatch(SettingsEvent.ConfirmReset)
        runCurrent()

        assertEquals(1, dependencies.resetCount)
        assertEquals(AppearancePreferences(), store.state.value.preferences)
        assertEquals(SettingsFeedback.Reset, store.state.value.feedback)
    }

    @Test
    fun storeSurfacesCatalogFailureWithoutFabricatingSources() = runTest {
        val dependencies = FakeSettingsDependencies(
            sourcesFailure = IllegalStateException("catalog unavailable"),
        )
        val store = SettingsStore(dependencies, backgroundScope)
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
            ThemeChoice.Graphite,
        ).let { loaded ->
            loaded.copy(
                network = NetworkState(
                    settings = NetworkSettings(
                        provider = NetworkDohProvider.Cloudflare,
                        proxyType = NetworkProxyType.Socks,
                    ),
                    loaded = true,
                ),
            )
        }

        val asked = reduce(before, SettingsEvent.RequestReset).state
        val confirmed = reduce(asked, SettingsEvent.ConfirmReset)
        assertEquals(ThemeChoice.System, confirmed.state.themeSelection)
        assertEquals(AppearancePreferences(), confirmed.state.preferences)
        val effect = assertIs<SettingsEffect.Reset>(confirmed.effects.single())

        val done = reduce(
            confirmed.state,
            SettingsEvent.ResetSucceeded(
                effect.revision,
                SettingsSnapshot(AppearancePreferences(), ThemeChoice.System),
            ),
        ).state
        assertEquals(SettingsFeedback.Reset, done.feedback)

        val networkReset = reduce(
            done,
            SettingsEvent.NetworkResetApplied(NetworkSettings.Default),
        ).state
        assertEquals(NetworkSettings.Default, networkReset.network.settings)
        assertEquals(NetworkSettings.Default, networkReset.network.lastSaved)
        assertEquals(SettingsFeedback.Reset, networkReset.feedback)
    }

    @Test
    fun readingAndTreeChoicesPersistEveryFieldWithOneSave() {
        val content = reduce(
            loadedSettingsState(),
            SettingsEvent.ShowImagesChanged(false),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(false, content.showPostImages)

        val video = reduce(
            loadedSettingsState(),
            SettingsEvent.ShowVideoChanged(false),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(false, video.showPostVideo)

        val links = reduce(
            loadedSettingsState(),
            SettingsEvent.LinkPreviewsChanged(false),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(false, links.showLinkPreviews)

        val emoji = reduce(
            loadedSettingsState(),
            SettingsEvent.EmojiSizeSelected(BodyEmojiSize.Large),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(PostEmojiSize.LARGE, emoji.postEmojiSize)

        val pangu = reduce(
            loadedSettingsState(),
            SettingsEvent.PanguSpacingChanged(true),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertTrue(pangu.panguSpacing)

        val tree = reduce(
            loadedSettingsState(),
            SettingsEvent.NestedTreeDefaultChanged(true),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(NestedTreeDefault.EXPANDED, tree.nestedTreeDefault)

        val auto = reduce(
            loadedSettingsState(),
            SettingsEvent.NestedTreeAutoLoadChanged(false),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertFalse(auto.nestedTreeAutoLoad)
    }

    @Test
    fun navigationLayoutAndOrderPersistAsDomainValues() {
        val layout = reduce(
            loadedSettingsState(),
            SettingsEvent.NavLayoutSelected(ThreadNavLayout.Rail),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(NavigationLayout.RAIL, layout.navLayout)

        val moved = reduce(
            loadedSettingsState(),
            SettingsEvent.NavOrderMoved("home", direction = 1),
        ).let { assertIs<SettingsEffect.Save>(it.effects.single()).preferences }
        assertEquals(listOf("channels", "home", "feed", "library", "inbox"), moved.navOrder)

        // Moving the last row down is a no-op, not a write.
        val atEnd = reduce(
            loadedSettingsState(AppearancePreferences(navOrder = moved.navOrder)),
            SettingsEvent.NavOrderMoved("inbox", direction = 1),
        )
        assertTrue(atEnd.effects.isEmpty())
    }

    @Test
    fun windowOpacityStepsWithinTheSupportedRangeAndPersists() {
        val lowered = reduce(
            loadedSettingsState(),
            SettingsEvent.WindowOpacityStep(-1),
        )
        val loweredEffect = assertIs<SettingsEffect.Save>(lowered.effects.single())
        assertEquals(95, loweredEffect.preferences.windowOpacityPercent)

        val floor = reduce(
            loadedSettingsState(AppearancePreferences(windowOpacityPercent = 70)),
            SettingsEvent.WindowOpacityStep(-1),
        )
        // Already at the 70% floor: no write, no overflow below the contract.
        assertTrue(floor.effects.isEmpty())
    }

    @Test
    fun aConflictingShortcutIsExplainedAndNeverSaved() {
        val reduction = reduce(
            loadedSettingsState(),
            SettingsEvent.ShortcutRebindRequested(
                actionId = "search",
                slot = null,
                chordSpec = "pm+R",
            ),
        )
        assertTrue(reduction.effects.isEmpty())
        assertIs<SettingsFeedback.Failed>(reduction.state.feedback)
        assertTrue(
            (reduction.state.feedback as SettingsFeedback.Failed).message.contains("刷新"),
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
            SettingsEvent.ShortcutResetRequested("destination", slot = 0),
        )
        val saved = assertIs<SettingsEffect.Save>(reduction.effects.single()).preferences
        assertEquals(
            mapOf("destination#1" to "alt+W", "palette" to "none+Q"),
            saved.shortcutOverrides,
        )
    }
}
