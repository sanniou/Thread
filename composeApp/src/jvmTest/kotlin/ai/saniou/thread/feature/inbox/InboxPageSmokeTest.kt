package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken

import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.inboxItem
import ai.saniou.thread.feature.inboxPreviewState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class InboxPageSmokeTest {

    private val fixture = inboxPreviewState()
    private val mentionTitle = "有人在帖子里提到了你"

    /**
     * Stands in for the store: answers every `Load`/`LoadMutes` from the fixture
     * catalog so the page's DB-filtered paging and mute sheet are exercised.
     */
    @Composable
    private fun Host(width: Dp, height: Dp, sync: InboxSyncStatus? = null) {
        var state by remember { mutableStateOf(fixture.copy(sync = sync)) }
        TestTheme(width = width, height = height) {
            InboxPage(
                state = state,
                onEvent = { event ->
                    val reduction = InboxReducer.reduce(state, event)
                    state = reduction.state
                    reduction.effects.forEach { effect ->
                        when (effect) {
                            is InboxEffect.Load -> state = applySmokePage(state, effect)
                            is InboxEffect.LoadMutes -> state = InboxReducer.reduce(
                                state,
                                InboxEvent.MutesLoaded(
                                    listOf(
                                        InboxMuteSource("nmb", "A岛", muted = false),
                                        InboxMuteSource("tieba", "贴吧", muted = false),
                                    ),
                                ),
                            ).state
                            else -> Unit
                        }
                    }
                },
            )
        }
    }

    private fun applySmokePage(state: InboxState, effect: InboxEffect.Load): InboxState {
        val scoped = when (effect.filter) {
            InboxFilterKind.All -> fixture.items
            InboxFilterKind.Unread -> fixture.items.filterNot { it.read }
            InboxFilterKind.Mentions -> fixture.items.filter { it.kind == InboxKind.MENTION }
            InboxFilterKind.System -> fixture.items.filter { it.system }
        }
        // The smoke port mints its own opaque token that names the next position;
        // the reducer and the page never parse it.
        val start = (effect.anchor as? PageAnchor.After)
            ?.token?.value?.removePrefix(SmokeTokenPrefix)?.toIntOrNull()
            ?: 0
        val page = scoped.drop(start).take(2)
        val nextIndex = start + page.size
        return InboxReducer.reduce(
            state,
            InboxEvent.Loaded(
                items = page,
                totalCount = scoped.size,
                counts = InboxFilterCounts(
                    all = fixture.items.size,
                    unread = fixture.items.count { !it.read },
                    mentions = fixture.items.count { it.kind == InboxKind.MENTION },
                    system = fixture.items.count { it.system },
                ),
                nextToken = if (nextIndex < scoped.size) {
                    PageToken("$SmokeTokenPrefix$nextIndex")
                } else {
                    null
                },
                append = effect.append,
            ),
        ).state
    }

    private companion object {
        const val SmokeTokenPrefix = "smoke-at-"
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnDesktop() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onNodeWithText("收件箱").assertExists()
        onNodeWithText("全部").assertExists()
        onNodeWithText(mentionTitle).assertExists()
        onNodeWithText("2 条未读").assertExists()
        onNodeWithText("全部已读").performClick()
        onNodeWithText("2 条未读").assertDoesNotExist()
        onNodeWithText("全部已读").assertExists()
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnPhone() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp) }
        waitForIdle()
        onNodeWithText("收件箱").assertExists()
        onNodeWithText(mentionTitle).assertExists()
    }

    @Test
    fun mentionsChipAsksTheRepositoryForTheMentionFilter() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("提到我")[0].performClick()
        waitForIdle()
        onNodeWithText(mentionTitle).assertExists()
        onNodeWithText("系统维护通知").assertDoesNotExist()
    }

    @Test
    fun deleteShowsUndoAndUndoRestoresTheRow() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithContentDescription("删除通知")[0].performClick()
        onNodeWithText(mentionTitle).assertDoesNotExist()
        onNodeWithText("撤销").assertExists()
        onNodeWithText("撤销").performClick()
        onAllNodesWithText(mentionTitle)[0].assertExists()
    }

    @Test
    fun clickingARowOpensTheRealDetailPayload() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText(mentionTitle)[0].performClick()
        waitForIdle()
        onNodeWithTag("thread-inbox-detail-sheet").assertExists()
        onNodeWithText("岛民甲").assertExists()
        onNodeWithText("2023-11-14 22:13").assertExists()
        onNodeWithText("打开内容").assertExists()
    }

    @Test
    fun systemNoticeDetailHasNoFabricatedDestination() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("系统维护通知")[0].performClick()
        waitForIdle()
        onNodeWithTag("thread-inbox-detail-sheet").assertExists()
        onNodeWithText("来源未提供操作者字段").assertExists()
        onNodeWithText("打开内容").assertDoesNotExist()
    }

    @Test
    fun muteSheetListsRealSourcesAndTogglesThem() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithContentDescription("通知来源屏蔽")[0].performClick()
        waitForIdle()
        onNodeWithTag("thread-inbox-mute-sheet").assertExists()
        onNodeWithText("A岛").assertExists()
        onNodeWithText("贴吧").assertExists()
        onAllNodesWithText("接收通知")[0].performClick()
        waitForIdle()
        onAllNodesWithText("已屏蔽")[0].assertExists()
    }

    @Test
    fun withoutASyncPortTheHeaderShowsNoFakeSyncState() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onNodeWithText("尚未同步").assertDoesNotExist()
        onAllNodesWithContentDescription("立即同步通知").assertCountEquals(0)
    }

    @Test
    fun syncStatusLineReflectsTheRealSyncState() = runComposeUiTest {
        setContent {
            Host(
                1280.dp,
                800.dp,
                sync = InboxSyncStatus(running = false, lastSuccessLabel = "刚刚", upserted = 3),
            )
        }
        waitForIdle()
        onNodeWithText("上次同步 刚刚").assertExists()
        onAllNodesWithContentDescription("立即同步通知")[0].assertExists()
    }

    @Test
    fun runningSyncShowsProgressFromTheSyncItself() = runComposeUiTest {
        setContent {
            Host(1280.dp, 800.dp, sync = InboxSyncStatus(running = true))
        }
        waitForIdle()
        onNodeWithText("正在同步…").assertExists()
    }

    @Test
    fun failedSyncShowsTheRealErrorText() = runComposeUiTest {
        setContent {
            Host(
                1280.dp,
                800.dp,
                sync = InboxSyncStatus(failureMessage = "discourse: 401"),
            )
        }
        waitForIdle()
        onNodeWithText("同步失败：discourse: 401").assertExists()
    }

    @Test
    fun dayHeadersComeFromTheStoredTimestamps() = runComposeUiTest {
        val state = fixture.copy(
            items = listOf(
                inboxItem(
                    id = "today-1",
                    kind = InboxKind.MENTION,
                    title = "今天的通知",
                    timeLabel = "刚刚",
                    dayBucket = InboxDayBucket.Today,
                ),
                inboxItem(
                    id = "yesterday-1",
                    kind = InboxKind.REPLY,
                    title = "昨天的通知",
                    timeLabel = "昨天",
                    dayBucket = InboxDayBucket.Yesterday,
                ),
                inboxItem(
                    id = "earlier-1",
                    kind = InboxKind.SYSTEM,
                    title = "更早的通知",
                    timeLabel = "3 天前",
                    dayBucket = InboxDayBucket.Earlier,
                ),
            ),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                InboxPage(state = state, onEvent = {})
            }
        }
        waitForIdle()

        onNodeWithTag("inbox-day-today").assertExists()
        onNodeWithTag("inbox-day-yesterday").assertExists()
        onNodeWithTag("inbox-day-earlier").assertExists()
    }

    @Test
    fun theRealNoticeRendersAndItsAcknowledgementIsSent() = runComposeUiTest {
        val events = mutableListOf<InboxEvent>()
        val state = fixture.copy(
            notice = InboxNotice(
                id = "notice-1",
                content = "<p>社区公告正文</p>",
                timeLabel = "2 小时前",
                enabled = true,
                read = false,
            ),
        )
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                InboxPage(state = state, onEvent = { events += it })
            }
        }
        waitForIdle()

        onNodeWithTag("inbox-notice-banner").assertExists()
        onNodeWithText("知道了").performClick()
        assertEquals(1, events.filterIsInstance<InboxEvent.DismissNotice>().size)
    }

    @Test
    fun aServerReadFailureIsVisibleAndRetryIsOffered() = runComposeUiTest {
        val failure = InboxServerReadFailure(
            sourceId = "nmb",
            sourceName = "A岛",
            message = "服务器超时",
            notificationId = "9001",
        )
        val events = mutableListOf<InboxEvent>()
        val state = fixture.copy(serverReadFailures = listOf(failure))
        setContent {
            TestTheme(width = 1280.dp, height = 800.dp) {
                InboxPage(state = state, onEvent = { events += it })
            }
        }
        waitForIdle()

        onNodeWithTag("inbox-server-read-banner").assertExists()
        onNodeWithText("已在本机标为已读，A岛 服务器未更新").assertExists()
        onNodeWithText("重试").performClick()
        assertEquals(
            listOf(failure),
            events.filterIsInstance<InboxEvent.RetryServerRead>().map { it.failure },
        )
    }
}
