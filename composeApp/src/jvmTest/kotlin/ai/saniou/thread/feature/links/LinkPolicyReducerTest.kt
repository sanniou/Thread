package ai.saniou.thread.feature.links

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

class LinkPolicyReducerTest {

    private fun state(
        preference: LinkOpenPreference = LinkOpenPreference.Ask,
        rules: LinkRules = LinkRules.Empty,
    ) = LinkPolicyState(preference = preference, rules = rules, loaded = true)

    @Test
    fun requestOnAPlainLinkWithAskRaisesTheConfirmInsteadOfOpening() {
        val reduction = LinkPolicyReducer.reduce(
            state(),
            LinkPolicyEvent.Request("https://other.test/t/1"),
        )
        assertNull(reduction.effects.firstOrNull { it is LinkPolicyEffect.Open })
        val pending = assertNotNull(reduction.state.pending)
        assertEquals("https://other.test/t/1", pending.url)
        assertEquals(LinkRisk.Normal, pending.risk)
    }

    @Test
    fun requestOnAPlainLinkWithARememberedPreferenceOpensWithoutAsking() {
        val reduction = LinkPolicyReducer.reduce(
            state(preference = LinkOpenPreference.InApp),
            LinkPolicyEvent.Request("https://other.test/t/1"),
        )
        assertNull(reduction.state.pending)
        assertEquals(
            listOf(LinkPolicyEffect.Open("https://other.test/t/1", LinkOpenChoice.InApp)),
            reduction.effects,
        )
    }

    @Test
    fun aBlockedLinkIsNeverOpenedEvenByAProgrammaticResolve() {
        val blocked = state(rules = LinkRules(blocked = listOf("evil.test")))
        val raised = LinkPolicyReducer.reduce(blocked, LinkPolicyEvent.Request("https://evil.test/x"))
        assertEquals(LinkRisk.Blocked, assertNotNull(raised.state.pending).risk)
        assertTrue(raised.effects.isEmpty())

        val resolved = LinkPolicyReducer.reduce(
            raised.state,
            LinkPolicyEvent.Resolve(LinkOpenChoice.InApp),
        )
        assertTrue(resolved.effects.isEmpty(), "a blocked link must not open")
        assertNull(resolved.state.pending)
    }

    @Test
    fun cancelClosesTheSheetAndOpensNothing() {
        val raised = LinkPolicyReducer.reduce(
            state(),
            LinkPolicyEvent.Request("https://other.test/t/1"),
        )
        val cancelled = LinkPolicyReducer.reduce(raised.state, LinkPolicyEvent.Cancel)
        assertNull(cancelled.state.pending)
        assertTrue(cancelled.effects.isEmpty())
    }

    @Test
    fun aNonHttpRequestIsIgnoredEntirely() {
        listOf("thread://thread/1", "javascript:alert(1)", "file:///etc/passwd", "  ").forEach { url ->
            val reduction = LinkPolicyReducer.reduce(state(), LinkPolicyEvent.Request(url))
            assertNull(reduction.state.pending, "$url must not raise a confirm")
            assertTrue(reduction.effects.isEmpty(), "$url must not open")
        }
    }

    @Test
    fun aLateLoadDoesNotOverwriteAPreferenceTheUserJustChose() {
        val remembered = LinkPolicyReducer.reduce(
            state(preference = LinkOpenPreference.Ask),
            LinkPolicyEvent.SetPreference(LinkOpenPreference.System),
        )
        val late = LinkPolicyReducer.reduce(
            remembered.state,
            LinkPolicyEvent.Loaded(LinkOpenPreference.InApp, LinkRules.Empty),
        )
        assertEquals(LinkOpenPreference.System, late.state.preference)
        assertTrue(late.effects.isEmpty(), "a late load must not persist anything")
    }

    @Test
    fun settingAPreferenceEmitsExactlyOnePersistEffect() {
        val reduction = LinkPolicyReducer.reduce(
            state(),
            LinkPolicyEvent.SetPreference(LinkOpenPreference.InApp),
        )
        assertEquals(
            listOf(LinkPolicyEffect.PersistPreference(LinkOpenPreference.InApp)),
            reduction.effects,
        )
    }
}

class LinkPolicyStoreTest {

    @Test
    fun requestOpensThroughTheInjectedDestinationAndNeverInventsOne() = runTest {
        val openedInApp = mutableListOf<String>()
        val openedExternal = mutableListOf<String>()
        val store = LinkPolicyStore(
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
        store.resolve(LinkOpenChoice.System)
        assertEquals(listOf("https://other.test/t/1"), openedExternal)
        assertTrue(openedInApp.isEmpty())
    }

    @Test
    fun rememberAndResolvePersistsThenOpensThePendingLink() = runTest {
        val settings = RecordingSettings()
        val opened = mutableListOf<String>()
        val store = LinkPolicyStore(
            settings = settings,
            scope = this,
            openInApp = { opened += it },
            openExternal = {},
        )
        store.start()

        store.request("https://other.test/t/1")
        store.rememberAndResolve(LinkOpenPreference.InApp)
        advanceUntilIdle()

        assertEquals(listOf("https://other.test/t/1"), opened)
        assertEquals(LinkOpenPreference.InApp, store.state.value.preference)
        assertEquals(
            LinkOpenPreference.InApp,
            settings.values[LinkPolicySettingsKeys.Preference],
        )
    }

    @Test
    fun startRestoresThePersistedPreferenceAndRules() = runTest {
        val settings = RecordingSettings(
            mutableMapOf(
                LinkPolicySettingsKeys.Preference to LinkOpenPreference.System,
                LinkPolicySettingsKeys.Rules to LinkRules(blocked = listOf("evil.test")),
            ),
        )
        val store = LinkPolicyStore(settings, this, openInApp = {}, openExternal = {})
        store.start()
        advanceUntilIdle()

        assertEquals(LinkOpenPreference.System, store.state.value.preference)
        assertEquals(LinkRisk.Blocked, store.state.value.riskOf("https://evil.test/x"))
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
