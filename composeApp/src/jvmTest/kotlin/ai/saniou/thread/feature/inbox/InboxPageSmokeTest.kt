package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSourceCount
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.staticFlow
import ai.saniou.thread.feature.testAppDi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.bindProvider
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.filter_unread_only
import thread.composeapp.generated.resources.label_notification_inbox

@OptIn(ExperimentalTestApi::class)
class InboxPageSmokeTest {

    private val event = InboxEvent(
        id = "event-1",
        kind = InboxKind.MENTION,
        sourceId = "nmb",
        title = "Weekly digest is ready",
        summary = "Three new replies",
        reference = null,
        occurredAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
    )

    private fun inboxDi(events: List<InboxEvent>) = testAppDi {
        bindProvider<InboxRepository>(overrides = true) { FakeInboxRepository(events) }
        bindProvider<ContentLinkRepository>(overrides = true) { NoopContentLinkRepository() }
    }

    @Test
    fun rendersScaffoldHeroMetricsAndEventRows() = runComposeUiTest {
        val di = inboxDi(listOf(event))
        var title = ""
        var unreadOnly = ""
        setContent {
            CompositionLocalProvider(
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) = Unit
                },
            ) {
                PageTestHost(di = di, page = InboxPage) {
                    title = stringResource(Res.string.label_notification_inbox)
                    unreadOnly = stringResource(Res.string.filter_unread_only)
                }
            }
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasText("Weekly digest is ready")).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText(title).assertIsDisplayed()
        onNodeWithText(unreadOnly).assertIsNotSelected().performClick()
        waitForIdle()
        onNodeWithText(unreadOnly).assertIsSelected()

        val verticalList = onAllNodes(
            hasScrollAction() and SemanticsMatcher.keyIsDefined(
                SemanticsProperties.VerticalScrollAxisRange,
            ),
        )[0]
        verticalList.performScrollToNode(hasText("Weekly digest is ready"))
        onNodeWithText("Weekly digest is ready").assertIsDisplayed()
        onNodeWithText("Three new replies").assertIsDisplayed()
    }

    @Test
    fun emptyInboxStillRendersTheShell() = runComposeUiTest {
        val di = inboxDi(emptyList())
        var title = ""
        setContent {
            CompositionLocalProvider(
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) = Unit
                },
            ) {
                PageTestHost(di = di, page = InboxPage) {
                    title = stringResource(Res.string.label_notification_inbox)
                }
            }
        }
        waitForIdle()

        onNodeWithText(title).assertIsDisplayed()
        onNodeWithText("Weekly digest is ready").assertDoesNotExist()
    }

    private class FakeInboxRepository(
        private val events: List<InboxEvent>,
    ) : InboxRepository {
        override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> =
            flowOf(PagingData.from(events))

        override fun observeRecent(limit: Int): Flow<List<InboxEvent>> = staticFlow(events)

        override fun observeSummary(): Flow<InboxSummary> = staticFlow(
            InboxSummary(
                total = events.size,
                unread = events.count { !it.isRead },
                muted = 0,
                sourceCounts = listOf(
                    InboxSourceCount(sourceId = "nmb", total = events.size, unread = events.size, muted = false),
                ),
            ),
        )

        override suspend fun upsert(event: InboxEvent) = Unit
        override suspend fun markRead(id: String, read: Boolean) = Unit
        override suspend fun markAllRead(filter: InboxFilter) = Unit
        override suspend fun setSourceMuted(sourceId: String, muted: Boolean) = Unit
        override suspend fun delete(id: String) = Unit
    }

    private class NoopContentLinkRepository : ContentLinkRepository {
        override suspend fun resolveUrl(url: String) = error("not used")
        override suspend fun resolveReference(
            reference: ai.saniou.thread.domain.model.content.ContentReference,
        ) = error("not used")
    }
}
