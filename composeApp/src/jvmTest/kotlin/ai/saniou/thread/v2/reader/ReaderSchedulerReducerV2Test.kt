package ai.saniou.thread.v2.reader

import ai.saniou.thread.domain.paging.PageAnchor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure reducer coverage for the refresh scheduler and per-source refresh settings. */
class ReaderSchedulerReducerV2Test {

    private val defaultQuery = ReaderArticleQueryV2()

    private fun ready(): ReaderStateV2 {
        val loaded = ReaderReducerV2.reduce(
            ReaderStateV2(),
            ReaderEventV2.SourcesLoaded(readerTestSources),
        ).state
        return ReaderReducerV2.reduce(
            loaded,
            ReaderEventV2.PageLoaded(
                query = defaultQuery,
                items = readerTestArticles,
                totalCount = readerTestArticles.size,
                append = false,
            ),
        ).state
    }

    @Test
    fun schedulerStateIsStoredAndTheFirstObservationDoesNotReload() {
        val running = ReaderSchedulerV2(isRunning = true, dueCount = 2, lastRunEpochMillis = 100)
        val reduction = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SchedulerStateLoaded(running),
        )

        assertEquals(running, reduction.state.scheduler)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aBackgroundRunWithANewLastRunReloadsTheActiveQuery() {
        val first = ready().copy(
            scheduler = ReaderSchedulerV2(isRunning = true, lastRunEpochMillis = 100),
        )
        val landed = ReaderSchedulerV2(
            isRunning = true,
            dueCount = 1,
            lastRunEpochMillis = 200,
            lastRunLabel = "刚刚",
            lastFailures = mapOf("src-tech" to "HTTP 503"),
        )
        val reduction = ReaderReducerV2.reduce(first, ReaderEventV2.SchedulerStateLoaded(landed))

        assertEquals(landed, reduction.state.scheduler)
        assertEquals(
            listOf(
                ReaderEffectV2.LoadPage(defaultQuery, anchor = PageAnchor.Start, append = false),
                ReaderEffectV2.ReloadSources,
            ),
            reduction.effects,
        )
    }

    @Test
    fun aRunObservedWhileTheManualDueRefreshIsPendingDoesNotDoubleReload() {
        val state = ready().copy(
            scheduler = ReaderSchedulerV2(isRunning = true, lastRunEpochMillis = 100),
            schedulerRefreshing = true,
        )
        val landed = ReaderSchedulerV2(isRunning = true, lastRunEpochMillis = 200)
        val reduction = ReaderReducerV2.reduce(state, ReaderEventV2.SchedulerStateLoaded(landed))

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun openingAndClosingTheSheetTogglesVisibility() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowScheduler)
        assertTrue(opened.state.schedulerSheetVisible)

        val closed = ReaderReducerV2.reduce(opened.state, ReaderEventV2.DismissScheduler)
        assertFalse(closed.state.schedulerSheetVisible)
    }

    @Test
    fun refreshDueNowRequiresARunningScheduler() {
        val notRunning = ReaderReducerV2.reduce(ready(), ReaderEventV2.RefreshDueNow)
        assertFalse(notRunning.state.schedulerRefreshing)
        assertTrue(notRunning.effects.isEmpty())

        val running = ready().copy(
            scheduler = ReaderSchedulerV2(isRunning = true, dueCount = 2),
        )
        val triggered = ReaderReducerV2.reduce(running, ReaderEventV2.RefreshDueNow)
        assertTrue(triggered.state.schedulerRefreshing)
        assertEquals(listOf<ReaderEffectV2>(ReaderEffectV2.RefreshDue), triggered.effects)

        val again = ReaderReducerV2.reduce(triggered.state, ReaderEventV2.RefreshDueNow)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun refreshDueSettledReportsTheReportAndReloads() {
        val pending = ready().copy(
            scheduler = ReaderSchedulerV2(isRunning = true, dueCount = 2),
            schedulerRefreshing = true,
        )
        val settled = ReaderReducerV2.reduce(
            pending,
            ReaderEventV2.RefreshDueSettled(
                ReaderRefreshReportV2(refreshedSourceIds = setOf("src-tech")),
            ),
        )

        assertFalse(settled.state.schedulerRefreshing)
        assertEquals("已刷新 1 个到期订阅源", settled.state.bannerMessage)
        assertFalse(settled.state.bannerIsError)
        assertEquals(
            listOf(
                ReaderEffectV2.LoadPage(defaultQuery, anchor = PageAnchor.Start, append = false),
                ReaderEffectV2.ReloadSources,
            ),
            settled.effects,
        )
    }

    @Test
    fun refreshDueSettledWithNoDueSourcesSaysSo() {
        val pending = ready().copy(
            scheduler = ReaderSchedulerV2(isRunning = true, dueCount = 0),
            schedulerRefreshing = true,
        )
        val settled = ReaderReducerV2.reduce(
            pending,
            ReaderEventV2.RefreshDueSettled(ReaderRefreshReportV2()),
        )

        assertEquals("没有到期的订阅源", settled.state.bannerMessage)
        assertTrue(settled.effects.isEmpty())
    }

    @Test
    fun refreshDueFailureKeepsTheErrorAndBanners() {
        val pending = ready().copy(
            scheduler = ReaderSchedulerV2(isRunning = true),
            schedulerRefreshing = true,
        )
        val failed = ReaderReducerV2.reduce(pending, ReaderEventV2.RefreshDueFailed("网络不可用"))

        assertFalse(failed.state.schedulerRefreshing)
        assertTrue(failed.state.bannerIsError)
        assertEquals("网络不可用", failed.state.schedulerError)
        assertEquals("到期刷新失败：网络不可用", failed.state.bannerMessage)
    }

    @Test
    fun autoRefreshToggleWritesThroughThePort() {
        val reduction = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceAutoRefresh("src-tech", enabled = false),
        )

        assertTrue("src-tech" in reduction.state.savingRefreshSourceIds)
        assertEquals(
            listOf(
                ReaderEffectV2.UpdateSourceRefresh(
                    sourceId = "src-tech",
                    autoRefresh = false,
                    intervalMs = ReaderDefaultRefreshIntervalMsV2,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun intervalChangeWritesThroughThePortAndRejectsInvalidValues() {
        val changed = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceRefreshInterval("src-tech", 900_000L),
        )
        assertEquals(
            listOf(
                ReaderEffectV2.UpdateSourceRefresh(
                    sourceId = "src-tech",
                    autoRefresh = true,
                    intervalMs = 900_000L,
                ),
            ),
            changed.effects,
        )

        val tooFast = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceRefreshInterval("src-tech", 1_000L),
        )
        assertTrue(tooFast.effects.isEmpty())

        val same = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceRefreshInterval(
                "src-tech",
                ReaderDefaultRefreshIntervalMsV2,
            ),
        )
        assertTrue(same.effects.isEmpty())

        val unknown = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceAutoRefresh("missing", enabled = false),
        )
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun savedRefreshSettingsUpdateTheSourceAndClearPending() {
        val pending = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceAutoRefresh("src-tech", enabled = false),
        ).state
        val settled = ReaderReducerV2.reduce(
            pending,
            ReaderEventV2.SourceRefreshSaved(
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
        val pending = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SetSourceAutoRefresh("src-tech", enabled = false),
        ).state
        val failed = ReaderReducerV2.reduce(
            pending,
            ReaderEventV2.SourceRefreshSaveFailed("src-tech", "数据库忙"),
        )

        assertTrue(failed.state.savingRefreshSourceIds.isEmpty())
        assertTrue(failed.state.bannerIsError)
        assertEquals("保存自动刷新设置失败：数据库忙", failed.state.bannerMessage)
        assertTrue(failed.state.sources.first { it.id == "src-tech" }.autoRefresh)
    }

    @Test
    fun noSchedulerLeavesTheSheetInTheNotWiredState() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowScheduler).state
        assertNull(opened.scheduler)
    }
}
