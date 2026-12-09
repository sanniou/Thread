package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reducer + store coverage for Settings -> 网络.
 *
 * The behavior under test is the split between "discrete controls save now" and
 * "text fields save on explicit commit", plus the two independent safety nets:
 * revision-based rollback and token-based diagnostic staleness.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsNetworkReducerTest {

    private fun reduce(
        state: SettingsState,
        event: SettingsEvent,
    ): SettingsReduction = SettingsReducer.reduce(state, event)

    private fun stateWith(
        network: NetworkState = loadedNetworkState(),
    ): SettingsState = loadedSettingsState().copy(network = network)

    /* --------------------------------------------------------------------- */
    /* Loading                                                               */
    /* --------------------------------------------------------------------- */

    @Test
    fun networkRequestLoadsOnceAndAdoptsThePersistedValues() {
        val requested = reduce(SettingsState(), SettingsEvent.NetworkRequested)
        assertTrue(requested.state.network.loading)
        assertEquals(listOf(SettingsEffect.LoadNetwork), requested.effects)

        val duplicate = reduce(requested.state, SettingsEvent.NetworkRequested)
        assertTrue(duplicate.effects.isEmpty())

        val persisted = NetworkSettings(
            provider = NetworkDohProvider.DnsPod,
            customUrl = "https://doh.example/dns-query",
            imageCdnEnabled = true,
            imageCdnBase = "https://cdn.example.test",
        )
        val loaded = reduce(requested.state, SettingsEvent.NetworkLoaded(persisted)).state.network

        assertTrue(loaded.loaded)
        assertFalse(loaded.loading)
        assertEquals(persisted, loaded.settings)
        assertEquals(persisted, loaded.lastSaved)
        // First load adopts the drafts, otherwise "dirty" would be true for values
        // the user never typed.
        assertEquals(persisted.customUrl, loaded.customUrlDraft)
        assertEquals(persisted.imageCdnBase, loaded.cdnBaseDraft)
        assertFalse(loaded.dirty)
    }

    @Test
    fun loadFailureKeepsControlsDisabledAndOffersARetry() {
        val requested = reduce(SettingsState(), SettingsEvent.NetworkRequested).state
        val failed = reduce(requested, SettingsEvent.NetworkLoadFailed("db locked")).state

        assertEquals("db locked", failed.network.loadError)
        assertFalse(failed.network.loading)
        assertFalse(failed.network.loaded, "controls must stay inert without persisted values")
        assertFalse(failed.network.controlsEnabled)

        // A retry is allowed because neither loaded nor loading is set.
        val retry = reduce(failed, SettingsEvent.NetworkRequested)
        assertEquals(listOf(SettingsEffect.LoadNetwork), retry.effects)
        assertTrue(retry.state.network.loading)
    }

    @Test
    fun emissionDuringANetworkSaveDoesNotOverwriteTheOptimisticValue() {
        val pending = reduce(
            stateWith(),
            SettingsEvent.DohProviderSelected(NetworkDohProvider.Google),
        ).state
        val reduction = reduce(
            pending,
            SettingsEvent.NetworkLoaded(NetworkSettings()),
        )
        assertEquals(NetworkDohProvider.Google, reduction.state.network.provider)
        assertTrue(reduction.state.network.saving)
    }

    /* --------------------------------------------------------------------- */
    /* Provider selection                                                    */
    /* --------------------------------------------------------------------- */

    @Test
    fun providerSelectionSavesImmediatelyAndDropsTheOldDiagnostic() {
        val start = stateWith(
            loadedNetworkState().copy(testPhase = DohTestPhase.Success(testDohResult)),
        )
        val reduction = reduce(start, SettingsEvent.DohProviderSelected(NetworkDohProvider.AdGuard))

        assertEquals(NetworkDohProvider.AdGuard, reduction.state.network.provider)
        assertTrue(reduction.state.network.saving)
        assertEquals(1L, reduction.state.network.revision)
        assertEquals(DohTestPhase.Idle, reduction.state.network.testPhase)
        val effect = assertIs<SettingsEffect.SaveNetwork>(reduction.effects.single())
        assertEquals(NetworkDohProvider.AdGuard, effect.settings.provider)
        assertEquals(1L, effect.revision)
    }

    @Test
    fun selectingTheCurrentProviderEmitsNothing() {
        val start = stateWith()
        val reduction = reduce(start, SettingsEvent.DohProviderSelected(NetworkDohProvider.Off))
        assertEquals(start, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun turningDohOffKeepsTheCustomUrlForLaterUse() {
        val custom = NetworkSettings(
            provider = NetworkDohProvider.Custom,
            customUrl = "https://doh.example/dns-query",
        )
        val reduction = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEvent.DohProviderSelected(NetworkDohProvider.Off),
        )
        val network = reduction.state.network

        assertEquals(NetworkDohProvider.Off, network.provider)
        assertNull(network.settings.dohEndpoint)
        // The stored URL survives: switching back to 自定义 must not lose it.
        assertEquals(custom.customUrl, network.settings.customUrl)
        assertEquals(custom.customUrl, network.customUrlDraft)
    }

    @Test
    fun failedProviderSaveRollsBackToThePersistedProvider() {
        val start = stateWith(loadedNetworkState(NetworkSettings(provider = NetworkDohProvider.Cloudflare)))
        val pending = reduce(start, SettingsEvent.DohProviderSelected(NetworkDohProvider.Google)).state
        val rolledBack = reduce(pending, SettingsEvent.NetworkSaveFailed(pending.network.revision, "只读存储"))

        assertEquals(NetworkDohProvider.Cloudflare, rolledBack.state.network.settings.provider)
        assertFalse(rolledBack.state.network.saving)
        assertEquals(
            SettingsFeedback.Failed("只读存储"),
            rolledBack.state.network.feedback,
        )
    }

    @Test
    fun staleNetworkFailureDoesNotUndoANewerEdit() {
        val first = reduce(
            stateWith(),
            SettingsEvent.DohProviderSelected(NetworkDohProvider.Google),
        ).state
        val second = reduce(
            first,
            SettingsEvent.DohProviderSelected(NetworkDohProvider.Cloudflare),
        ).state

        val reduction = reduce(second, SettingsEvent.NetworkSaveFailed(first.network.revision, "old"))

        assertEquals(second, reduction.state)
    }

    @Test
    fun networkSaveSuccessKeepsTheLatestValueEvenWhenTheResultIsStale() {
        val first = reduce(
            stateWith(),
            SettingsEvent.DohProviderSelected(NetworkDohProvider.Google),
        )
        val second = reduce(
            first.state,
            SettingsEvent.DohProviderSelected(NetworkDohProvider.Cloudflare),
        ).state
        val savedGoogle = NetworkSettings(provider = NetworkDohProvider.Google)

        val reduction = reduce(
            second,
            SettingsEvent.NetworkSaveSucceeded(first.state.network.revision, savedGoogle),
        )

        // The floor moved to the confirmed value, but the newer optimistic choice stays.
        assertEquals(savedGoogle, reduction.state.network.lastSaved)
        assertEquals(NetworkDohProvider.Cloudflare, reduction.state.network.provider)
        assertTrue(reduction.state.network.saving)
        assertNull(reduction.state.network.feedback)
    }

    @Test
    fun networkRevisionIsIndependentFromTheAppearanceRevision() {
        val start = stateWith()
        val themed = reduce(start, SettingsEvent.ThemeSelected(ThemeChoice.Amoled)).state
        val network = reduce(themed, SettingsEvent.DohProviderSelected(NetworkDohProvider.Google)).state

        assertEquals(1L, network.revision)
        assertEquals(1L, network.network.revision)
    }

    /* --------------------------------------------------------------------- */
    /* Custom URL and CDN base: drafts vs commits                            */
    /* --------------------------------------------------------------------- */

    @Test
    fun typingACustomUrlIsADraftAndNeverWritesToThePort() {
        val custom = NetworkSettings(
            provider = NetworkDohProvider.Custom,
            customUrl = "https://doh.example/dns-query",
        )
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEvent.DohCustomUrlChanged("https://dns.example/resolve"),
        )

        assertTrue(typed.effects.isEmpty())
        assertEquals("https://dns.example/resolve", typed.state.network.customUrlDraft)
        assertTrue(typed.state.network.customUrlDirty)
        assertEquals(custom, typed.state.network.settings)
        assertNull(typed.state.network.customUrlError)
    }

    @Test
    fun committingAnInvalidCustomUrlReportsTheValidationErrorAndSavesNothing() {
        val custom = NetworkSettings(provider = NetworkDohProvider.Custom, customUrl = "")
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEvent.DohCustomUrlChanged("http://dns.example/dns-query"),
        ).state
        assertEquals("地址必须以 https:// 开头", typed.network.customUrlError)

        val committed = reduce(typed, SettingsEvent.DohCustomUrlCommitted)

        assertTrue(committed.effects.isEmpty())
        assertEquals(
            SettingsFeedback.Failed("地址必须以 https:// 开头"),
            committed.state.network.feedback,
        )
        assertEquals("", committed.state.network.settings.customUrl)
    }

    @Test
    fun committingAValidCustomUrlSavesTheTrimmedValue() {
        val custom = NetworkSettings(provider = NetworkDohProvider.Custom, customUrl = "")
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEvent.DohCustomUrlChanged("  https://dns.example/dns-query  "),
        ).state

        val committed = reduce(typed, SettingsEvent.DohCustomUrlCommitted)

        val effect = assertIs<SettingsEffect.SaveNetwork>(committed.effects.single())
        assertEquals("https://dns.example/dns-query", effect.settings.customUrl)
        assertEquals(
            "https://dns.example/dns-query",
            committed.state.network.settings.customUrl,
        )
        assertFalse(committed.state.network.customUrlDirty)
    }

    @Test
    fun committingWithoutAChangeEmitsNothing() {
        val custom = NetworkSettings(
            provider = NetworkDohProvider.Custom,
            customUrl = "https://doh.example/dns-query",
        )
        val reduction = reduce(stateWith(loadedNetworkState(custom)), SettingsEvent.DohCustomUrlCommitted)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun cdnToggleSavesImmediatelyAndTheBaseNeedsACommit() {
        val toggled = reduce(stateWith(), SettingsEvent.ImageCdnToggled(true))
        val effect = assertIs<SettingsEffect.SaveNetwork>(toggled.effects.single())
        assertTrue(effect.settings.imageCdnEnabled)
        assertTrue(toggled.state.network.saving)

        val typed = reduce(
            toggled.state,
            SettingsEvent.ImageCdnBaseChanged("cdn.example.test"),
        )
        assertTrue(typed.effects.isEmpty())
        assertEquals("地址必须以 https:// 开头", typed.state.network.cdnBaseError)

        val committed = reduce(typed.state, SettingsEvent.ImageCdnBaseCommitted)
        assertTrue(committed.effects.isEmpty(), "an invalid base must not reach the port")

        val fixed = reduce(
            typed.state,
            SettingsEvent.ImageCdnBaseChanged("https://cdn.example.test"),
        ).state
        val saved = reduce(fixed, SettingsEvent.ImageCdnBaseCommitted)
        val savedEffect = assertIs<SettingsEffect.SaveNetwork>(saved.effects.single())
        assertEquals("https://cdn.example.test", savedEffect.settings.imageCdnBase)
        assertTrue(savedEffect.settings.imageCdnEnabled)
    }

    @Test
    fun anEmptyCdnBaseIsValidBecauseItMeansNoRewrite() {
        val network = loadedNetworkState(NetworkSettings(imageCdnEnabled = true))
        assertNull(network.cdnBaseError)
        assertFalse(network.cdnBaseDirty)

        val typed = reduce(
            stateWith(network),
            SettingsEvent.ImageCdnBaseChanged(""),
        )
        assertTrue(typed.effects.isEmpty())
    }

    @Test
    fun networkSaveFailureRollsBackTheCdnToggle() {
        val pending = reduce(stateWith(), SettingsEvent.ImageCdnToggled(true)).state
        val rolledBack = reduce(pending, SettingsEvent.NetworkSaveFailed(pending.network.revision, null)).state

        assertFalse(rolledBack.network.settings.imageCdnEnabled)
        assertEquals(
            SettingsFeedback.Failed("网络设置未保存，已恢复上一次的值"),
            rolledBack.network.feedback,
        )
    }

    /* --------------------------------------------------------------------- */
    /* Diagnostic                                                            */
    /* --------------------------------------------------------------------- */

    @Test
    fun testingResolvesThroughTheSelectedProviderAndAppliesTheResult() {
        val started = reduce(
            stateWith(loadedNetworkState(NetworkSettings(provider = NetworkDohProvider.Cloudflare))),
            SettingsEvent.TestDohRequested,
        )
        assertEquals(DohTestPhase.Running, started.state.network.testPhase)
        val token = started.state.network.testToken
        val cloudflareEffect = assertIs<SettingsEffect.TestDoh>(started.effects.single())
        assertEquals(NetworkDohProvider.Cloudflare, cloudflareEffect.provider)
        assertEquals(cloudflareEffect.token, token)

        val done = reduce(started.state, SettingsEvent.TestDohSucceeded(token, testDohResult)).state
        assertEquals(DohTestPhase.Success(testDohResult), done.network.testPhase)
    }

    @Test
    fun theCustomDraftIsTestedBeforeItIsSaved() {
        val custom = NetworkSettings(provider = NetworkDohProvider.Custom, customUrl = "")
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEvent.DohCustomUrlChanged("https://dns.example/dns-query"),
        ).state

        val reduction = reduce(typed, SettingsEvent.TestDohRequested)

        val effect = assertIs<SettingsEffect.TestDoh>(reduction.effects.single())
        assertEquals(NetworkDohProvider.Custom, effect.provider)
        assertEquals("https://dns.example/dns-query", effect.customUrl)
        // The draft is still unsaved; testing must not persist it.
        assertEquals("", reduction.state.network.settings.customUrl)
    }

    @Test
    fun aStaleDiagnosticCannotOverwriteTheCurrentOne() {
        val base = stateWith(loadedNetworkState(NetworkSettings(provider = NetworkDohProvider.Cloudflare)))
        val first = reduce(base, SettingsEvent.TestDohRequested).state
        val firstFailed = reduce(
            first,
            SettingsEvent.TestDohFailed(first.network.testToken, "连接超时"),
        ).state

        // A new press after a finished test issues a new token.
        val second = reduce(firstFailed, SettingsEvent.TestDohRequested).state
        assertEquals(DohTestPhase.Running, second.network.testPhase)
        assertTrue(second.network.testToken > first.network.testToken)

        val stale = reduce(
            second,
            SettingsEvent.TestDohSucceeded(first.network.testToken, testDohResult),
        )
        assertEquals(DohTestPhase.Running, stale.state.network.testPhase)

        val failure = reduce(second, SettingsEvent.TestDohFailed(second.network.testToken, "连接超时"))
        assertEquals(DohTestPhase.Failure("连接超时"), failure.state.network.testPhase)
    }

    @Test
    fun testingIsRefusedWhenDohIsOffOrTheCustomUrlIsUnusable() {
        val off = reduce(stateWith(), SettingsEvent.TestDohRequested)
        assertTrue(off.effects.isEmpty())
        assertEquals(
            DohTestPhase.Failure("先选择一个 DoH 服务再测试"),
            off.state.network.testPhase,
        )

        val custom = stateWith(
            loadedNetworkState(NetworkSettings(provider = NetworkDohProvider.Custom, customUrl = "")),
        )
        val unusable = reduce(custom, SettingsEvent.TestDohRequested)
        assertTrue(unusable.effects.isEmpty())
        assertEquals(
            DohTestPhase.Failure("请输入自定义 DoH 地址"),
            unusable.state.network.testPhase,
        )
    }

    @Test
    fun changingTheProviderOrTheUrlClearsTheResult() {
        val done = reduce(
            stateWith(loadedNetworkState(NetworkSettings(provider = NetworkDohProvider.Cloudflare))),
            SettingsEvent.TestDohRequested,
        ).state.let { state ->
            reduce(
                state,
                SettingsEvent.TestDohSucceeded(state.network.testToken, testDohResult),
            ).state
        }
        assertEquals(DohTestPhase.Success(testDohResult), done.network.testPhase)

        val switched = reduce(done, SettingsEvent.DohProviderSelected(NetworkDohProvider.Google)).state
        assertEquals(DohTestPhase.Idle, switched.network.testPhase)

        val customDone = reduce(
            stateWith(loadedNetworkState(NetworkSettings(
                provider = NetworkDohProvider.Custom,
                customUrl = "https://doh.example/dns-query",
            ))),
            SettingsEvent.TestDohRequested,
        ).state.let { state ->
            reduce(state, SettingsEvent.TestDohSucceeded(state.network.testToken, testDohResult)).state
        }
        val retyped = reduce(customDone, SettingsEvent.DohCustomUrlChanged("https://doh.example/other")).state
        assertEquals(DohTestPhase.Idle, retyped.network.testPhase)
    }

    @Test
    fun networkFeedbackCanBeDismissed() {
        val pending = reduce(stateWith(), SettingsEvent.ImageCdnToggled(true)).state
        val failed = reduce(pending, SettingsEvent.NetworkSaveFailed(pending.network.revision, "x")).state
        val cleared = reduce(failed, SettingsEvent.DismissNetworkFeedback).state
        assertNull(cleared.network.feedback)
    }

    /* --------------------------------------------------------------------- */
    /* Validation helpers                                                    */
    /* --------------------------------------------------------------------- */

    @Test
    fun endpointValidationRejectsNonHttpsQueriesAndFragments() {
        assertNull(NetworkValidation.validateDohEndpoint("https://dns.example/dns-query"))
        assertEquals("请输入自定义 DoH 地址", NetworkValidation.validateDohEndpoint("   "))
        assertEquals("地址必须以 https:// 开头", NetworkValidation.validateDohEndpoint("http://x"))
        assertEquals("地址缺少主机名", NetworkValidation.validateDohEndpoint("https://"))
        assertEquals("地址缺少主机名", NetworkValidation.validateDohEndpoint("https:///path"))
        assertEquals("地址不能带查询参数", NetworkValidation.validateDohEndpoint("https://x.test/a?b=1"))
        assertEquals("地址不能带 # 片段", NetworkValidation.validateDohEndpoint("https://x.test/a#b"))
        assertEquals("地址不能包含空格", NetworkValidation.validateDohEndpoint("https://x.test/a b"))
    }

    @Test
    fun cdnBaseValidationAllowsBlankAndRequiresHttpsOtherwise() {
        assertNull(NetworkValidation.validateCdnBase(""))
        assertNull(NetworkValidation.validateCdnBase("https://cdn.example.test"))
        assertEquals(
            "地址必须以 https:// 开头",
            NetworkValidation.validateCdnBase("cdn.example.test"),
        )
    }

    @Test
    fun providerStorageKeysRoundTripAndUnknownValuesFallBackToOff() {
        NetworkDohProvider.options.forEach { provider ->
            assertEquals(provider, NetworkDohProvider.fromStorageKey(provider.storageKey))
        }
        assertEquals(NetworkDohProvider.Cloudflare, NetworkDohProvider.fromStorageKey(" CLOUDFLARE "))
        assertEquals(NetworkDohProvider.Off, NetworkDohProvider.fromStorageKey("unknown"))
        assertEquals(NetworkDohProvider.Off, NetworkDohProvider.fromStorageKey(null))
        // Reference presets (CFluxDo ships seven) plus Thread's AdGuard and the Off/Custom rows.
        assertEquals(10, NetworkDohProvider.options.size)
        assertEquals(NetworkDohProvider.Quad9, NetworkDohProvider.fromStorageKey("quad9"))
        assertEquals(NetworkDohProvider.AliDns, NetworkDohProvider.fromStorageKey("alidns"))
        assertEquals(NetworkDohProvider.DnsPub, NetworkDohProvider.fromStorageKey("dnspub"))
        assertEquals(
            NetworkDohProvider.CanadianShield,
            NetworkDohProvider.fromStorageKey("canadianshield"),
        )
    }

    @Test
    fun knownProvidersExposeTheirRealEndpoint() {
        assertEquals(
            "https://cloudflare-dns.com/dns-query",
            NetworkSettings(provider = NetworkDohProvider.Cloudflare).dohEndpoint,
        )
        assertEquals(
            "https://dns.google/resolve",
            NetworkSettings(provider = NetworkDohProvider.Google).dohEndpoint,
        )
        assertEquals(
            "https://doh.pub/dns-query",
            NetworkSettings(provider = NetworkDohProvider.DnsPod).dohEndpoint,
        )
        assertEquals(
            "https://dns.adguard-dns.com/dns-query",
            NetworkSettings(provider = NetworkDohProvider.AdGuard).dohEndpoint,
        )
        assertNull(NetworkSettings(provider = NetworkDohProvider.Off).dohEndpoint)
        assertNull(
            NetworkSettings(
                provider = NetworkDohProvider.Custom,
                customUrl = "not a url",
            ).dohEndpoint,
        )
    }

    /* --------------------------------------------------------------------- */
    /* Store: the same port the production adapter implements                */
    /* --------------------------------------------------------------------- */

    @Test
    fun storeLoadsPersistedNetworkSettingsOnStart() = runTest {
        val persisted = NetworkSettings(
            provider = NetworkDohProvider.AdGuard,
            customUrl = "https://doh.example/dns-query",
            imageCdnEnabled = true,
        )
        val dependencies = FakeSettingsDependencies(initialNetwork = persisted)
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertEquals(persisted, store.state.value.network.settings)
        assertEquals(persisted.customUrl, store.state.value.network.customUrlDraft)
        assertTrue(store.state.value.network.loaded)
    }

    @Test
    fun storePersistsDiscreteNetworkChangesAndReportsSaved() = runTest {
        val dependencies = FakeSettingsDependencies()
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.DohProviderSelected(NetworkDohProvider.DnsPod))
        runCurrent()

        assertEquals(NetworkDohProvider.DnsPod, dependencies.savedNetwork.last().provider)
        assertEquals(NetworkDohProvider.DnsPod, store.state.value.network.settings.provider)
        assertEquals(SettingsFeedback.Saved, store.state.value.network.feedback)
        assertFalse(store.state.value.network.saving)
    }

    @Test
    fun storeRollsTheNetworkSliceBackWhenTheWriteFails() = runTest {
        val dependencies = FakeSettingsDependencies(
            networkSaveResult = Result.failure(IllegalStateException("只读数据库")),
        )
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.DohProviderSelected(NetworkDohProvider.Google))
        runCurrent()

        assertEquals(NetworkDohProvider.Off, store.state.value.network.settings.provider)
        assertEquals(
            SettingsFeedback.Failed("只读数据库"),
            store.state.value.network.feedback,
        )
        // An appearance edit must not be needed for the network slice to recover.
        assertFalse(store.state.value.saving)
    }

    @Test
    fun storeRunsTheDiagnosticThroughThePort() = runTest {
        val dependencies = FakeSettingsDependencies(
            initialNetwork = NetworkSettings(provider = NetworkDohProvider.Cloudflare),
        )
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.TestDohRequested)
        runCurrent()

        assertEquals(
            listOf(NetworkDohProvider.Cloudflare to ""),
            dependencies.testedDoh,
        )
        assertEquals(DohTestPhase.Success(testDohResult), store.state.value.network.testPhase)
    }

    @Test
    fun storeSurfacesADiagnosticFailureWithoutThrowing() = runTest {
        val dependencies = FakeSettingsDependencies(
            initialNetwork = NetworkSettings(provider = NetworkDohProvider.Google),
            dohTestResult = Result.failure(IllegalStateException("DoH provider Google returned HTTP 503")),
        )
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEvent.TestDohRequested)
        runCurrent()

        assertEquals(
            DohTestPhase.Failure("DoH provider Google returned HTTP 503"),
            store.state.value.network.testPhase,
        )
    }

    @Test
    fun storeReportsANetworkLoadFailureAndKeepsControlsInert() = runTest {
        val dependencies = FakeSettingsDependencies(
            networkLoadFailure = IllegalStateException("db unavailable"),
        )
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertEquals("db unavailable", store.state.value.network.loadError)
        assertFalse(store.state.value.network.loaded)
        assertFalse(store.state.value.network.controlsEnabled)
    }

    @Test
    fun stopClosesThePortAndIgnoresLaterEvents() = runTest {
        val dependencies = FakeSettingsDependencies()
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.stop()
        store.stop()

        assertTrue(dependencies.closed)
        val afterStop = store.state.value
        store.dispatch(SettingsEvent.DohProviderSelected(NetworkDohProvider.AdGuard))
        assertEquals(afterStop, store.state.value)
    }

    @Test
    fun aSlowNetworkLoadDoesNotBlockTheAppearanceSlice() = runTest {
        val dependencies = FakeSettingsDependencies(networkLoadDelayMs = 5_000L)
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        advanceTimeBy(1_000L)

        store.dispatch(SettingsEvent.ThemeSelected(ThemeChoice.Amoled))
        runCurrent()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        assertFalse(store.state.value.network.loaded)
    }
}
