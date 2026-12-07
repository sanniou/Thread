package ai.saniou.thread.v2.miniapp

import ai.saniou.thread.domain.source.MiniAppSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 广场 reducer 的规则测试。
 *
 * 这里锁住三件会让页面说谎的事：切换筛选后还接着用旧令牌、追加页失败把列表清空、
 * 以及重复行进入列表。
 */
class MiniAppDirectoryReducerV2Test {

    private fun state() = MiniAppDirectoryStateV2(
        sourceId = "forum",
        sourceName = "Forum",
        phase = MiniAppDirectoryPhaseV2.Ready,
        rows = listOf(row("clock"), row("timer")),
        nextToken = "page-2",
        totalCount = 90,
    )

    @Test
    fun loadRequestsTheFirstPageWithTheCurrentFilters() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            MiniAppDirectoryStateV2(sourceId = "forum", sort = MiniAppSort.Rating, search = " 时钟 "),
            MiniAppDirectoryEventV2.Load,
        )

        assertEquals(MiniAppDirectoryPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                MiniAppDirectoryEffectV2.Load(
                    sourceId = "forum",
                    sort = MiniAppSort.Rating,
                    // The query is trimmed once, here: a leading space would be a different
                    // search term on the server and a different token fingerprint.
                    search = "时钟",
                    favoriteOnly = false,
                    token = null,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun changingTheSortDropsTheOldTokenAndReloads() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.SortChanged(MiniAppSort.Latest),
        )

        assertEquals(MiniAppSort.Latest, reduction.state.sort)
        assertNull(reduction.state.nextToken)
        assertTrue(reduction.state.rows.isEmpty())
        assertEquals(
            listOf(
                MiniAppDirectoryEffectV2.Load(
                    sourceId = "forum",
                    sort = MiniAppSort.Latest,
                    search = "",
                    favoriteOnly = false,
                    token = null,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun selectingTheSameSortDoesNotRefetch() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.SortChanged(MiniAppSort.Hot),
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(state(), reduction.state)
    }

    @Test
    fun changingTheSearchTermDropsTheOldToken() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.SearchChanged("番茄"),
        )

        assertEquals("番茄", reduction.state.search)
        assertNull(reduction.state.nextToken)
        assertEquals(
            "番茄",
            (reduction.effects.single() as MiniAppDirectoryEffectV2.Load).search,
        )
    }

    @Test
    fun togglingFavouriteDropsTheOldToken() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.ToggleFavorite,
        )

        assertEquals(true, reduction.state.favoriteOnly)
        assertNull(reduction.state.nextToken)
        assertEquals(
            true,
            (reduction.effects.single() as MiniAppDirectoryEffectV2.Load).favoriteOnly,
        )
    }

    @Test
    fun loadMoreCarriesTheTokenInsteadOfAPageNumber() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.LoadMore,
        )

        assertEquals(true, reduction.state.loadingMore)
        assertEquals(
            "page-2",
            (reduction.effects.single() as MiniAppDirectoryEffectV2.Load).token,
        )
    }

    @Test
    fun aSecondLoadMoreWhileInFlightDoesNotRequestTheSamePageTwice() {
        val inFlight = state().copy(loadingMore = true)

        val reduction = MiniAppDirectoryReducerV2.reduce(
            inFlight,
            MiniAppDirectoryEventV2.LoadMore,
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(inFlight, reduction.state)
    }

    @Test
    fun loadMoreWithoutATokenIsANoOp() {
        val exhausted = state().copy(nextToken = null)

        val reduction = MiniAppDirectoryReducerV2.reduce(
            exhausted,
            MiniAppDirectoryEventV2.LoadMore,
        )

        assertTrue(reduction.effects.isEmpty())
        assertEquals(false, reduction.state.loadingMore)
    }

    @Test
    fun pageLoadedAppendsAndDeDuplicatesById() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.PageLoaded(
                // The server repeats "timer" because content shifted between pages.
                rows = listOf(row("timer"), row("notes")),
                nextToken = null,
                totalCount = 90,
            ),
        )

        assertEquals(
            listOf("clock", "timer", "notes"),
            reduction.state.rows.map { it.appId },
        )
        assertEquals(false, reduction.state.loadingMore)
        assertNull(reduction.state.nextToken)
    }

    @Test
    fun aFailedAppendKeepsTheRowsAlreadyRead() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state().copy(loadingMore = true),
            MiniAppDirectoryEventV2.PageFailed("网络错误"),
        )

        // The list must not be emptied: "nothing here" would be a lie about the data
        // that was already read successfully.
        assertEquals(listOf("clock", "timer"), reduction.state.rows.map { it.appId })
        assertEquals("网络错误", reduction.state.pageError)
        assertEquals(false, reduction.state.loadingMore)
        assertEquals(MiniAppDirectoryPhaseV2.Ready, reduction.state.phase)
        // The token survives so the retry continues the same page.
        assertEquals("page-2", reduction.state.nextToken)
    }

    @Test
    fun aFailedFirstPageIsAnErrorWithNoRows() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.Failed("该站点没有应用广场"),
        )

        assertEquals(MiniAppDirectoryPhaseV2.Error, reduction.state.phase)
        assertTrue(reduction.state.rows.isEmpty())
        assertNull(reduction.state.nextToken)
        assertEquals("该站点没有应用广场", reduction.state.error)
    }

    @Test
    fun unsupportedIsItsOwnPhaseNotAnError() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.Unsupported("该来源没有应用广场"),
        )

        assertEquals(MiniAppDirectoryPhaseV2.Unsupported, reduction.state.phase)
        assertTrue(reduction.state.rows.isEmpty())
    }

    @Test
    fun anEmptyFilteredResultIsNotTheSameAsAnEmptyPlaza() {
        val filtered = state().copy(
            rows = emptyList(),
            search = "不存在的应用",
            phase = MiniAppDirectoryPhaseV2.Ready,
        )

        assertTrue(filtered.isEmpty)
        assertTrue(filtered.isFiltered)
    }

    @Test
    fun openingARowEmitsTheOpenEffectWithTheServerId() {
        val reduction = MiniAppDirectoryReducerV2.reduce(
            state(),
            MiniAppDirectoryEventV2.OpenApp("clock"),
        )

        assertEquals(
            listOf(MiniAppDirectoryEffectV2.OpenApp("forum", "clock")),
            reduction.effects,
        )
    }

    @Test
    fun ratingWithoutACountStaysUnlabelled() {
        // `rating_average` alone is the site's default, not a score: nobody rated it.
        val unrated = MiniAppRowV2(appId = "clock", name = "时钟", ratingAverage = 0.0)

        assertNull(unrated.ratingLabel)
        assertNull(unrated.usageLabel)
    }

    @Test
    fun aZeroRatingCountIsTreatedAsNoRating() {
        val unrated = MiniAppRowV2(
            appId = "clock",
            name = "时钟",
            ratingAverage = 0.0,
            ratingCount = 0,
        )

        assertNull(unrated.ratingLabel)
    }

    @Test
    fun aRealRatingShowsTheAverageAndTheCount() {
        val rated = MiniAppRowV2(
            appId = "clock",
            name = "时钟",
            ratingAverage = 4.5,
            ratingCount = 12,
        )

        assertEquals("★ 4.5（12 人）", rated.ratingLabel)
    }

    @Test
    fun usageCountZeroIsReportedAsZeroNotAsMissing() {
        val neverUsed = MiniAppRowV2(appId = "clock", name = "时钟", usageCount = 0)

        assertEquals("0 次使用", neverUsed.usageLabel)
    }

    private fun row(appId: String) = MiniAppRowV2(appId = appId, name = appId)
}
