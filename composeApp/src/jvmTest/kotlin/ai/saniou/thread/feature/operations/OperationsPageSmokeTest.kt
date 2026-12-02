package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.DiagnosticExport
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_refresh
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_needs_attention
import thread.composeapp.generated.resources.label_source_ops
import thread.composeapp.generated.resources.s_2426432239
import thread.composeapp.generated.resources.s_5faee8f507
import thread.composeapp.generated.resources.s_6d1fac16bc
import thread.composeapp.generated.resources.s_be19319228
import thread.composeapp.generated.resources.s_d4289269a4
import thread.composeapp.generated.resources.s_d439a278bc

/** Page-level smoke coverage for [OperationsPage] driven through the real DI graph. */
@OptIn(ExperimentalTestApi::class)
class OperationsPageSmokeTest {

    private val forumSource = SourceHealth(
        id = "source-nmb",
        name = "NMB source",
        kind = ContentSourceKind.FORUM,
        state = SourceOperationalState.READY,
        enabled = true,
        primaryItemCount = 7,
    )

    private fun operationsDi(
        snapshot: OperationsSnapshot,
        executor: ProductActionExecutor = FakeProductActionExecutor(),
    ) = testAppDi {
        bindProvider<OperationsRepository>(overrides = true) {
            FakeOperationsRepository(snapshot)
        }
        bindProvider<ProductActionExecutor>(overrides = true) { executor }
    }

    @Test
    fun rendersScaffoldHeroFiltersAndSourceCards() = runComposeUiTest {
        val di = operationsDi(
            OperationsSnapshot(
                sources = listOf(forumSource),
                cachedItemCount = 7,
                storageDirectory = "/tmp/thread",
            ),
        )
        var screenTitle = ""
        var eyebrow = ""
        var subtitle = ""
        var heroTitle = ""
        var metric = ""
        var allLabel = ""
        var attentionLabel = ""
        var forumLabel = ""
        var refreshLabel = ""
        setContent {
            PageTestHost(di = di, page = OperationsPage) {
                screenTitle = stringResource(Res.string.label_source_ops)
                eyebrow = stringResource(Res.string.s_d4289269a4)
                subtitle = stringResource(Res.string.s_d439a278bc)
                heroTitle = stringResource(Res.string.s_2426432239)
                metric = stringResource(Res.string.s_6d1fac16bc, 1, 7L)
                allLabel = stringResource(Res.string.label_all)
                attentionLabel = stringResource(Res.string.label_needs_attention)
                forumLabel = stringResource(Res.string.s_5faee8f507)
                refreshLabel = stringResource(Res.string.action_refresh)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithText(eyebrow).assertIsDisplayed()
        onNodeWithText(subtitle).assertIsDisplayed()
        onNodeWithText(heroTitle).assertExists()
        onNodeWithText(metric).assertExists()
        onNode(isSelectable() and hasText(allLabel)).assertExists()
        onNode(isSelectable() and hasText(attentionLabel)).assertExists()
        onNode(isSelectable() and hasText(forumLabel)).assertExists()

        val verticalList = onAllNodes(
            hasScrollAction() and SemanticsMatcher.keyIsDefined(
                SemanticsProperties.VerticalScrollAxisRange,
            ),
        )[0]
        verticalList.performScrollToNode(hasText("NMB source"))
        onNodeWithText("NMB source").assertIsDisplayed()
        onNodeWithText(refreshLabel).assertExists()
    }

    @Test
    fun filteringAwayEverySourceLeavesTheEmptyStateSlot() = runComposeUiTest {
        val di = operationsDi(
            OperationsSnapshot(sources = listOf(forumSource), cachedItemCount = 7),
        )
        var readerLabel = ""
        setContent {
            PageTestHost(di = di, page = OperationsPage) {
                readerLabel = "Reader"
            }
        }
        waitForIdle()

        onNode(isSelectable() and hasText(readerLabel)).performClick()
        waitForIdle()

        onNodeWithTag(OperationsPage.STATE_SLOT_TAG).assertExists()
        onNodeWithText("NMB source").assertDoesNotExist()
    }

    @Test
    fun aSnapshotWithoutSourcesLeavesTheEmptyStateSlot() = runComposeUiTest {
        val di = operationsDi(OperationsSnapshot())
        var screenTitle = ""
        setContent {
            PageTestHost(di = di, page = OperationsPage) {
                screenTitle = stringResource(Res.string.label_source_ops)
            }
        }
        waitForIdle()

        onNodeWithText(screenTitle).assertIsDisplayed()
        onNodeWithTag(OperationsPage.STATE_SLOT_TAG).assertExists()
        onNodeWithText("NMB source").assertDoesNotExist()
    }

    @Test
    fun exportDiagnosticButtonExecutesTheActionAndSurfacesTheFailure() = runComposeUiTest {
        val executor = FakeProductActionExecutor(
            handler = { Result.failure(IllegalStateException("offline-export")) },
        )
        val di = operationsDi(
            OperationsSnapshot(sources = listOf(forumSource), cachedItemCount = 7),
            executor = executor,
        )
        var exportLabel = ""
        setContent {
            PageTestHost(di = di, page = OperationsPage) {
                exportLabel = stringResource(Res.string.s_be19319228)
            }
        }
        waitForIdle()

        onNodeWithText(exportLabel).performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("offline-export").fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(
            listOf(ProductActionType.EXPORT_DIAGNOSTIC),
            executor.requests.map(ProductActionRequest::type),
        )
        onNodeWithText("offline-export").assertExists()
    }

    private class FakeOperationsRepository(
        snapshot: OperationsSnapshot,
    ) : OperationsRepository {
        private val state = MutableStateFlow(snapshot)

        override fun observe(): Flow<OperationsSnapshot> = state

        override suspend fun clearRefreshDiagnostic(sourceId: String) = Unit

        override suspend fun exportDiagnostic(): DiagnosticExport = DiagnosticExport(
            payload = "diagnostics",
            generatedAtEpochMillis = 0L,
            sourceCount = 0,
        )
    }

    private class FakeProductActionExecutor(
        private val handler: (ProductActionRequest) -> Result<ProductActionResult> = {
            Result.success(ProductActionResult("ok"))
        },
    ) : ProductActionExecutor {
        private val requestLog = CopyOnWriteArrayList<ProductActionRequest>()

        /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
        val requests: List<ProductActionRequest> get() = requestLog

        override val runningConflictKeys: StateFlow<Set<String>> = MutableStateFlow(emptySet())

        override suspend fun execute(request: ProductActionRequest): Result<ProductActionResult> {
            requestLog += request
            return handler(request)
        }
    }
}
