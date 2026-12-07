package ai.saniou.thread.v2.consent

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.domain.repository.ConsentRepository
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The mount, not the screen: `ConsentGateV2` was fully built and never placed, so these tests
 * drive [ConsentOverlayV2] and assert what the app root would see.
 *
 * The three properties that matter are all here: it appears only while something has never
 * been asked about, both buttons record an answer (a "later" that re-asks is the defect this
 * exists to prevent), and the write is scoped to the services actually shown.
 */
@OptIn(ExperimentalTestApi::class)
class ConsentOverlayV2Test {

    private val update = ThreadThirdPartyServices.first()

    @Test
    fun anUnaskedServiceMountsTheGate() = runComposeUiTest {
        val repository = FakeConsentRepository()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(repository = repository)
            }
        }
        waitForIdle()

        onNodeWithTag("consent-gate").assertExists()
        onNodeWithText(update.name).assertExists()
    }

    @Test
    fun anAnsweredServiceDoesNotReask() = runComposeUiTest {
        val repository = FakeConsentRepository(
            initial = ConsentState(asked = setOf(update.id), consented = emptySet()),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(repository = repository)
            }
        }
        waitForIdle()

        // A decline is an answer; re-asking every launch trains the user to click through.
        onNodeWithTag("consent-gate").assertDoesNotExist()
    }

    @Test
    fun acceptingRecordsTheAnswerForTheShownServicesOnly() = runComposeUiTest {
        val repository = FakeConsentRepository()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(repository = repository)
            }
        }
        waitForIdle()

        onNodeWithTag("consent-accept").performClick()
        waitForIdle()

        assertEquals(listOf(listOf(update.id) to true), repository.answers)
        assertEquals(setOf(update.id), repository.current().consented)
        onNodeWithTag("consent-gate").assertDoesNotExist()
    }

    @Test
    fun decliningIsPersistedAsAnAnswer() = runComposeUiTest {
        val repository = FakeConsentRepository()
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(repository = repository)
            }
        }
        waitForIdle()

        onNodeWithTag("consent-decline").performClick()
        waitForIdle()

        assertEquals(listOf(listOf(update.id) to false), repository.answers)
        assertEquals(setOf(update.id), repository.current().asked)
        assertTrue(repository.current().consented.isEmpty())
    }

    @Test
    fun aNullRepositoryNeverMountsTheGate() = runComposeUiTest {
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(repository = null)
            }
        }
        waitForIdle()

        onNodeWithTag("consent-gate").assertDoesNotExist()
    }

    @Test
    fun aCatalogGrowthOnlyAsksAboutTheNewEntry() = runComposeUiTest {
        val added = ThirdPartyService(id = "new-one", name = "新服务", summary = "只列出新增项")
        val repository = FakeConsentRepository(
            initial = ConsentState(
                asked = setOf(update.id),
                consented = setOf(update.id),
            ),
        )
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(
                    repository = repository,
                    catalog = ThreadThirdPartyServices + added,
                )
            }
        }
        waitForIdle()

        onNodeWithText("新增了需要说明的第三方服务").assertExists()
        onNodeWithText("新服务").assertExists()
        // The already-answered entry is not re-presented.
        onNodeWithText(update.name).assertDoesNotExist()
    }

    @Test
    fun aFailedWriteDoesNotClaimSuccess() = runComposeUiTest {
        val repository = FakeConsentRepository(failWrites = true)
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                ConsentOverlayV2(repository = repository)
            }
        }
        waitForIdle()

        onNodeWithTag("consent-accept").performClick()
        waitForIdle()

        assertFalse(repository.current().isAsked(update.id))
        // Nothing was stored, so the gate comes back instead of a silent success.
        onNodeWithTag("consent-gate").assertExists()
    }
}

/** In-memory [ConsentRepository] with the same answer semantics as the settings-backed one. */
private class FakeConsentRepository(
    initial: ConsentState = ConsentState(),
    private val failWrites: Boolean = false,
) : ConsentRepository {
    private val state = MutableStateFlow(initial)
    val answers: MutableList<Pair<List<String>, Boolean>> = mutableListOf()

    override fun observe(): Flow<ConsentState> = state

    override suspend fun current(): ConsentState = state.value

    override suspend fun answer(services: Collection<ThirdPartyService>, consented: Boolean) {
        answers += services.map { it.id } to consented
        if (failWrites) error("consent write refused")
        state.value = state.value.answered(services, consented)
    }

    override suspend fun allows(serviceId: String): Boolean {
        val service = ThreadThirdPartyServices.firstOrNull { it.id == serviceId } ?: return false
        return state.value.allows(service)
    }
}
