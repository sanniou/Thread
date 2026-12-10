package ai.saniou.thread.ui.pages.inbox

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.PagingData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Inbox three-pane parity: at ≥1024dp the rail, the event list and the detail column are
 * on screen together, the detail prints the event's own fields, and the one action keeps the
 * board's 打开原帖 whether or not a stored body was found.
 */
@OptIn(ExperimentalTestApi::class)
class InboxThreePaneTest {

    @Test
    fun wideLayoutPaintsRailListAndDetail() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val opened = mutableListOf<InboxEvent>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadInboxPage(
                    dependencies = ThreadInboxDependencies(
                        inboxRepository = FakeInboxRepository(),
                        inboxPagingRepository = FakeInboxPagingRepository(events),
                        onOpen = { opened += it },
                        sourceLabel = { id -> if (id == "nmb") "A岛" else null },
                    ),
                )
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadInboxTestTags.Rail).assertExists()
        onNodeWithTag(ThreadInboxTestTags.List).assertExists()
        onNodeWithTag(ThreadInboxTestTags.Detail).assertExists()
        // All five real kind filters are rows; there is no 私信 row.
        listOf("all", "replies", "likes", "mentions", "system").forEach { id ->
            onNodeWithTag(ThreadInboxTestTags.railRow(id)).assertExists()
        }
        onNodeWithText("私信").assertDoesNotExist()

        // Day sections survive the wide layout.
        onNodeWithText("更早").assertExists()

        // The detail pane starts on its own empty state, not a fake row.
        onNodeWithText("选择一条消息").assertExists()

        // Selecting a row fills the detail with that event's real fields.
        onNodeWithText("岛民甲 在帖子中提到了你").performClick()
        waitForIdle()
        onNodeWithText("A岛").assertExists()
        onNodeWithText("岛民甲").assertExists()
        onNodeWithText("摘要 m1").assertExists()

        // The row click only selects in the wide layout; leaving is the pane's action.
        assertTrue(opened.isEmpty(), "a wide row click must not navigate")

        onNodeWithTag(ThreadInboxTestTags.DetailOpen).performClick()
        waitForIdle()
        assertEquals(listOf("m1"), opened.map { it.id })
    }

    @Test
    fun detailWithoutABodyOffersTheHonestOpenAction() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val noBody = InboxEvent(
            id = "s9",
            kind = InboxKind.SYSTEM,
            sourceId = "system",
            title = "系统维护通知",
            // The stored summary equals the sentence, so there is no extra body to show.
            summary = "系统维护通知",
            reference = ContentReference(
                kind = ContentReferenceKind.TOPIC,
                id = "77",
                sourceId = "nmb",
            ),
            occurredAt = Instant.fromEpochMilliseconds(NOW_MS - 60_000),
        )
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadInboxPage(
                    dependencies = ThreadInboxDependencies(
                        inboxRepository = FakeInboxRepository(),
                        inboxPagingRepository = FakeInboxPagingRepository(listOf(noBody)),
                        onOpen = {},
                    ),
                )
            }
        }
        waitForIdle()
        onNodeWithText("系统维护通知").performClick()
        waitForIdle()

        onNodeWithText("这条消息没有存正文，打开原帖查看完整内容。").assertExists()
        // The limitation is the sentence above; the button still names the one real action.
        onNodeWithText("打开原帖").assertExists()
        onNodeWithText("打开原帖查看").assertDoesNotExist()
    }

    @Test
    fun compactLayoutKeepsOneColumnAndNoRail() = runDesktopComposeUiTest(width = 900, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadInboxPage(
                    dependencies = ThreadInboxDependencies(
                        inboxRepository = FakeInboxRepository(),
                        inboxPagingRepository = FakeInboxPagingRepository(events),
                    ),
                )
            }
        }
        waitForIdle()
        onNodeWithTag(ThreadInboxTestTags.Rail).assertDoesNotExist()
        onNodeWithTag(ThreadInboxTestTags.Detail).assertDoesNotExist()
        // The tabs are the compact layout's filter control.
        onNodeWithText("提及").assertExists()
    }

    private companion object {
        val NOW_MS = Instant.fromEpochMilliseconds(1_000).toEpochMilliseconds() + 2_000

        val events = listOf(
            InboxEvent(
                id = "m1",
                kind = InboxKind.MENTION,
                sourceId = "nmb",
                title = "提到了你",
                summary = "摘要 m1",
                reference = ContentReference(
                    kind = ContentReferenceKind.TOPIC,
                    id = "1024",
                    sourceId = "nmb",
                ),
                occurredAt = Instant.fromEpochMilliseconds(1_000),
                actorName = "岛民甲",
            ),
            InboxEvent(
                id = "r1",
                kind = InboxKind.REPLY,
                sourceId = "nmb",
                title = "回复了你",
                summary = "摘要 r1",
                reference = ContentReference(
                    kind = ContentReferenceKind.TOPIC,
                    id = "2048",
                    sourceId = "nmb",
                ),
                occurredAt = Instant.fromEpochMilliseconds(2_000),
                actorName = "岛民乙",
            ),
        )
    }
}

/** Inbox write port that records nothing; the page only needs the read side here. */
private class FakeInboxRepository : InboxRepository {
    override fun getInbox(filter: InboxFilter) = flowOf(PagingData.empty<InboxEvent>())
    override fun observeSummary() = flowOf(InboxSummary())
    override suspend fun upsert(event: InboxEvent) = Unit
    override suspend fun markRead(id: String, read: Boolean) = Unit
    override suspend fun markAllRead(filter: InboxFilter) = Unit
    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) = Unit
    override suspend fun delete(id: String) = Unit
}

/** Paged inbox that answers the keyset read with the fixture rows. */
private class FakeInboxPagingRepository(
    private val events: List<InboxEvent>,
) : InboxPagingRepository {
    override suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int) =
        InboxPage(items = events)

    override suspend fun getInboxPage(
        filter: InboxFilter,
        request: PageRequest,
    ): Result<Page<InboxEvent>> = Result.success(Page(items = events))

    override suspend fun getInboxFilterCounts() = InboxFilterCounts()

    override suspend fun getUnreadSourceIds(filter: InboxFilter): List<String> = emptyList()

    override suspend fun getInboxEvent(id: String): InboxEvent? = events.firstOrNull { it.id == id }

    override fun observeMutedSourceIds(): Flow<Set<String>> = flowOf(emptySet())
}
