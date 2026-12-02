package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.label_activity_center
import thread.composeapp.generated.resources.label_activity_short
import thread.composeapp.generated.resources.label_completed
import thread.composeapp.generated.resources.s_149b3c638f
import thread.composeapp.generated.resources.s_39f95e3775
import thread.composeapp.generated.resources.s_59a9eb4e65
import thread.composeapp.generated.resources.s_ab0a804137

/** Page-level smoke coverage for [ActivityCenterPage] driven through the real DI graph. */
@OptIn(ExperimentalTestApi::class)
class ActivityCenterPageSmokeTest {

    private val failedItem = ActivityItem(
        id = "activity-1",
        kind = ActivityKind.REFRESH,
        state = ActivityState.FAILED,
        title = "Refresh failed for NMB",
        summary = "The source answered with an expired token",
        occurredAtEpochMillis = 1_700_000_000_000,
        sourceId = "nmb",
    )

    private fun activityDi(
        snapshot: ActivityCenterSnapshot,
        repository: FakeActivityCenterRepository = FakeActivityCenterRepository(snapshot),
    ): Pair<FakeActivityCenterRepository, org.kodein.di.DI> = repository to testAppDi {
        bindProvider<ActivityCenterRepository>(overrides = true) { repository }
    }

    @Test
    fun rendersScaffoldHeroFiltersAndActivityRows() = runComposeUiTest {
        val (_, di) = activityDi(ActivityCenterSnapshot(items = listOf(failedItem)))
        var screenTitle = ""
        var eyebrow = ""
        var subtitle = ""
        var attentionLabel = ""
        var attentionHero = ""
        setContent {
            PageTestHost(di = di, page = ActivityCenterPage) {
                screenTitle = stringResource(Res.string.label_activity_center)
                eyebrow = stringResource(Res.string.label_activity_short)
                subtitle = stringResource(Res.string.s_39f95e3775)
                attentionLabel = stringResource(Res.string.s_59a9eb4e65)
                attentionHero = stringResource(Res.string.s_ab0a804137, 1)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithText(eyebrow).assertIsDisplayed()
        onNodeWithText(subtitle).assertIsDisplayed()
        onNodeWithText(attentionLabel).assertExists()
        onNodeWithText(attentionHero).assertExists()

        val verticalList = onAllNodes(
            hasScrollAction() and SemanticsMatcher.keyIsDefined(
                SemanticsProperties.VerticalScrollAxisRange,
            ),
        )[0]
        verticalList.performScrollToNode(hasText("Refresh failed for NMB"))
        onNodeWithText("Refresh failed for NMB").assertIsDisplayed()
        onNodeWithText("The source answered with an expired token").assertIsDisplayed()
    }

    @Test
    fun filteringToHistoryEmptiesTheAttentionList() = runComposeUiTest {
        val (_, di) = activityDi(ActivityCenterSnapshot(items = listOf(failedItem)))
        var historyLabel = ""
        setContent {
            PageTestHost(di = di, page = ActivityCenterPage) {
                historyLabel = stringResource(Res.string.label_completed)
            }
        }
        waitForIdle()

        // "Completed" is both a filter chip and a metric label; drive the chip.
        onNode(isSelectable() and hasText(historyLabel)).performClick()
        waitForIdle()

        onNodeWithTag(ActivityCenterPage.STATE_SLOT_TAG).assertExists()
        onNodeWithText("Refresh failed for NMB").assertDoesNotExist()
    }

    @Test
    fun anEmptySnapshotKeepsTheShellAndTheEmptyStateSlot() = runComposeUiTest {
        val (_, di) = activityDi(ActivityCenterSnapshot())
        var screenTitle = ""
        setContent {
            PageTestHost(di = di, page = ActivityCenterPage) {
                screenTitle = stringResource(Res.string.label_activity_center)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithTag(ActivityCenterPage.STATE_SLOT_TAG).assertExists()
        onNodeWithText("Refresh failed for NMB").assertDoesNotExist()
    }

    @Test
    fun clearCompletedActionReachesTheRepository() = runComposeUiTest {
        val (repository, di) = activityDi(ActivityCenterSnapshot())
        var clearLabel = ""
        setContent {
            PageTestHost(di = di, page = ActivityCenterPage) {
                clearLabel = stringResource(Res.string.s_149b3c638f)
            }
        }
        waitForIdle()

        onNodeWithText(clearLabel).performClick()
        waitUntil(timeoutMillis = 10_000) { repository.clearCalls == 1 }

        assertEquals(1, repository.clearCalls)
    }

    private class FakeActivityCenterRepository(
        snapshot: ActivityCenterSnapshot,
    ) : ActivityCenterRepository {
        private val state = MutableStateFlow(snapshot)
        var clearCalls = 0

        override fun observe(): Flow<ActivityCenterSnapshot> = state

        override suspend fun clearCompletedActions() {
            clearCalls += 1
        }
    }
}
