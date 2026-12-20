package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.intake.ClipboardIntakeEvent
import ai.saniou.thread.feature.intake.ClipboardIntakeStore
import ai.saniou.thread.feature.intake.ClipboardSuppressedKey
import ai.saniou.thread.feature.intake.clipboardFingerprint
import ai.saniou.thread.feature.settings.SettingsAppearanceMapper
import ai.saniou.thread.ui.pages.intake.CLIPBOARD_OFFER_DISMISS_TAG
import ai.saniou.thread.ui.pages.intake.CLIPBOARD_OFFER_OPEN_TAG
import ai.saniou.thread.ui.pages.intake.CLIPBOARD_OFFER_SUPPRESS_TAG
import ai.saniou.thread.ui.pages.intake.CLIPBOARD_OFFER_TAG
import ai.saniou.thread.ui.pages.intake.ClipboardOfferCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * The clipboard offer over the real [ClipboardIntakeStore] + reducer and an in-memory
 * settings document: the card's three buttons dispatch the real events, and suppression is
 * persisted through the store rather than held in the card.
 */
@OptIn(ExperimentalTestApi::class)
class ClipboardOfferTest {

    private val url = "https://linux.do/t/topic/123"

    @Test
    fun theCardRendersTheOfferAndItsThreeActions() = runDesktopComposeUiTest(width = 1000, height = 800) {
        val settings = IntakeSettings()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = ClipboardIntakeStore(settings, scope)
        store.start()
        val opened = mutableListOf<String>()

        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                OfferHost(store = store, onOpen = { opened += it })
            }
        }
        waitForIdle()
        store.dispatch(ClipboardIntakeEvent.Offer(url))
        waitForIdle()

        onNodeWithTag(CLIPBOARD_OFFER_TAG).assertExists()
        onNodeWithText(url).assertExists()
        onNodeWithTag(CLIPBOARD_OFFER_OPEN_TAG).assertExists()
        onNodeWithTag(CLIPBOARD_OFFER_DISMISS_TAG).assertExists()
        onNodeWithTag(CLIPBOARD_OFFER_SUPPRESS_TAG).assertExists()
        assertTrue(opened.isEmpty(), "rendering the offer must not open anything")
        scope.cancel()
    }

    @Test
    fun openAcceptsTheOfferAndReportsTheDisplayedUrl() = runDesktopComposeUiTest(width = 1000, height = 800) {
        val settings = IntakeSettings()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = ClipboardIntakeStore(settings, scope)
        store.start()
        val opened = mutableListOf<String>()

        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                OfferHost(store = store, onOpen = { opened += it })
            }
        }
        waitForIdle()
        store.dispatch(ClipboardIntakeEvent.Offer(url))
        waitForIdle()

        onNodeWithTag(CLIPBOARD_OFFER_OPEN_TAG).performClick()
        waitForIdle()

        assertEquals(listOf(url), opened)
        assertEquals(null, store.state.value.offer, "Accept clears the offer")
        assertTrue(store.state.value.suppressed.isEmpty(), "Accept must not suppress the link")
        onNodeWithTag(CLIPBOARD_OFFER_TAG).assertDoesNotExist()
        scope.cancel()
    }

    @Test
    fun dismissClearsTheOfferWithoutSuppressingOrPersistingAnything() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val settings = IntakeSettings()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val store = ClipboardIntakeStore(settings, scope)
            store.start()
            val opened = mutableListOf<String>()

            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    OfferHost(store = store, onOpen = { opened += it })
                }
            }
            waitForIdle()
            store.dispatch(ClipboardIntakeEvent.Offer(url))
            waitForIdle()

            onNodeWithTag(CLIPBOARD_OFFER_DISMISS_TAG).performClick()
            waitForIdle()

            assertTrue(opened.isEmpty(), "取消 must not open the offered link")
            assertEquals(null, store.state.value.offer)
            assertTrue(store.state.value.suppressed.isEmpty(), "取消 must not remember the link")
            assertEquals(null, settings.values[ClipboardSuppressedKey])
            onNodeWithTag(CLIPBOARD_OFFER_TAG).assertDoesNotExist()
            scope.cancel()
        }

    @Test
    fun suppressRemembersTheFingerprintAndPersistsItThroughTheStore() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val settings = IntakeSettings()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val store = ClipboardIntakeStore(settings, scope)
            store.start()
            val opened = mutableListOf<String>()

            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    OfferHost(store = store, onOpen = { opened += it })
                }
            }
            waitForIdle()
            store.dispatch(ClipboardIntakeEvent.Offer(url))
            waitForIdle()

            onNodeWithTag(CLIPBOARD_OFFER_SUPPRESS_TAG).performClick()
            waitForIdle()

            val fingerprint = clipboardFingerprint(url)!!
            assertTrue(opened.isEmpty(), "不再提示 must not open the link")
            assertEquals(null, store.state.value.offer)
            assertTrue(fingerprint in store.state.value.suppressed)
            @Suppress("UNCHECKED_CAST")
            val persisted = settings.values[ClipboardSuppressedKey] as List<String>?
            assertEquals(listOf(fingerprint), persisted)
            onNodeWithTag(CLIPBOARD_OFFER_TAG).assertDoesNotExist()

            // A suppressed link is never offered again.
            store.dispatch(ClipboardIntakeEvent.Offer(url))
            waitForIdle()
            assertEquals(null, store.state.value.offer)
            onNodeWithTag(CLIPBOARD_OFFER_TAG).assertDoesNotExist()
            scope.cancel()
        }

    @Test
    fun theIntakeSwitchIsAPersistedAppearancePreference() {
        assertTrue(AppearancePreferences().clipboardIntakeEnabled)
        val disabled = SettingsAppearanceMapper.withClipboardIntakeEnabled(
            AppearancePreferences(),
            enabled = false,
        )
        assertFalse(disabled.clipboardIntakeEnabled)
    }
}

/** Mirrors the workspace wiring: collect the store state and render the card on an offer. */
@Composable
private fun OfferHost(store: ClipboardIntakeStore, onOpen: (String) -> Unit) {
    val state by store.state.collectAsState()
    val offer = state.offer ?: return
    ClipboardOfferCard(
        offer = offer,
        onOpen = {
            store.dispatch(ClipboardIntakeEvent.Accept)
            onOpen(offer.url)
        },
        onDismiss = { store.dispatch(ClipboardIntakeEvent.Dismiss) },
        onSuppress = { store.dispatch(ClipboardIntakeEvent.SuppressCurrent) },
    )
}

/** Minimal in-memory [SettingsRepository]; only the suppression key is ever touched. */
private class IntakeSettings(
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
