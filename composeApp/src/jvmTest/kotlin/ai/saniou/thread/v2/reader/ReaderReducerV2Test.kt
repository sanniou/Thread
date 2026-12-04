package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure reducer coverage for the list surface: the executed query, filtered
 * paging, counts, refresh flags, scheduler state and article actions.
 */
class ReaderReducerV2Test {

    private val defaultQuery = ReaderArticleQueryV2()

    private fun sourcesLoaded(): ReaderStateV2 = ReaderReducerV2.reduce(
        ReaderStateV2(),
        ReaderEventV2.SourcesLoaded(readerTestSources),
    ).state

    private fun counted(
        state: ReaderStateV2,
        query: ReaderArticleQueryV2,
        all: Int,
        unread: Int,
        bookmarked: Int,
    ): ReaderStateV2 = ReaderReducerV2.reduce(
        state,
        ReaderEventV2.CountsLoaded(query, ReaderFilterCountsV2(all, unread, bookmarked)),
    ).state

    private fun ready(): ReaderStateV2 {
        val loaded = ReaderReducerV2.reduce(
            sourcesLoaded(),
            ReaderEventV2.PageLoaded(
                query = defaultQuery,
                items = readerTestArticles,
                totalCount = readerTestArticles.size,
                append = false,
            ),
        ).state
        return counted(loaded, defaultQuery, all = 6, unread = 3, bookmarked = 2)
    }

    @Test
    fun startRequestsTheSourceFlowAndTheFirstFilteredPage() {
        val reduction = ReaderReducerV2.reduce(ReaderStateV2(), ReaderEventV2.Start)

        assertEquals(ReaderPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ReaderEffectV2.ReloadSources,
                ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false),
            ),
            reduction.effects,
        )
    }

    @Test
    fun sourcesLoadKeepsAValidSelectionAndDropsStaleArticleRows() {
        val techQuery = defaultQuery.copy(sourceId = "src-tech")
        val selected = counted(
            ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-tech")).state,
            techQuery,
            all = 3,
            unread = 2,
            bookmarked = 1,
        )
        val refreshed = ReaderReducerV2.reduce(
            selected,
            ReaderEventV2.SourcesLoaded(
                listOf(readerTestSources[0], readerTestSources[2]),
            ),
        ).state

        assertEquals("src-tech", refreshed.selectedSourceId)
        assertTrue(refreshed.sourcesLoaded)
        assertTrue(refreshed.articles.none { it.sourceId == "src-design" })
    }

    @Test
    fun aDeletedSelectedSourceFallsBackToAllArticlesAndReloads() {
        val selected = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-design")).state
        val refreshed = ReaderReducerV2.reduce(
            selected,
            ReaderEventV2.SourcesLoaded(
                listOf(readerTestSources[0], readerTestSources[2]),
            ),
        )

        assertNull(refreshed.state.selectedSourceId)
        assertEquals(ReaderPhaseV2.Loading, refreshed.state.phase)
        assertEquals(
            listOf(ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false)),
            refreshed.effects,
        )
    }

    @Test
    fun selectingAnUnknownSourceIsIgnored() {
        val before = ready()
        val reduction = ReaderReducerV2.reduce(before, ReaderEventV2.SelectSource("gone"))

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun selectingASourceReplacesTheQueryClearsRowsAndLoadsItsPage() {
        val reduction = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-tech"))
        val query = ReaderArticleQueryV2(sourceId = "src-tech")

        assertEquals(query, reduction.state.query)
        assertTrue(reduction.state.articles.isEmpty())
        assertEquals(0, reduction.state.totalCount)
        assertEquals(ReaderPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(ReaderEffectV2.LoadPage(query, PageAnchor.Start, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun selectingAFilterReplacesTheQueryAndLoadsItsPage() {
        val reduction = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.SelectFilter(ReaderFilterV2.Unread),
        )
        val query = ReaderArticleQueryV2(filter = ReaderFilterV2.Unread)

        assertEquals(query, reduction.state.query)
        assertTrue(reduction.state.articles.isEmpty())
        assertEquals(
            listOf(ReaderEffectV2.LoadPage(query, PageAnchor.Start, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun searchIsDebouncedByTheStoreAndAppliedOnlyWhenItMatchesTheInput() {
        val typed = ReaderReducerV2.reduce(ready(), ReaderEventV2.SearchChanged("排版"))
        assertEquals("排版", typed.state.searchInput)
        assertEquals(defaultQuery, typed.state.query)
        assertEquals(listOf<ReaderEffectV2>(ReaderEffectV2.ApplySearch("排版")), typed.effects)

        // A debounce that lost the race is ignored.
        val stale = ReaderReducerV2.reduce(
            typed.state,
            ReaderEventV2.SearchApplied("旧关键词"),
        )
        assertTrue(stale.effects.isEmpty())
        assertEquals(defaultQuery, stale.state.query)

        val applied = ReaderReducerV2.reduce(
            typed.state,
            ReaderEventV2.SearchApplied("  排版  "),
        )
        val query = ReaderArticleQueryV2(search = "排版")
        assertEquals(query, applied.state.query)
        assertTrue(applied.state.articles.isEmpty())
        assertEquals(
            listOf(ReaderEffectV2.LoadPage(query, PageAnchor.Start, append = false)),
            applied.effects,
        )
    }

    @Test
    fun applyingTheSameSearchTwiceDoesNotPageAgain() {
        val applied = ReaderReducerV2.reduce(
            ReaderReducerV2.reduce(ready(), ReaderEventV2.SearchChanged("排版")).state,
            ReaderEventV2.SearchApplied("排版"),
        ).state
        val again = ReaderReducerV2.reduce(applied, ReaderEventV2.SearchApplied("排版"))

        assertEquals(applied, again.state)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun clearFiltersResetsSourceFilterAndSearchInOneTransition() {
        val filtered = counted(
            ReaderReducerV2.reduce(
                ReaderReducerV2.reduce(ready(), ReaderEventV2.SearchChanged("排版")).state,
                ReaderEventV2.SearchApplied("排版"),
            ).state,
            ReaderArticleQueryV2(search = "排版"),
            all = 1,
            unread = 1,
            bookmarked = 0,
        ).let { ReaderReducerV2.reduce(it, ReaderEventV2.SelectFilter(ReaderFilterV2.Unread)).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.SelectSource("src-tech")).state }

        val cleared = ReaderReducerV2.reduce(filtered, ReaderEventV2.ClearFilters)

        assertEquals(ReaderArticleQueryV2(), cleared.state.query)
        assertEquals("", cleared.state.searchInput)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false)),
            cleared.effects,
        )
    }

    @Test
    fun countsAreOnlyAcceptedForTheActiveQuery() {
        val stale = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.CountsLoaded(
                ReaderArticleQueryV2(sourceId = "src-design"),
                ReaderFilterCountsV2(all = 99, unread = 99, bookmarked = 0),
            ),
        ).state
        assertEquals(6, stale.counts.all)

        val fresh = counted(ready(), defaultQuery, all = 8, unread = 4, bookmarked = 3)
        assertEquals(8, fresh.filterCount(ReaderFilterV2.All))
        assertEquals(4, fresh.filterCount(ReaderFilterV2.Unread))
        assertEquals(3, fresh.filterCount(ReaderFilterV2.Bookmarked))
    }

    @Test
    fun sourceAndFilterCountsComeFromRepositoryCountsNotTheLoadedWindow() {
        val techQuery = defaultQuery.copy(sourceId = "src-tech")
        val state = counted(
            ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-tech")).state,
            techQuery,
            all = 3,
            unread = 2,
            bookmarked = 1,
        )

        assertEquals(3, state.filterCount(ReaderFilterV2.All))
        assertEquals(2, state.filterCount(ReaderFilterV2.Unread))
        assertEquals(1, state.filterCount(ReaderFilterV2.Bookmarked))
        assertTrue(state.hasActiveFilters)
        // Source counts are live repository counts, independent of the page.
        assertEquals(3, state.articleCountFor("src-tech"))
        assertEquals(2, state.unreadCountFor("src-tech"))
        assertEquals(6, state.allArticleCount)
        assertEquals(3, state.allUnreadCount)
    }

    @Test
    fun emptyFilteringUsesTheFilteredEmptyReason() {
        val bookmarkedQuery = ReaderArticleQueryV2(filter = ReaderFilterV2.Bookmarked)
        val state = counted(
            ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectFilter(ReaderFilterV2.Bookmarked)).state,
            bookmarkedQuery,
            all = 6,
            unread = 3,
            bookmarked = 0,
        ).let {
            ReaderReducerV2.reduce(
                it,
                ReaderEventV2.PageLoaded(
                    query = bookmarkedQuery,
                    items = emptyList(),
                    totalCount = 0,
                    append = false,
                ),
            ).state
        }

        assertTrue(state.isEmpty)
        assertEquals(ThreadEmptyReasonV2.FilteredEmpty, state.emptyReason)
    }

    @Test
    fun refreshAllSetsAndClearsTheFlagAndReloadsOnSuccess() {
        val started = ReaderReducerV2.reduce(ready(), ReaderEventV2.RefreshAll)
        assertTrue(started.state.refreshingAll)
        assertEquals(listOf<ReaderEffectV2>(ReaderEffectV2.RefreshAll), started.effects)

        val settled = ReaderReducerV2.reduce(
            started.state,
            ReaderEventV2.RefreshAllSettled(
                ReaderRefreshReportV2(
                    refreshedSourceIds = setOf("src-tech", "src-design"),
                    failures = mapOf("src-daily" to "timeout"),
                ),
            ),
        )
        assertFalse(settled.state.refreshingAll)
        assertTrue(settled.state.bannerIsError)
        assertTrue(settled.state.bannerMessage!!.contains("已刷新 2 个订阅源"))
        assertTrue(settled.state.bannerMessage.contains("日常随笔"))
        assertEquals(
            listOf(
                ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false),
                ReaderEffectV2.ReloadSources,
            ),
            settled.effects,
        )
    }

    @Test
    fun refreshAllFailureIsAWarningBanner() {
        val started = ReaderReducerV2.reduce(ready(), ReaderEventV2.RefreshAll).state
        val failed = ReaderReducerV2.reduce(
            started,
            ReaderEventV2.RefreshAllFailed("网络不可用"),
        )

        assertFalse(failed.state.refreshingAll)
        assertTrue(failed.state.bannerIsError)
        assertEquals("网络不可用", failed.state.bannerMessage)
    }

    @Test
    fun refreshingOneSourceTracksItsOwnIdAndReloadsOnSuccess() {
        val started = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.RefreshSource("src-tech"),
        )
        assertEquals(setOf("src-tech"), started.state.refreshingSourceIds)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.RefreshSource("src-tech")),
            started.effects,
        )

        val settled = ReaderReducerV2.reduce(
            started.state,
            ReaderEventV2.RefreshSourceSettled("src-tech"),
        )
        assertTrue(settled.state.refreshingSourceIds.isEmpty())
        assertEquals("「技术与生活」已刷新", settled.state.bannerMessage)
        assertEquals(
            listOf(
                ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false),
                ReaderEffectV2.ReloadSources,
            ),
            settled.effects,
        )
    }

    @Test
    fun refreshingOneSourceFailureKeepsTheListAndShowsTheReason() {
        val started = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.RefreshSource("src-tech"),
        ).state
        val settled = ReaderReducerV2.reduce(
            started,
            ReaderEventV2.RefreshSourceSettled("src-tech", message = "HTTP 503"),
        )

        assertEquals(readerTestArticles, settled.state.articles)
        assertTrue(settled.state.refreshingSourceIds.isEmpty())
        assertTrue(settled.state.bannerIsError)
        assertEquals("刷新「技术与生活」失败：HTTP 503", settled.state.bannerMessage)
        assertTrue(settled.effects.isEmpty())
    }

    @Test
    fun loadMoreRequestsTheNextTokenAndAppendsWithoutDuplicates() {
        val token = PageToken("reader-page-2")
        val pageable = ready().copy(totalCount = 8, nextToken = token, hasMore = true)
        val loaded = ReaderReducerV2.reduce(pageable, ReaderEventV2.LoadMore)
        assertTrue(loaded.state.loadingMore)
        assertEquals(
            listOf(ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.After(token), append = true)),
            loaded.effects,
        )

        val next = readerArticle(
            id = "a7",
            sourceId = "src-tech",
            sourceName = "技术与生活",
            title = "第七篇",
        )
        val appended = ReaderReducerV2.reduce(
            loaded.state,
            ReaderEventV2.PageLoaded(
                query = defaultQuery,
                items = listOf(readerTestArticles.first(), next),
                totalCount = 8,
                nextToken = null,
                append = true,
            ),
        )
        assertEquals(7, appended.state.articles.size)
        assertEquals(7, appended.state.articles.map { it.id }.distinct().size)
        assertNull(appended.state.nextToken)
        assertEquals(8, appended.state.totalCount)
        assertFalse(appended.state.hasMore)
        assertFalse(appended.state.loadingMore)
    }

    @Test
    fun changingTheSourceOrFilterDropsTheTokenAndRestarts() {
        val token = PageToken("reader-page-2")
        val pageable = ready().copy(nextToken = token, hasMore = true)

        val source = ReaderReducerV2.reduce(pageable, ReaderEventV2.SelectSource("src-tech"))
        assertNull(source.state.nextToken)
        assertFalse(source.state.hasMore)
        assertEquals(
            listOf<ReaderEffectV2>(
                ReaderEffectV2.LoadPage(source.state.query, PageAnchor.Start, append = false),
            ),
            source.effects,
        )

        val filter = ReaderReducerV2.reduce(
            pageable,
            ReaderEventV2.SelectFilter(ReaderFilterV2.Unread),
        )
        assertNull(filter.state.nextToken)
        assertFalse(filter.state.hasMore)
        assertEquals(
            PageAnchor.Start,
            (filter.effects.single() as ReaderEffectV2.LoadPage).anchor,
        )
    }

    @Test
    fun staleTokenRestartsTheQueryInsteadOfReusingIt() {
        val stale = ready().copy(
            nextToken = PageToken("old-filter"),
            hasMore = true,
            loadingMore = true,
        )

        val restarted = ReaderReducerV2.reduce(
            stale,
            ReaderEventV2.PageFailed(
                query = defaultQuery,
                message = "stale",
                append = true,
                staleToken = true,
            ),
        )

        assertNull(restarted.state.nextToken)
        assertFalse(restarted.state.hasMore)
        assertFalse(restarted.state.loadingMore)
        assertTrue(restarted.state.articles.isEmpty())
        val effect = restarted.effects.single() as ReaderEffectV2.LoadPage
        assertEquals(PageAnchor.Start, effect.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun aPageForAnOldQueryIsDropped() {
        val newQuery = ReaderArticleQueryV2(filter = ReaderFilterV2.Unread)
        val state = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectFilter(ReaderFilterV2.Unread)).state

        val stale = ReaderReducerV2.reduce(
            state,
            ReaderEventV2.PageLoaded(
                query = defaultQuery,
                items = readerTestArticles,
                totalCount = 6,
                append = false,
            ),
        )
        assertEquals(state, stale.state)
        assertTrue(stale.effects.isEmpty())
        assertEquals(newQuery, state.query)
    }

    @Test
    fun appendFailureKeepsTheListAndFlagsABanner() {
        val loaded = ReaderReducerV2.reduce(
            ready().copy(totalCount = 8, nextToken = PageToken("p2"), hasMore = true),
            ReaderEventV2.LoadMore,
        ).state
        val failed = ReaderReducerV2.reduce(
            loaded,
            ReaderEventV2.PageFailed(defaultQuery, "更多文章读取失败", append = true),
        )

        assertEquals(ReaderPhaseV2.Ready, failed.state.phase)
        assertEquals(readerTestArticles, failed.state.articles)
        assertFalse(failed.state.loadingMore)
        assertTrue(failed.state.bannerIsError)
        assertEquals("更多文章读取失败", failed.state.bannerMessage)
    }

    @Test
    fun theFirstPageFailureIsAnErrorState() {
        val loaded = sourcesLoaded()
        val failed = ReaderReducerV2.reduce(
            loaded,
            ReaderEventV2.PageFailed(defaultQuery, "离线", append = false),
        )

        assertEquals(ReaderPhaseV2.Error, failed.state.phase)
        assertEquals("离线", failed.state.errorMessage)
        assertFalse(failed.state.isInitialLoading)
    }

    @Test
    fun retryReloadsTheActiveQueryAndOnlyRestartsSourcesWhenTheyFailed() {
        val failed = ReaderReducerV2.reduce(
            sourcesLoaded(),
            ReaderEventV2.PageFailed(defaultQuery, "离线", append = false),
        ).state
        val retried = ReaderReducerV2.reduce(failed, ReaderEventV2.Retry)

        assertEquals(ReaderPhaseV2.Loading, retried.state.phase)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false)),
            retried.effects,
        )

        val sourceFailure = failed.copy(sourcesError = "列表失败")
        val retriedBoth = ReaderReducerV2.reduce(sourceFailure, ReaderEventV2.Retry)
        assertEquals(
            listOf(
                ReaderEffectV2.ReloadSources,
                ReaderEffectV2.LoadPage(defaultQuery, PageAnchor.Start, append = false),
            ),
            retriedBoth.effects,
        )
    }

    @Test
    fun clickingAnArticleOpensTheRouteForKnownRowsOnly() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ArticleClicked("a1"))
        assertEquals(listOf<ReaderEffectV2>(ReaderEffectV2.OpenArticle("a1")), opened.effects)

        val unknown = ReaderReducerV2.reduce(ready(), ReaderEventV2.ArticleClicked("missing"))
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun copyAndShareUseTheRealArticleLink() {
        val copied = ReaderReducerV2.reduce(ready(), ReaderEventV2.CopyArticleLink("a1"))
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.CopyArticleLink("https://src-tech.example/articles/a1")),
            copied.effects,
        )

        val shared = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShareArticle("a1"))
        assertEquals(
            listOf(
                ReaderEffectV2.ShareArticle(
                    title = "长文阅读的排版实验",
                    link = "https://src-tech.example/articles/a1",
                ),
            ),
            shared.effects,
        )

        val blankLink = ready().copy(
            articles = listOf(readerTestArticles.first().copy(link = "")),
        )
        assertTrue(
            ReaderReducerV2.reduce(blankLink, ReaderEventV2.CopyArticleLink("a1")).effects.isEmpty(),
        )
    }

    @Test
    fun dismissBannerClearsCopyStatus() {
        val copied = ReaderReducerV2.reduce(ready(), ReaderEventV2.ArticleLinkCopied).state
        assertEquals("已复制文章链接", copied.bannerMessage)

        val dismissed = ReaderReducerV2.reduce(copied, ReaderEventV2.DismissBanner).state
        assertNull(dismissed.bannerMessage)
        assertFalse(dismissed.bannerIsError)
    }
}
