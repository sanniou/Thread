package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageAnchor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure reducer coverage for the refresh scheduler and per-source refresh settings. */
class ReaderSchedulerReducerTest {

    private val defaultQuery = ReaderArticleQuery()

    private fun ready(): ReaderState {
        val loaded = ReaderReducer.reduce(
            ReaderState(),
            ReaderEvent.SourcesLoaded(readerTestSources),
        ).state
        return ReaderReducer.reduce(
            loaded,
            ReaderEvent.PageLoaded(
                query = defaultQuery,
                items = readerTestArticles,
                totalCount = readerTestArticles.size,
                append = false,
            ),
        ).state
    }

    @Test
    fun schedulerStateIsStoredAndTheFirstObservationDoesNotReload() {
        val running = ReaderScheduler(isRunning = true, dueCount = 2, lastRunEpochMillis = 100)
        val reduction = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SchedulerStateLoaded(running),
        )

        assertEquals(running, reduction.state.scheduler)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aBackgroundRunWithANewLastRunReloadsTheActiveQuery() {
        val first = ready().copy(
            scheduler = ReaderScheduler(isRunning = true, lastRunEpochMillis = 100),
        )
        val landed = ReaderScheduler(
            isRunning = true,
            dueCount = 1,
            lastRunEpochMillis = 200,
            lastRunLabel = "刚刚",
            lastFailures = mapOf("src-tech" to "HTTP 503"),
        )
        val reduction = ReaderReducer.reduce(first, ReaderEvent.SchedulerStateLoaded(landed))

        assertEquals(landed, reduction.state.scheduler)
        assertEquals(
            listOf(
                ReaderEffect.LoadPage(defaultQuery, anchor = PageAnchor.Start, append = false),
                ReaderEffect.ReloadSources,
            ),
            reduction.effects,
        )
    }

    @Test
    fun aRunObservedWhileTheManualDueRefreshIsPendingDoesNotDoubleReload() {
        val state = ready().copy(
            scheduler = ReaderScheduler(isRunning = true, lastRunEpochMillis = 100),
            schedulerRefreshing = true,
        )
        val landed = ReaderScheduler(isRunning = true, lastRunEpochMillis = 200)
        val reduction = ReaderReducer.reduce(state, ReaderEvent.SchedulerStateLoaded(landed))

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun openingAndClosingTheSheetTogglesVisibility() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowScheduler)
        assertTrue(opened.state.schedulerSheetVisible)

        val closed = ReaderReducer.reduce(opened.state, ReaderEvent.DismissScheduler)
        assertFalse(closed.state.schedulerSheetVisible)
    }

    @Test
    fun refreshDueNowRequiresARunningScheduler() {
        val notRunning = ReaderReducer.reduce(ready(), ReaderEvent.RefreshDueNow)
        assertFalse(notRunning.state.schedulerRefreshing)
        assertTrue(notRunning.effects.isEmpty())

        val running = ready().copy(
            scheduler = ReaderScheduler(isRunning = true, dueCount = 2),
        )
        val triggered = ReaderReducer.reduce(running, ReaderEvent.RefreshDueNow)
        assertTrue(triggered.state.schedulerRefreshing)
        assertEquals(listOf<ReaderEffect>(ReaderEffect.RefreshDue), triggered.effects)

        val again = ReaderReducer.reduce(triggered.state, ReaderEvent.RefreshDueNow)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun refreshDueSettledReportsTheReportAndReloads() {
        val pending = ready().copy(
            scheduler = ReaderScheduler(isRunning = true, dueCount = 2),
            schedulerRefreshing = true,
        )
        val settled = ReaderReducer.reduce(
            pending,
            ReaderEvent.RefreshDueSettled(
                ReaderRefreshReport(refreshedSourceIds = setOf("src-tech")),
            ),
        )

        assertFalse(settled.state.schedulerRefreshing)
        assertEquals("已刷新 1 个到期订阅源", settled.state.bannerMessage)
        assertFalse(settled.state.bannerIsError)
        assertEquals(
            listOf(
                ReaderEffect.LoadPage(defaultQuery, anchor = PageAnchor.Start, append = false),
                ReaderEffect.ReloadSources,
            ),
            settled.effects,
        )
    }

    @Test
    fun refreshDueSettledWithNoDueSourcesSaysSo() {
        val pending = ready().copy(
            scheduler = ReaderScheduler(isRunning = true, dueCount = 0),
            schedulerRefreshing = true,
        )
        val settled = ReaderReducer.reduce(
            pending,
            ReaderEvent.RefreshDueSettled(ReaderRefreshReport()),
        )

        assertEquals("没有到期的订阅源", settled.state.bannerMessage)
        assertTrue(settled.effects.isEmpty())
    }

    @Test
    fun refreshDueFailureKeepsTheErrorAndBanners() {
        val pending = ready().copy(
            scheduler = ReaderScheduler(isRunning = true),
            schedulerRefreshing = true,
        )
        val failed = ReaderReducer.reduce(pending, ReaderEvent.RefreshDueFailed("网络不可用"))

        assertFalse(failed.state.schedulerRefreshing)
        assertTrue(failed.state.bannerIsError)
        assertEquals("网络不可用", failed.state.schedulerError)
        assertEquals("到期刷新失败：网络不可用", failed.state.bannerMessage)
    }

    @Test
    fun autoRefreshToggleWritesThroughThePort() {
        val reduction = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceAutoRefresh("src-tech", enabled = false),
        )

        assertTrue("src-tech" in reduction.state.savingRefreshSourceIds)
        assertEquals(
            listOf(
                ReaderEffect.UpdateSourceRefresh(
                    sourceId = "src-tech",
                    autoRefresh = false,
                    intervalMs = ReaderDefaultRefreshIntervalMs,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun intervalChangeWritesThroughThePortAndRejectsInvalidValues() {
        val changed = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceRefreshInterval("src-tech", 900_000L),
        )
        assertEquals(
            listOf(
                ReaderEffect.UpdateSourceRefresh(
                    sourceId = "src-tech",
                    autoRefresh = true,
                    intervalMs = 900_000L,
                ),
            ),
            changed.effects,
        )

        val tooFast = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceRefreshInterval("src-tech", 1_000L),
        )
        assertTrue(tooFast.effects.isEmpty())

        val same = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceRefreshInterval(
                "src-tech",
                ReaderDefaultRefreshIntervalMs,
            ),
        )
        assertTrue(same.effects.isEmpty())

        val unknown = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceAutoRefresh("missing", enabled = false),
        )
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun savedRefreshSettingsUpdateTheSourceAndClearPending() {
        val pending = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceAutoRefresh("src-tech", enabled = false),
        ).state
        val settled = ReaderReducer.reduce(
            pending,
            ReaderEvent.SourceRefreshSaved(
                readerSource(
                    "src-tech",
                    "技术与生活",
                    autoRefresh = false,
                    refreshIntervalMs = 900_000L,
                ),
            ),
        )

        assertTrue(settled.state.savingRefreshSourceIds.isEmpty())
        val source = settled.state.sources.first { it.id == "src-tech" }
        assertFalse(source.autoRefresh)
        assertEquals(900_000L, source.refreshIntervalMs)
        assertFalse(settled.state.bannerIsError)
    }

    @Test
    fun saveFailureClearsPendingAndBanners() {
        val pending = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SetSourceAutoRefresh("src-tech", enabled = false),
        ).state
        val failed = ReaderReducer.reduce(
            pending,
            ReaderEvent.SourceRefreshSaveFailed("src-tech", "数据库忙"),
        )

        assertTrue(failed.state.savingRefreshSourceIds.isEmpty())
        assertTrue(failed.state.bannerIsError)
        assertEquals("保存自动刷新设置失败：数据库忙", failed.state.bannerMessage)
        assertTrue(failed.state.sources.first { it.id == "src-tech" }.autoRefresh)
    }

    @Test
    fun noSchedulerLeavesTheSheetInTheNotWiredState() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowScheduler).state
        assertNull(opened.scheduler)
    }
}
