package ai.saniou.thread.feature.feed

import ai.saniou.coreui.components.primitives.ThreadToastHostState
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The two silent-failure defects in the feed, pinned end to end through the real store.
 *
 * D2: 全部标为已读 used to be a pure local `map` with no effect, so the rows read on screen
 * while nothing was written. D3: the view-mode/column preference write dropped its result, so
 * the layout changed for the session and silently failed to persist.
 *
 * Each test asserts both halves the audit requires: the message reaches the user (the toast
 * host, which is the page's existing notice channel) **and** the state is rolled back.
 */
class FeedStoreSilentFailureTest {

    private fun item(id: String, unread: Boolean = true) = FeedItem(
        id = "discourse:$id",
        sourceId = "discourse",
        sourceName = "Linux.do",
        channelName = "开发调优",
        title = "主题 $id",
        unread = unread,
    )

    private val rows = listOf(item("1"), item("2"), item("3"), item("4", unread = false))

    private fun loadedState() = FeedState(
        items = rows,
        phase = FeedLoadPhase.Ready,
    )

    // ---- D2: 全部标为已读 ----------------------------------------------------------------

    @Test
    fun markAllReadEmitsARealWriteForTheUnreadRowsOnly() {
        val reduction = FeedReducer.reduce(loadedState(), FeedEvent.MarkAllRead)

        val effect = reduction.effects.filterIsInstance<FeedEffect.PersistAllRead>().single()
        assertEquals(
            listOf("discourse:1", "discourse:2", "discourse:3"),
            effect.items.map { it.id },
            "an already-read row must not be written again",
        )
        assertTrue(reduction.state.items.all { !it.unread })
        assertEquals(
            setOf("discourse:1", "discourse:2", "discourse:3"),
            reduction.state.pendingReadIds,
        )
    }

    @Test
    fun markAllReadWithNothingUnreadIsANoOp() {
        val reduction = FeedReducer.reduce(
            loadedState().copy(items = rows.map { it.copy(unread = false) }),
            FeedEvent.MarkAllRead,
        )

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aPartialResultRollsBackOnlyTheFailedRowsAndSaysHowManyLanded() {
        val marked = FeedReducer.reduce(loadedState(), FeedEvent.MarkAllRead).state

        val reduction = FeedReducer.reduce(
            marked,
            FeedEvent.MarkAllReadFinished(
                FeedMarkAllReadOutcome(
                    saved = listOf("discourse:1", "discourse:2"),
                    failed = listOf("discourse:3"),
                    firstError = "磁盘只读",
                ),
            ),
        )

        assertFalse(reduction.state.item("discourse:1")!!.unread)
        assertFalse(reduction.state.item("discourse:2")!!.unread)
        assertTrue(reduction.state.item("discourse:3")!!.unread, "the failed row comes back")
        assertTrue(reduction.state.pendingReadIds.isEmpty())

        val message = reduction.effects.filterIsInstance<FeedEffect.Notify>().single().message
        assertTrue(message.contains("已保存 2 / 3 条"), message)
        assertTrue(message.contains("1 条未保存"), message)
        assertTrue(message.contains("磁盘只读"), message)
    }

    @Test
    fun aCompleteResultReportsTheCountNotAFailure() {
        val marked = FeedReducer.reduce(loadedState(), FeedEvent.MarkAllRead).state

        val reduction = FeedReducer.reduce(
            marked,
            FeedEvent.MarkAllReadFinished(
                FeedMarkAllReadOutcome(
                    saved = listOf("discourse:1", "discourse:2", "discourse:3"),
                    failed = emptyList(),
                ),
            ),
        )

        val message = reduction.effects.filterIsInstance<FeedEffect.Notify>().single().message
        assertEquals("已标为已读（3 条）", message)
    }

    @Test
    fun aWholeWriteFailureRestoresEveryRowItFlipped() {
        val marked = FeedReducer.reduce(loadedState(), FeedEvent.MarkAllRead).state

        val reduction = FeedReducer.reduce(
            marked,
            FeedEvent.MarkAllReadFailed("该来源未接入批量标记已读"),
        )

        assertEquals(
            listOf(true, true, true, false),
            reduction.state.items.map { it.unread },
        )
        val message = reduction.effects.filterIsInstance<FeedEffect.Notify>().single().message
        assertEquals("该来源未接入批量标记已读", message)
    }

    @Test
    fun theStoreWritesThroughThePortAndToastsThePartialResult() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort(
            onMarkAllRead = { items ->
                Result.success(
                    FeedMarkAllReadOutcome(
                        saved = items.take(1).map { it.id },
                        failed = items.drop(1).map { it.id },
                        firstError = "锁定",
                    ),
                )
            },
        )
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = rows, hasMore = false))
        store.dispatch(FeedEvent.MarkAllRead)
        runCurrent()

        assertEquals(1, dependencies.markAllReadCalls)
        assertNotNull(toast.toasts.singleOrNull())
        assertTrue(toast.toasts.single().message.contains("已保存 1 / 3 条"))
        // Exactly the two rows the port could not write are unread again.
        assertFalse(store.state.value.item("discourse:1")!!.unread)
        assertTrue(store.state.value.item("discourse:2")!!.unread)
        assertTrue(store.state.value.item("discourse:3")!!.unread)
    }

    @Test
    fun theStoreRollsBackAndToastsWhenThePortCannotWriteAtAll() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort(
            onMarkAllRead = { Result.failure(UnsupportedOperationException("未接入阅读状态存储")) },
        )
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = rows, hasMore = false))
        store.dispatch(FeedEvent.MarkAllRead)
        runCurrent()

        assertEquals("未接入阅读状态存储", toast.toasts.single().message)
        assertTrue(store.state.value.items.filter { it.id != "discourse:4" }.all { it.unread })
    }

    // ---- D3: 视图模式 / 分栏 --------------------------------------------------------------

    @Test
    fun aFailedPreferenceWriteRevertsTheLayoutAndToasts() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort(
            savePreferencesResult = Result.failure(IllegalStateException("磁盘只读")),
        )
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = rows, hasMore = false))

        store.dispatch(FeedEvent.SelectViewMode(FeedViewMode.Card))
        runCurrent()

        assertEquals(FeedViewMode.Compact, store.state.value.preferences.viewMode)
        assertEquals("磁盘只读", toast.toasts.single().message)
    }

    @Test
    fun aFailedMultiColumnWriteRevertsThatFlagOnly() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort(
            savePreferencesResult = Result.failure(IllegalStateException("只读")),
        )
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = rows, hasMore = false))

        store.dispatch(FeedEvent.ToggleMultiColumn)
        runCurrent()

        assertFalse(store.state.value.preferences.multiColumn)
        assertEquals("只读", toast.toasts.single().message)
    }

    @Test
    fun aSuccessfulPreferenceWriteKeepsTheNewLayout() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort()
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = rows, hasMore = false))

        store.dispatch(FeedEvent.SelectViewMode(FeedViewMode.Card))
        runCurrent()

        assertEquals(FeedViewMode.Card, store.state.value.preferences.viewMode)
        assertTrue(toast.toasts.isEmpty())
        assertEquals(1, dependencies.savedPreferences.size)
    }

    // ---- 复制链接 / 分享: the port owns the toast ----------------------------------------

    private fun linkedRow(id: String) = FeedItem(
        id = "discourse:$id",
        sourceId = "discourse",
        sourceName = "Linux.do",
        channelName = "开发调优",
        title = "主题 $id",
        link = "https://linux.do/t/$id",
    )

    @Test
    fun aLandedCopyLinkToastsOnlyAfterTheClipboardTookIt() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort()
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = listOf(linkedRow("1"))))

        store.dispatch(FeedEvent.CopyLink("discourse:1"))
        runCurrent()

        assertEquals(listOf("https://linux.do/t/1"), dependencies.copiedLinks)
        assertEquals("链接已复制", toast.toasts.singleOrNull()?.message)
    }

    @Test
    fun aFailedCopyLinkReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort(
            copyResult = Result.failure(IllegalStateException("剪贴板被占用")),
        )
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = listOf(linkedRow("1"))))

        store.dispatch(FeedEvent.CopyLink("discourse:1"))
        runCurrent()

        assertTrue(toast.toasts.none { it.message == "链接已复制" })
        assertEquals("剪贴板被占用", toast.toasts.singleOrNull()?.message)
    }

    @Test
    fun aLandedShareToastsAfterTheSurfaceOpened() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort()
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = listOf(linkedRow("1"))))

        store.dispatch(FeedEvent.Share("discourse:1"))
        runCurrent()

        assertEquals(listOf("主题 1" to "https://linux.do/t/1"), dependencies.sharedLinks)
        assertEquals("已分享", toast.toasts.singleOrNull()?.message)
    }

    @Test
    fun aFailedShareReportsThePlatformMessageAndNeverClaimsSuccess() = runTest {
        val toast = ThreadToastHostState()
        val dependencies = FakeFeedPort(
            shareResult = Result.failure(IllegalStateException("no share handler")),
        )
        val store = FeedStore(dependencies, backgroundScope, toastHost = toast)
        store.dispatch(FeedEvent.Loaded(append = false, items = listOf(linkedRow("1"))))

        store.dispatch(FeedEvent.Share("discourse:1"))
        runCurrent()

        assertEquals("分享失败：no share handler", toast.toasts.singleOrNull()?.message)
    }

    @Test
    fun aNewerEditSurvivesTheFailureOfAnOlderOne() {
        val card = FeedReducer.reduce(loadedState(), FeedEvent.SelectViewMode(FeedViewMode.Card))
        val grid = FeedReducer.reduce(card.state, FeedEvent.ToggleMultiColumn)
        val attempted = (grid.effects.single() as FeedEffect.PersistPreferences).preferences

        // A third edit lands while the grid write is still in flight.
        val width = FeedReducer.reduce(grid.state, FeedEvent.SetColumnWidth(320))
        val failure = FeedReducer.reduce(
            width.state,
            FeedEvent.PreferencesSaveFailed(
                attempted = attempted,
                previous = FeedPreferences.Default,
                message = "只读",
            ),
        )

        // The stale failure must not undo the newer edit.
        assertEquals(FeedViewMode.Card, failure.state.preferences.viewMode)
        assertTrue(failure.state.preferences.multiColumn)
        assertEquals(320, failure.state.preferences.columnWidthDp)
    }
}

/** Minimal feed port; every new failure path is a constructor parameter. */
private class FakeFeedPort(
    private val onMarkAllRead: suspend (List<FeedItem>) -> Result<FeedMarkAllReadOutcome> =
        { items -> Result.success(FeedMarkAllReadOutcome(items.map { it.id }, emptyList())) },
    private val savePreferencesResult: Result<Unit> = Result.success(Unit),
    private val copyResult: Result<Unit> = Result.success(Unit),
    private val shareResult: Result<Unit> = Result.success(Unit),
) : FeedDependencies {
    var markAllReadCalls: Int = 0
        private set
    val savedPreferences: MutableList<FeedPreferences> = mutableListOf()
    val copiedLinks: MutableList<String> = mutableListOf()
    val sharedLinks: MutableList<Pair<String, String>> = mutableListOf()

    override suspend fun sources(): List<FeedSource> = emptyList()

    override suspend fun load(query: FeedQuery): Result<FeedPageData> =
        Result.success(FeedPageData(items = emptyList()))

    override suspend fun markAllRead(items: List<FeedItem>): Result<FeedMarkAllReadOutcome> {
        markAllReadCalls += 1
        return onMarkAllRead(items)
    }

    override suspend fun savePreferences(preferences: FeedPreferences): Result<Unit> {
        savedPreferences += preferences
        return savePreferencesResult
    }

    override fun copyToClipboard(text: String): Result<Unit> {
        copiedLinks += text
        return copyResult
    }

    override fun share(title: String, link: String): Result<Unit> {
        sharedLinks += title to link
        return shareResult
    }
}
