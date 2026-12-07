package ai.saniou.thread.v2.links

import ai.saniou.thread.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkPolicyReducerV2Test {

    private fun state(
        preference: LinkOpenPreferenceV2 = LinkOpenPreferenceV2.Ask,
        rules: LinkRulesV2 = LinkRulesV2.Empty,
    ) = LinkPolicyStateV2(preference = preference, rules = rules, loaded = true)

    @Test
    fun requestOnAPlainLinkWithAskRaisesTheConfirmInsteadOfOpening() {
        val reduction = LinkPolicyReducerV2.reduce(
            state(),
            LinkPolicyEventV2.Request("https://other.test/t/1"),
        )
        assertNull(reduction.effects.firstOrNull { it is LinkPolicyEffectV2.Open })
        val pending = assertNotNull(reduction.state.pending)
        assertEquals("https://other.test/t/1", pending.url)
        assertEquals(LinkRiskV2.Normal, pending.risk)
    }

    @Test
    fun requestOnAPlainLinkWithARememberedPreferenceOpensWithoutAsking() {
        val reduction = LinkPolicyReducerV2.reduce(
            state(preference = LinkOpenPreferenceV2.InApp),
            LinkPolicyEventV2.Request("https://other.test/t/1"),
        )
        assertNull(reduction.state.pending)
        assertEquals(
            listOf(LinkPolicyEffectV2.Open("https://other.test/t/1", LinkOpenChoiceV2.InApp)),
            reduction.effects,
        )
    }

    @Test
    fun aBlockedLinkIsNeverOpenedEvenByAProgrammaticResolve() {
        val blocked = state(rules = LinkRulesV2(blocked = listOf("evil.test")))
        val raised = LinkPolicyReducerV2.reduce(blocked, LinkPolicyEventV2.Request("https://evil.test/x"))
        assertEquals(LinkRiskV2.Blocked, assertNotNull(raised.state.pending).risk)
        assertTrue(raised.effects.isEmpty())

        val resolved = LinkPolicyReducerV2.reduce(
            raised.state,
            LinkPolicyEventV2.Resolve(LinkOpenChoiceV2.InApp),
        )
        assertTrue(resolved.effects.isEmpty(), "a blocked link must not open")
        assertNull(resolved.state.pending)
    }

    @Test
    fun cancelClosesTheSheetAndOpensNothing() {
        val raised = LinkPolicyReducerV2.reduce(
            state(),
            LinkPolicyEventV2.Request("https://other.test/t/1"),
        )
        val cancelled = LinkPolicyReducerV2.reduce(raised.state, LinkPolicyEventV2.Cancel)
        assertNull(cancelled.state.pending)
        assertTrue(cancelled.effects.isEmpty())
    }

    @Test
    fun aNonHttpRequestIsIgnoredEntirely() {
        listOf("thread://thread/1", "javascript:alert(1)", "file:///etc/passwd", "  ").forEach { url ->
            val reduction = LinkPolicyReducerV2.reduce(state(), LinkPolicyEventV2.Request(url))
            assertNull(reduction.state.pending, "$url must not raise a confirm")
            assertTrue(reduction.effects.isEmpty(), "$url must not open")
        }
    }

    @Test
    fun aLateLoadDoesNotOverwriteAPreferenceTheUserJustChose() {
        val remembered = LinkPolicyReducerV2.reduce(
            state(preference = LinkOpenPreferenceV2.Ask),
            LinkPolicyEventV2.SetPreference(LinkOpenPreferenceV2.System),
        )
        val late = LinkPolicyReducerV2.reduce(
            remembered.state,
            LinkPolicyEventV2.Loaded(LinkOpenPreferenceV2.InApp, LinkRulesV2.Empty),
        )
        assertEquals(LinkOpenPreferenceV2.System, late.state.preference)
        assertTrue(late.effects.isEmpty(), "a late load must not persist anything")
    }

    @Test
    fun settingAPreferenceEmitsExactlyOnePersistEffect() {
        val reduction = LinkPolicyReducerV2.reduce(
            state(),
            LinkPolicyEventV2.SetPreference(LinkOpenPreferenceV2.InApp),
        )
        assertEquals(
            listOf(LinkPolicyEffectV2.PersistPreference(LinkOpenPreferenceV2.InApp)),
            reduction.effects,
        )
    }
}

class LinkPolicyStoreV2Test {

    @Test
    fun requestOpensThroughTheInjectedDestinationAndNeverInventsOne() = runTest {
        val openedInApp = mutableListOf<String>()
        val openedExternal = mutableListOf<String>()
        val store = LinkPolicyStoreV2(
            settings = null,
            scope = this,
            openInApp = { openedInApp += it },
            openExternal = { openedExternal += it },
        )
        store.start()

        store.request("https://other.test/t/1")
        assertEquals(1, store.state.value.pending?.let { 1 } ?: 0)
        assertTrue(openedInApp.isEmpty() && openedExternal.isEmpty())

        store.cancel()
        assertTrue(openedInApp.isEmpty(), "cancel must not open anything")
        assertTrue(openedExternal.isEmpty())

        store.request("https://other.test/t/1")
        store.resolve(LinkOpenChoiceV2.System)
        assertEquals(listOf("https://other.test/t/1"), openedExternal)
        assertTrue(openedInApp.isEmpty())
    }

    @Test
    fun rememberAndResolvePersistsThenOpensThePendingLink() = runTest {
        val settings = RecordingSettings()
        val opened = mutableListOf<String>()
        val store = LinkPolicyStoreV2(
            settings = settings,
            scope = this,
            openInApp = { opened += it },
            openExternal = {},
        )
        store.start()

        store.request("https://other.test/t/1")
        store.rememberAndResolve(LinkOpenPreferenceV2.InApp)
        advanceUntilIdle()

        assertEquals(listOf("https://other.test/t/1"), opened)
        assertEquals(LinkOpenPreferenceV2.InApp, store.state.value.preference)
        assertEquals(
            LinkOpenPreferenceV2.InApp,
            settings.values[LinkPolicySettingsKeysV2.Preference],
        )
    }

    @Test
    fun startRestoresThePersistedPreferenceAndRules() = runTest {
        val settings = RecordingSettings(
            mutableMapOf(
                LinkPolicySettingsKeysV2.Preference to LinkOpenPreferenceV2.System,
                LinkPolicySettingsKeysV2.Rules to LinkRulesV2(blocked = listOf("evil.test")),
            ),
        )
        val store = LinkPolicyStoreV2(settings, this, openInApp = {}, openExternal = {})
        store.start()
        advanceUntilIdle()

        assertEquals(LinkOpenPreferenceV2.System, store.state.value.preference)
        assertEquals(LinkRiskV2.Blocked, store.state.value.riskOf("https://evil.test/x"))
    }
}

/** Minimal in-memory [SettingsRepository]; only the two link keys are ever touched. */
private class RecordingSettings(
    val values: MutableMap<String, Any> = mutableMapOf(),
) : SettingsRepository {
    private val revision = MutableStateFlow(0)

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        if (value == null) values.remove(key) else values[key] = value
        revision.value += 1
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        revision.map { values[key] as T? }
}
