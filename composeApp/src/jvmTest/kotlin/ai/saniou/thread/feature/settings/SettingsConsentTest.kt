package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.consent.ConsentServiceIds
import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.feature.TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The 第三方服务 row the consent gate's copy promises.
 *
 * The tests are deliberately split: reducer/store tests pin the failure paths (a write that
 * fails must say so and leave the status untouched), and one Compose test pins that the row
 * exists with a real control — the defect was a *missing* row, which only a rendered screen
 * can prove.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsConsentTest {

    private val update = ThreadThirdPartyServices.first { it.id == ConsentServiceIds.Update }

    @Test
    fun anUnansweredServiceReadsAsNotAskedAndGrantsNothing() {
        val state = SettingsConsent(loaded = true)

        assertEquals(ConsentStatus.NotAsked, state.status(update))
        assertFalse(state.allows(update))
    }

    @Test
    fun aConsentedServiceReadsAsConsentedAndAllowsItsHosts() {
        val state = SettingsConsent(
            loaded = true,
            state = ConsentState(
                asked = setOf(update.id),
                consented = setOf(update.id),
            ),
        )

        assertEquals(ConsentStatus.Consented, state.status(update))
        assertTrue(state.allows(update))
    }

    @Test
    fun anExplicitDeclineIsRememberedAsDeclined() {
        val state = SettingsConsent(
            loaded = true,
            state = ConsentState(asked = setOf(update.id), consented = emptySet()),
        )

        assertEquals(ConsentStatus.Declined, state.status(update))
        assertFalse(state.allows(update))
    }

    @Test
    fun answeringIsNotOptimisticAndEmitsOneSave() {
        val loaded = SettingsState(consent = SettingsConsent(loaded = true))

        val reduction = SettingsReducer.reduce(
            loaded,
            ConsentEvent.ConsentAnswerChanged(update.id, consented = true),
        )

        // The status must not claim consent before the repository confirmed it.
        assertEquals(ConsentStatus.NotAsked, reduction.state.consent.status(update))
        assertEquals(update.id, reduction.state.consent.pendingServiceId)
        assertEquals(
            listOf(SettingsEffect.SaveConsent(update, consented = true, revision = 1)),
            reduction.effects,
        )
    }

    @Test
    fun aFailedWriteSaysSoAndLeavesTheStatusAlone() {
        val loaded = SettingsState(consent = SettingsConsent(loaded = true))
        val pending = SettingsReducer.reduce(
            loaded,
            ConsentEvent.ConsentAnswerChanged(update.id, consented = true),
        ).state

        val reduction = SettingsReducer.reduce(
            pending,
            ConsentEvent.ConsentSaveFailed(
                serviceId = update.id,
                revision = 1,
                message = "磁盘只读",
            ),
        )

        assertEquals(ConsentStatus.NotAsked, reduction.state.consent.status(update))
        assertNull(reduction.state.consent.pendingServiceId)
        val feedback = reduction.state.consent.feedback
        assertTrue(feedback is SettingsFeedback.Failed)
        assertEquals("磁盘只读", (feedback as SettingsFeedback.Failed).message)
    }

    @Test
    fun revokingAnAlreadyConsentedServiceReallyRemovesTheConsent() = runTest {
        val dependencies = FakeSettingsDependencies(
            initialConsent = ConsentState(
                asked = setOf(update.id),
                consented = setOf(update.id),
            ),
        )
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()
        assertTrue(store.state.value.consent.allows(update))

        store.dispatch(ConsentEvent.ConsentAnswerChanged(update.id, consented = false))
        runCurrent()

        assertEquals(listOf(listOf(update.id) to false), dependencies.consent.answers)
        assertFalse(store.state.value.consent.allows(update))
        assertEquals(ConsentStatus.Declined, store.state.value.consent.status(update))
        store.stop()
    }

    @Test
    fun aWriteFailureReachesTheReaderAndKeepsTheStoredAnswer() = runTest {
        val dependencies = FakeSettingsDependencies(
            initialConsent = ConsentState(
                asked = setOf(update.id),
                consented = setOf(update.id),
            ),
        )
        dependencies.consent.writeResult = Result.failure(IllegalStateException("设置库只读"))
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(ConsentEvent.ConsentAnswerChanged(update.id, consented = false))
        runCurrent()

        val feedback = store.state.value.consent.feedback
        assertTrue(feedback is SettingsFeedback.Failed)
        assertEquals("设置库只读", (feedback as SettingsFeedback.Failed).message)
        // Nothing was written, so the transport gate still sees the old consent.
        assertTrue(store.state.value.consent.allows(update))
        store.stop()
    }

    @Test
    fun aPortWithoutConsentWiringReportsItInsteadOfAnEmptyList() = runTest {
        val dependencies = FakeSettingsDependencies()
        dependencies.consent.readFailure = IllegalStateException("第三方服务未接线")
        val store = SettingsStore(dependencies, backgroundScope)
        store.start()
        runCurrent()

        assertEquals("第三方服务未接线", store.state.value.consent.loadError)
        assertFalse(store.state.value.consent.loaded)
        store.stop()
    }

    @Test
    fun theNetworkSectionRendersTheThirdPartyServicesRow() = runComposeUiTest {
        setContent {
            TestTheme(width = 1280.dp, height = 900.dp) {
                SettingsConsentSection(
                    consent = SettingsConsent(loaded = true),
                    enabled = true,
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithText("第三方服务").assertExists()
        onNodeWithText(update.name).assertExists()
        onNodeWithTag("settings-consent-${update.id}").assertExists()
        onNodeWithTag("settings-consent-accept-${update.id}").assertExists()
        // The gate's copy names this row; the row must explain what it is for.
        onNodeWithText(update.summary).assertExists()
    }

    @Test
    fun aConsentedRowOffersRevocation() = runComposeUiTest {
        val events = mutableListOf<SettingsEvent>()
        setContent {
            TestTheme(width = 1280.dp, height = 900.dp) {
                SettingsConsentSection(
                    consent = SettingsConsent(
                        loaded = true,
                        state = ConsentState(
                            asked = setOf(update.id),
                            consented = setOf(update.id),
                        ),
                    ),
                    enabled = true,
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithTag("settings-consent-decline-${update.id}").performClick()
        waitForIdle()

        assertEquals(
            listOf<SettingsEvent>(ConsentEvent.ConsentAnswerChanged(update.id, consented = false)),
            events.toList(),
        )
    }
}
