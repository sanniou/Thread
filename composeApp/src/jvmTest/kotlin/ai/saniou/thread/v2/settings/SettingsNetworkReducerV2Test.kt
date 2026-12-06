package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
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
class SettingsNetworkReducerV2Test {

    private fun reduce(
        state: SettingsStateV2,
        event: SettingsEventV2,
    ): SettingsReductionV2 = SettingsReducerV2.reduce(state, event)

    private fun stateWith(
        network: NetworkStateV2 = loadedNetworkState(),
    ): SettingsStateV2 = loadedSettingsState().copy(network = network)

    /* --------------------------------------------------------------------- */
    /* Loading                                                               */
    /* --------------------------------------------------------------------- */

    @Test
    fun networkRequestLoadsOnceAndAdoptsThePersistedValues() {
        val requested = reduce(SettingsStateV2(), SettingsEventV2.NetworkRequested)
        assertTrue(requested.state.network.loading)
        assertEquals(listOf(SettingsEffectV2.LoadNetwork), requested.effects)

        val duplicate = reduce(requested.state, SettingsEventV2.NetworkRequested)
        assertTrue(duplicate.effects.isEmpty())

        val persisted = NetworkSettingsV2(
            provider = NetworkDohProviderV2.DnsPod,
            customUrl = "https://doh.example/dns-query",
            imageCdnEnabled = true,
            imageCdnBase = "https://cdn.example.test",
        )
        val loaded = reduce(requested.state, SettingsEventV2.NetworkLoaded(persisted)).state.network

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
        val requested = reduce(SettingsStateV2(), SettingsEventV2.NetworkRequested).state
        val failed = reduce(requested, SettingsEventV2.NetworkLoadFailed("db locked")).state

        assertEquals("db locked", failed.network.loadError)
        assertFalse(failed.network.loading)
        assertFalse(failed.network.loaded, "controls must stay inert without persisted values")
        assertFalse(failed.network.controlsEnabled)

        // A retry is allowed because neither loaded nor loading is set.
        val retry = reduce(failed, SettingsEventV2.NetworkRequested)
        assertEquals(listOf(SettingsEffectV2.LoadNetwork), retry.effects)
        assertTrue(retry.state.network.loading)
    }

    @Test
    fun emissionDuringANetworkSaveDoesNotOverwriteTheOptimisticValue() {
        val pending = reduce(
            stateWith(),
            SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google),
        ).state
        val reduction = reduce(
            pending,
            SettingsEventV2.NetworkLoaded(NetworkSettingsV2()),
        )
        assertEquals(NetworkDohProviderV2.Google, reduction.state.network.provider)
        assertTrue(reduction.state.network.saving)
    }

    /* --------------------------------------------------------------------- */
    /* Provider selection                                                    */
    /* --------------------------------------------------------------------- */

    @Test
    fun providerSelectionSavesImmediatelyAndDropsTheOldDiagnostic() {
        val start = stateWith(
            loadedNetworkState().copy(testPhase = DohTestPhaseV2.Success(testDohResult)),
        )
        val reduction = reduce(start, SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.AdGuard))

        assertEquals(NetworkDohProviderV2.AdGuard, reduction.state.network.provider)
        assertTrue(reduction.state.network.saving)
        assertEquals(1L, reduction.state.network.revision)
        assertEquals(DohTestPhaseV2.Idle, reduction.state.network.testPhase)
        val effect = assertIs<SettingsEffectV2.SaveNetwork>(reduction.effects.single())
        assertEquals(NetworkDohProviderV2.AdGuard, effect.settings.provider)
        assertEquals(1L, effect.revision)
    }

    @Test
    fun selectingTheCurrentProviderEmitsNothing() {
        val start = stateWith()
        val reduction = reduce(start, SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Off))
        assertEquals(start, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun turningDohOffKeepsTheCustomUrlForLaterUse() {
        val custom = NetworkSettingsV2(
            provider = NetworkDohProviderV2.Custom,
            customUrl = "https://doh.example/dns-query",
        )
        val reduction = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Off),
        )
        val network = reduction.state.network

        assertEquals(NetworkDohProviderV2.Off, network.provider)
        assertNull(network.settings.dohEndpoint)
        // The stored URL survives: switching back to 自定义 must not lose it.
        assertEquals(custom.customUrl, network.settings.customUrl)
        assertEquals(custom.customUrl, network.customUrlDraft)
    }

    @Test
    fun failedProviderSaveRollsBackToThePersistedProvider() {
        val start = stateWith(loadedNetworkState(NetworkSettingsV2(provider = NetworkDohProviderV2.Cloudflare)))
        val pending = reduce(start, SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google)).state
        val rolledBack = reduce(pending, SettingsEventV2.NetworkSaveFailed(pending.network.revision, "只读存储"))

        assertEquals(NetworkDohProviderV2.Cloudflare, rolledBack.state.network.settings.provider)
        assertFalse(rolledBack.state.network.saving)
        assertEquals(
            SettingsFeedbackV2.Failed("只读存储"),
            rolledBack.state.network.feedback,
        )
    }

    @Test
    fun staleNetworkFailureDoesNotUndoANewerEdit() {
        val first = reduce(
            stateWith(),
            SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google),
        ).state
        val second = reduce(
            first,
            SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Cloudflare),
        ).state

        val reduction = reduce(second, SettingsEventV2.NetworkSaveFailed(first.network.revision, "old"))

        assertEquals(second, reduction.state)
    }

    @Test
    fun networkSaveSuccessKeepsTheLatestValueEvenWhenTheResultIsStale() {
        val first = reduce(
            stateWith(),
            SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google),
        )
        val second = reduce(
            first.state,
            SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Cloudflare),
        ).state
        val savedGoogle = NetworkSettingsV2(provider = NetworkDohProviderV2.Google)

        val reduction = reduce(
            second,
            SettingsEventV2.NetworkSaveSucceeded(first.state.network.revision, savedGoogle),
        )

        // The floor moved to the confirmed value, but the newer optimistic choice stays.
        assertEquals(savedGoogle, reduction.state.network.lastSaved)
        assertEquals(NetworkDohProviderV2.Cloudflare, reduction.state.network.provider)
        assertTrue(reduction.state.network.saving)
        assertNull(reduction.state.network.feedback)
    }

    @Test
    fun networkRevisionIsIndependentFromTheAppearanceRevision() {
        val start = stateWith()
        val themed = reduce(start, SettingsEventV2.ThemeSelected(ThreadThemeModeV2.Amoled)).state
        val network = reduce(themed, SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google)).state

        assertEquals(1L, network.revision)
        assertEquals(1L, network.network.revision)
    }

    /* --------------------------------------------------------------------- */
    /* Custom URL and CDN base: drafts vs commits                            */
    /* --------------------------------------------------------------------- */

    @Test
    fun typingACustomUrlIsADraftAndNeverWritesToThePort() {
        val custom = NetworkSettingsV2(
            provider = NetworkDohProviderV2.Custom,
            customUrl = "https://doh.example/dns-query",
        )
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEventV2.DohCustomUrlChanged("https://dns.example/resolve"),
        )

        assertTrue(typed.effects.isEmpty())
        assertEquals("https://dns.example/resolve", typed.state.network.customUrlDraft)
        assertTrue(typed.state.network.customUrlDirty)
        assertEquals(custom, typed.state.network.settings)
        assertNull(typed.state.network.customUrlError)
    }

    @Test
    fun committingAnInvalidCustomUrlReportsTheValidationErrorAndSavesNothing() {
        val custom = NetworkSettingsV2(provider = NetworkDohProviderV2.Custom, customUrl = "")
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEventV2.DohCustomUrlChanged("http://dns.example/dns-query"),
        ).state
        assertEquals("地址必须以 https:// 开头", typed.network.customUrlError)

        val committed = reduce(typed, SettingsEventV2.DohCustomUrlCommitted)

        assertTrue(committed.effects.isEmpty())
        assertEquals(
            SettingsFeedbackV2.Failed("地址必须以 https:// 开头"),
            committed.state.network.feedback,
        )
        assertEquals("", committed.state.network.settings.customUrl)
    }

    @Test
    fun committingAValidCustomUrlSavesTheTrimmedValue() {
        val custom = NetworkSettingsV2(provider = NetworkDohProviderV2.Custom, customUrl = "")
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEventV2.DohCustomUrlChanged("  https://dns.example/dns-query  "),
        ).state

        val committed = reduce(typed, SettingsEventV2.DohCustomUrlCommitted)

        val effect = assertIs<SettingsEffectV2.SaveNetwork>(committed.effects.single())
        assertEquals("https://dns.example/dns-query", effect.settings.customUrl)
        assertEquals(
            "https://dns.example/dns-query",
            committed.state.network.settings.customUrl,
        )
        assertFalse(committed.state.network.customUrlDirty)
    }

    @Test
    fun committingWithoutAChangeEmitsNothing() {
        val custom = NetworkSettingsV2(
            provider = NetworkDohProviderV2.Custom,
            customUrl = "https://doh.example/dns-query",
        )
        val reduction = reduce(stateWith(loadedNetworkState(custom)), SettingsEventV2.DohCustomUrlCommitted)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun cdnToggleSavesImmediatelyAndTheBaseNeedsACommit() {
        val toggled = reduce(stateWith(), SettingsEventV2.ImageCdnToggled(true))
        val effect = assertIs<SettingsEffectV2.SaveNetwork>(toggled.effects.single())
        assertTrue(effect.settings.imageCdnEnabled)
        assertTrue(toggled.state.network.saving)

        val typed = reduce(
            toggled.state,
            SettingsEventV2.ImageCdnBaseChanged("cdn.example.test"),
        )
        assertTrue(typed.effects.isEmpty())
        assertEquals("地址必须以 https:// 开头", typed.state.network.cdnBaseError)

        val committed = reduce(typed.state, SettingsEventV2.ImageCdnBaseCommitted)
        assertTrue(committed.effects.isEmpty(), "an invalid base must not reach the port")

        val fixed = reduce(
            typed.state,
            SettingsEventV2.ImageCdnBaseChanged("https://cdn.example.test"),
        ).state
        val saved = reduce(fixed, SettingsEventV2.ImageCdnBaseCommitted)
        val savedEffect = assertIs<SettingsEffectV2.SaveNetwork>(saved.effects.single())
        assertEquals("https://cdn.example.test", savedEffect.settings.imageCdnBase)
        assertTrue(savedEffect.settings.imageCdnEnabled)
    }

    @Test
    fun anEmptyCdnBaseIsValidBecauseItMeansNoRewrite() {
        val network = loadedNetworkState(NetworkSettingsV2(imageCdnEnabled = true))
        assertNull(network.cdnBaseError)
        assertFalse(network.cdnBaseDirty)

        val typed = reduce(
            stateWith(network),
            SettingsEventV2.ImageCdnBaseChanged(""),
        )
        assertTrue(typed.effects.isEmpty())
    }

    @Test
    fun networkSaveFailureRollsBackTheCdnToggle() {
        val pending = reduce(stateWith(), SettingsEventV2.ImageCdnToggled(true)).state
        val rolledBack = reduce(pending, SettingsEventV2.NetworkSaveFailed(pending.network.revision, null)).state

        assertFalse(rolledBack.network.settings.imageCdnEnabled)
        assertEquals(
            SettingsFeedbackV2.Failed("网络设置未保存，已恢复上一次的值"),
            rolledBack.network.feedback,
        )
    }

    /* --------------------------------------------------------------------- */
    /* Diagnostic                                                            */
    /* --------------------------------------------------------------------- */

    @Test
    fun testingResolvesThroughTheSelectedProviderAndAppliesTheResult() {
        val started = reduce(
            stateWith(loadedNetworkState(NetworkSettingsV2(provider = NetworkDohProviderV2.Cloudflare))),
            SettingsEventV2.TestDohRequested,
        )
        assertEquals(DohTestPhaseV2.Running, started.state.network.testPhase)
        val token = started.state.network.testToken
        val cloudflareEffect = assertIs<SettingsEffectV2.TestDoh>(started.effects.single())
        assertEquals(NetworkDohProviderV2.Cloudflare, cloudflareEffect.provider)
        assertEquals(cloudflareEffect.token, token)

        val done = reduce(started.state, SettingsEventV2.TestDohSucceeded(token, testDohResult)).state
        assertEquals(DohTestPhaseV2.Success(testDohResult), done.network.testPhase)
    }

    @Test
    fun theCustomDraftIsTestedBeforeItIsSaved() {
        val custom = NetworkSettingsV2(provider = NetworkDohProviderV2.Custom, customUrl = "")
        val typed = reduce(
            stateWith(loadedNetworkState(custom)),
            SettingsEventV2.DohCustomUrlChanged("https://dns.example/dns-query"),
        ).state

        val reduction = reduce(typed, SettingsEventV2.TestDohRequested)

        val effect = assertIs<SettingsEffectV2.TestDoh>(reduction.effects.single())
        assertEquals(NetworkDohProviderV2.Custom, effect.provider)
        assertEquals("https://dns.example/dns-query", effect.customUrl)
        // The draft is still unsaved; testing must not persist it.
        assertEquals("", reduction.state.network.settings.customUrl)
    }

    @Test
    fun aStaleDiagnosticCannotOverwriteTheCurrentOne() {
        val base = stateWith(loadedNetworkState(NetworkSettingsV2(provider = NetworkDohProviderV2.Cloudflare)))
        val first = reduce(base, SettingsEventV2.TestDohRequested).state
        val firstFailed = reduce(
            first,
            SettingsEventV2.TestDohFailed(first.network.testToken, "连接超时"),
        ).state

        // A new press after a finished test issues a new token.
        val second = reduce(firstFailed, SettingsEventV2.TestDohRequested).state
        assertEquals(DohTestPhaseV2.Running, second.network.testPhase)
        assertTrue(second.network.testToken > first.network.testToken)

        val stale = reduce(
            second,
            SettingsEventV2.TestDohSucceeded(first.network.testToken, testDohResult),
        )
        assertEquals(DohTestPhaseV2.Running, stale.state.network.testPhase)

        val failure = reduce(second, SettingsEventV2.TestDohFailed(second.network.testToken, "连接超时"))
        assertEquals(DohTestPhaseV2.Failure("连接超时"), failure.state.network.testPhase)
    }

    @Test
    fun testingIsRefusedWhenDohIsOffOrTheCustomUrlIsUnusable() {
        val off = reduce(stateWith(), SettingsEventV2.TestDohRequested)
        assertTrue(off.effects.isEmpty())
        assertEquals(
            DohTestPhaseV2.Failure("先选择一个 DoH 服务再测试"),
            off.state.network.testPhase,
        )

        val custom = stateWith(
            loadedNetworkState(NetworkSettingsV2(provider = NetworkDohProviderV2.Custom, customUrl = "")),
        )
        val unusable = reduce(custom, SettingsEventV2.TestDohRequested)
        assertTrue(unusable.effects.isEmpty())
        assertEquals(
            DohTestPhaseV2.Failure("请输入自定义 DoH 地址"),
            unusable.state.network.testPhase,
        )
    }

    @Test
    fun changingTheProviderOrTheUrlClearsTheResult() {
        val done = reduce(
            stateWith(loadedNetworkState(NetworkSettingsV2(provider = NetworkDohProviderV2.Cloudflare))),
            SettingsEventV2.TestDohRequested,
        ).state.let { state ->
            reduce(
                state,
                SettingsEventV2.TestDohSucceeded(state.network.testToken, testDohResult),
            ).state
        }
        assertEquals(DohTestPhaseV2.Success(testDohResult), done.network.testPhase)

        val switched = reduce(done, SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google)).state
        assertEquals(DohTestPhaseV2.Idle, switched.network.testPhase)

        val customDone = reduce(
            stateWith(loadedNetworkState(NetworkSettingsV2(
                provider = NetworkDohProviderV2.Custom,
                customUrl = "https://doh.example/dns-query",
            ))),
            SettingsEventV2.TestDohRequested,
        ).state.let { state ->
            reduce(state, SettingsEventV2.TestDohSucceeded(state.network.testToken, testDohResult)).state
        }
        val retyped = reduce(customDone, SettingsEventV2.DohCustomUrlChanged("https://doh.example/other")).state
        assertEquals(DohTestPhaseV2.Idle, retyped.network.testPhase)
    }

    @Test
    fun networkFeedbackCanBeDismissed() {
        val pending = reduce(stateWith(), SettingsEventV2.ImageCdnToggled(true)).state
        val failed = reduce(pending, SettingsEventV2.NetworkSaveFailed(pending.network.revision, "x")).state
        val cleared = reduce(failed, SettingsEventV2.DismissNetworkFeedback).state
        assertNull(cleared.network.feedback)
    }

    /* --------------------------------------------------------------------- */
    /* Validation helpers                                                    */
    /* --------------------------------------------------------------------- */

    @Test
    fun endpointValidationRejectsNonHttpsQueriesAndFragments() {
        assertNull(NetworkValidationV2.validateDohEndpoint("https://dns.example/dns-query"))
        assertEquals("请输入自定义 DoH 地址", NetworkValidationV2.validateDohEndpoint("   "))
        assertEquals("地址必须以 https:// 开头", NetworkValidationV2.validateDohEndpoint("http://x"))
        assertEquals("地址缺少主机名", NetworkValidationV2.validateDohEndpoint("https://"))
        assertEquals("地址缺少主机名", NetworkValidationV2.validateDohEndpoint("https:///path"))
        assertEquals("地址不能带查询参数", NetworkValidationV2.validateDohEndpoint("https://x.test/a?b=1"))
        assertEquals("地址不能带 # 片段", NetworkValidationV2.validateDohEndpoint("https://x.test/a#b"))
        assertEquals("地址不能包含空格", NetworkValidationV2.validateDohEndpoint("https://x.test/a b"))
    }

    @Test
    fun cdnBaseValidationAllowsBlankAndRequiresHttpsOtherwise() {
        assertNull(NetworkValidationV2.validateCdnBase(""))
        assertNull(NetworkValidationV2.validateCdnBase("https://cdn.example.test"))
        assertEquals(
            "地址必须以 https:// 开头",
            NetworkValidationV2.validateCdnBase("cdn.example.test"),
        )
    }

    @Test
    fun providerStorageKeysRoundTripAndUnknownValuesFallBackToOff() {
        NetworkDohProviderV2.options.forEach { provider ->
            assertEquals(provider, NetworkDohProviderV2.fromStorageKey(provider.storageKey))
        }
        assertEquals(NetworkDohProviderV2.Cloudflare, NetworkDohProviderV2.fromStorageKey(" CLOUDFLARE "))
        assertEquals(NetworkDohProviderV2.Off, NetworkDohProviderV2.fromStorageKey("unknown"))
        assertEquals(NetworkDohProviderV2.Off, NetworkDohProviderV2.fromStorageKey(null))
        // Reference presets (CFluxDo ships seven) plus Thread's AdGuard and the Off/Custom rows.
        assertEquals(10, NetworkDohProviderV2.options.size)
        assertEquals(NetworkDohProviderV2.Quad9, NetworkDohProviderV2.fromStorageKey("quad9"))
        assertEquals(NetworkDohProviderV2.AliDns, NetworkDohProviderV2.fromStorageKey("alidns"))
        assertEquals(NetworkDohProviderV2.DnsPub, NetworkDohProviderV2.fromStorageKey("dnspub"))
        assertEquals(
            NetworkDohProviderV2.CanadianShield,
            NetworkDohProviderV2.fromStorageKey("canadianshield"),
        )
    }

    @Test
    fun knownProvidersExposeTheirRealEndpoint() {
        assertEquals(
            "https://cloudflare-dns.com/dns-query",
            NetworkSettingsV2(provider = NetworkDohProviderV2.Cloudflare).dohEndpoint,
        )
        assertEquals(
            "https://dns.google/resolve",
            NetworkSettingsV2(provider = NetworkDohProviderV2.Google).dohEndpoint,
        )
        assertEquals(
            "https://doh.pub/dns-query",
            NetworkSettingsV2(provider = NetworkDohProviderV2.DnsPod).dohEndpoint,
        )
        assertEquals(
            "https://dns.adguard-dns.com/dns-query",
            NetworkSettingsV2(provider = NetworkDohProviderV2.AdGuard).dohEndpoint,
        )
        assertNull(NetworkSettingsV2(provider = NetworkDohProviderV2.Off).dohEndpoint)
        assertNull(
            NetworkSettingsV2(
                provider = NetworkDohProviderV2.Custom,
                customUrl = "not a url",
            ).dohEndpoint,
        )
    }

    /* --------------------------------------------------------------------- */
    /* Store: the same port the production adapter implements                */
    /* --------------------------------------------------------------------- */

    @Test
    fun storeLoadsPersistedNetworkSettingsOnStart() = runTest {
        val persisted = NetworkSettingsV2(
            provider = NetworkDohProviderV2.AdGuard,
            customUrl = "https://doh.example/dns-query",
            imageCdnEnabled = true,
        )
        val dependencies = FakeSettingsDependenciesV2(initialNetwork = persisted)
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertEquals(persisted, store.state.value.network.settings)
        assertEquals(persisted.customUrl, store.state.value.network.customUrlDraft)
        assertTrue(store.state.value.network.loaded)
    }

    @Test
    fun storePersistsDiscreteNetworkChangesAndReportsSaved() = runTest {
        val dependencies = FakeSettingsDependenciesV2()
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.DnsPod))
        runCurrent()

        assertEquals(NetworkDohProviderV2.DnsPod, dependencies.savedNetwork.last().provider)
        assertEquals(NetworkDohProviderV2.DnsPod, store.state.value.network.settings.provider)
        assertEquals(SettingsFeedbackV2.Saved, store.state.value.network.feedback)
        assertFalse(store.state.value.network.saving)
    }

    @Test
    fun storeRollsTheNetworkSliceBackWhenTheWriteFails() = runTest {
        val dependencies = FakeSettingsDependenciesV2(
            networkSaveResult = Result.failure(IllegalStateException("只读数据库")),
        )
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.Google))
        runCurrent()

        assertEquals(NetworkDohProviderV2.Off, store.state.value.network.settings.provider)
        assertEquals(
            SettingsFeedbackV2.Failed("只读数据库"),
            store.state.value.network.feedback,
        )
        // An appearance edit must not be needed for the network slice to recover.
        assertFalse(store.state.value.saving)
    }

    @Test
    fun storeRunsTheDiagnosticThroughThePort() = runTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialNetwork = NetworkSettingsV2(provider = NetworkDohProviderV2.Cloudflare),
        )
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.TestDohRequested)
        runCurrent()

        assertEquals(
            listOf(NetworkDohProviderV2.Cloudflare to ""),
            dependencies.testedDoh,
        )
        assertEquals(DohTestPhaseV2.Success(testDohResult), store.state.value.network.testPhase)
    }

    @Test
    fun storeSurfacesADiagnosticFailureWithoutThrowing() = runTest {
        val dependencies = FakeSettingsDependenciesV2(
            initialNetwork = NetworkSettingsV2(provider = NetworkDohProviderV2.Google),
            dohTestResult = Result.failure(IllegalStateException("DoH provider Google returned HTTP 503")),
        )
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsEventV2.TestDohRequested)
        runCurrent()

        assertEquals(
            DohTestPhaseV2.Failure("DoH provider Google returned HTTP 503"),
            store.state.value.network.testPhase,
        )
    }

    @Test
    fun storeReportsANetworkLoadFailureAndKeepsControlsInert() = runTest {
        val dependencies = FakeSettingsDependenciesV2(
            networkLoadFailure = IllegalStateException("db unavailable"),
        )
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertEquals("db unavailable", store.state.value.network.loadError)
        assertFalse(store.state.value.network.loaded)
        assertFalse(store.state.value.network.controlsEnabled)
    }

    @Test
    fun stopClosesThePortAndIgnoresLaterEvents() = runTest {
        val dependencies = FakeSettingsDependenciesV2()
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.stop()
        store.stop()

        assertTrue(dependencies.closed)
        val afterStop = store.state.value
        store.dispatch(SettingsEventV2.DohProviderSelected(NetworkDohProviderV2.AdGuard))
        assertEquals(afterStop, store.state.value)
    }

    @Test
    fun aSlowNetworkLoadDoesNotBlockTheAppearanceSlice() = runTest {
        val dependencies = FakeSettingsDependenciesV2(networkLoadDelayMs = 5_000L)
        val store = SettingsStoreV2(dependencies, backgroundScope)
        store.start()
        advanceTimeBy(1_000L)

        store.dispatch(SettingsEventV2.ThemeSelected(ThreadThemeModeV2.Amoled))
        runCurrent()

        assertEquals(ThemeMode.AMOLED, dependencies.saved.last().themeMode)
        assertFalse(store.state.value.network.loaded)
    }
}
