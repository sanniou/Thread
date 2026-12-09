package ai.saniou.thread.feature.reader

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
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
class ReaderReducerTest {

    private val defaultQuery = ReaderArticleQuery()

    private fun sourcesLoaded(): ReaderState = ReaderReducer.reduce(
        ReaderState(),
        ReaderEvent.SourcesLoaded(readerTestSources),
    ).state

    private fun counted(
        state: ReaderState,
        query: ReaderArticleQuery,
        all: Int,
        unread: Int,
        bookmarked: Int,
    ): ReaderState = ReaderReducer.reduce(
        state,
        ReaderEvent.CountsLoaded(query, ReaderFilterCounts(all, unread, bookmarked)),
    ).state

    private fun ready(): ReaderState {
        val loaded = ReaderReducer.reduce(
            sourcesLoaded(),
            ReaderEvent.PageLoaded(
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
        val reduction = ReaderReducer.reduce(ReaderState(), ReaderEvent.Start)

        assertEquals(ReaderPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ReaderEffect.ReloadSources,
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
            ),
            reduction.effects,
        )
    }

    @Test
    fun sourcesLoadKeepsAValidSelectionAndDropsStaleArticleRows() {
        val techQuery = defaultQuery.copy(sourceId = "src-tech")
        val selected = counted(
            ReaderReducer.reduce(ready(), ReaderEvent.SelectSource("src-tech")).state,
            techQuery,
            all = 3,
            unread = 2,
            bookmarked = 1,
        )
        val refreshed = ReaderReducer.reduce(
            selected,
            ReaderEvent.SourcesLoaded(
                listOf(readerTestSources[0], readerTestSources[2]),
            ),
        ).state

        assertEquals("src-tech", refreshed.selectedSourceId)
        assertTrue(refreshed.sourcesLoaded)
        assertTrue(refreshed.articles.none { it.sourceId == "src-design" })
    }

    @Test
    fun aDeletedSelectedSourceFallsBackToAllArticlesAndReloads() {
        val selected = ReaderReducer.reduce(ready(), ReaderEvent.SelectSource("src-design")).state
        val refreshed = ReaderReducer.reduce(
            selected,
            ReaderEvent.SourcesLoaded(
                listOf(readerTestSources[0], readerTestSources[2]),
            ),
        )

        assertNull(refreshed.state.selectedSourceId)
        assertEquals(ReaderPhase.Loading, refreshed.state.phase)
        assertEquals(
            listOf(ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false)),
            refreshed.effects,
        )
    }

    @Test
    fun selectingAnUnknownSourceIsIgnored() {
        val before = ready()
        val reduction = ReaderReducer.reduce(before, ReaderEvent.SelectSource("gone"))

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun selectingASourceReplacesTheQueryClearsRowsAndLoadsItsPage() {
        val reduction = ReaderReducer.reduce(ready(), ReaderEvent.SelectSource("src-tech"))
        val query = ReaderArticleQuery(sourceId = "src-tech")

        assertEquals(query, reduction.state.query)
        assertTrue(reduction.state.articles.isEmpty())
        assertEquals(0, reduction.state.totalCount)
        assertEquals(ReaderPhase.Loading, reduction.state.phase)
        assertEquals(
            listOf(ReaderEffect.LoadPage(query, PageAnchor.Start, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun selectingAFilterReplacesTheQueryAndLoadsItsPage() {
        val reduction = ReaderReducer.reduce(
            ready(),
            ReaderEvent.SelectFilter(ReaderFilter.Unread),
        )
        val query = ReaderArticleQuery(filter = ReaderFilter.Unread)

        assertEquals(query, reduction.state.query)
        assertTrue(reduction.state.articles.isEmpty())
        assertEquals(
            listOf(ReaderEffect.LoadPage(query, PageAnchor.Start, append = false)),
            reduction.effects,
        )
    }

    @Test
    fun searchIsDebouncedByTheStoreAndAppliedOnlyWhenItMatchesTheInput() {
        val typed = ReaderReducer.reduce(ready(), ReaderEvent.SearchChanged("排版"))
        assertEquals("排版", typed.state.searchInput)
        assertEquals(defaultQuery, typed.state.query)
        assertEquals(listOf<ReaderEffect>(ReaderEffect.ApplySearch("排版")), typed.effects)

        // A debounce that lost the race is ignored.
        val stale = ReaderReducer.reduce(
            typed.state,
            ReaderEvent.SearchApplied("旧关键词"),
        )
        assertTrue(stale.effects.isEmpty())
        assertEquals(defaultQuery, stale.state.query)

        val applied = ReaderReducer.reduce(
            typed.state,
            ReaderEvent.SearchApplied("  排版  "),
        )
        val query = ReaderArticleQuery(search = "排版")
        assertEquals(query, applied.state.query)
        assertTrue(applied.state.articles.isEmpty())
        assertEquals(
            listOf(ReaderEffect.LoadPage(query, PageAnchor.Start, append = false)),
            applied.effects,
        )
    }

    @Test
    fun applyingTheSameSearchTwiceDoesNotPageAgain() {
        val applied = ReaderReducer.reduce(
            ReaderReducer.reduce(ready(), ReaderEvent.SearchChanged("排版")).state,
            ReaderEvent.SearchApplied("排版"),
        ).state
        val again = ReaderReducer.reduce(applied, ReaderEvent.SearchApplied("排版"))

        assertEquals(applied, again.state)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun clearFiltersResetsSourceFilterAndSearchInOneTransition() {
        val filtered = counted(
            ReaderReducer.reduce(
                ReaderReducer.reduce(ready(), ReaderEvent.SearchChanged("排版")).state,
                ReaderEvent.SearchApplied("排版"),
            ).state,
            ReaderArticleQuery(search = "排版"),
            all = 1,
            unread = 1,
            bookmarked = 0,
        ).let { ReaderReducer.reduce(it, ReaderEvent.SelectFilter(ReaderFilter.Unread)).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.SelectSource("src-tech")).state }

        val cleared = ReaderReducer.reduce(filtered, ReaderEvent.ClearFilters)

        assertEquals(ReaderArticleQuery(), cleared.state.query)
        assertEquals("", cleared.state.searchInput)
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false)),
            cleared.effects,
        )
    }

    @Test
    fun countsAreOnlyAcceptedForTheActiveQuery() {
        val stale = ReaderReducer.reduce(
            ready(),
            ReaderEvent.CountsLoaded(
                ReaderArticleQuery(sourceId = "src-design"),
                ReaderFilterCounts(all = 99, unread = 99, bookmarked = 0),
            ),
        ).state
        assertEquals(6, stale.counts.all)

        val fresh = counted(ready(), defaultQuery, all = 8, unread = 4, bookmarked = 3)
        assertEquals(8, fresh.filterCount(ReaderFilter.All))
        assertEquals(4, fresh.filterCount(ReaderFilter.Unread))
        assertEquals(3, fresh.filterCount(ReaderFilter.Bookmarked))
    }

    @Test
    fun sourceAndFilterCountsComeFromRepositoryCountsNotTheLoadedWindow() {
        val techQuery = defaultQuery.copy(sourceId = "src-tech")
        val state = counted(
            ReaderReducer.reduce(ready(), ReaderEvent.SelectSource("src-tech")).state,
            techQuery,
            all = 3,
            unread = 2,
            bookmarked = 1,
        )

        assertEquals(3, state.filterCount(ReaderFilter.All))
        assertEquals(2, state.filterCount(ReaderFilter.Unread))
        assertEquals(1, state.filterCount(ReaderFilter.Bookmarked))
        assertTrue(state.hasActiveFilters)
        // Source counts are live repository counts, independent of the page.
        assertEquals(3, state.articleCountFor("src-tech"))
        assertEquals(2, state.unreadCountFor("src-tech"))
        assertEquals(6, state.allArticleCount)
        assertEquals(3, state.allUnreadCount)
    }

    @Test
    fun emptyFilteringUsesTheFilteredEmptyReason() {
        val bookmarkedQuery = ReaderArticleQuery(filter = ReaderFilter.Bookmarked)
        val state = counted(
            ReaderReducer.reduce(ready(), ReaderEvent.SelectFilter(ReaderFilter.Bookmarked)).state,
            bookmarkedQuery,
            all = 6,
            unread = 3,
            bookmarked = 0,
        ).let {
            ReaderReducer.reduce(
                it,
                ReaderEvent.PageLoaded(
                    query = bookmarkedQuery,
                    items = emptyList(),
                    totalCount = 0,
                    append = false,
                ),
            ).state
        }

        assertTrue(state.isEmpty)
        assertEquals(ThreadEmptyReason.FilteredEmpty, state.emptyReason)
    }

    @Test
    fun refreshAllSetsAndClearsTheFlagAndReloadsOnSuccess() {
        val started = ReaderReducer.reduce(ready(), ReaderEvent.RefreshAll)
        assertTrue(started.state.refreshingAll)
        assertEquals(listOf<ReaderEffect>(ReaderEffect.RefreshAll), started.effects)

        val settled = ReaderReducer.reduce(
            started.state,
            ReaderEvent.RefreshAllSettled(
                ReaderRefreshReport(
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
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
                ReaderEffect.ReloadSources,
            ),
            settled.effects,
        )
    }

    @Test
    fun refreshAllFailureIsAWarningBanner() {
        val started = ReaderReducer.reduce(ready(), ReaderEvent.RefreshAll).state
        val failed = ReaderReducer.reduce(
            started,
            ReaderEvent.RefreshAllFailed("网络不可用"),
        )

        assertFalse(failed.state.refreshingAll)
        assertTrue(failed.state.bannerIsError)
        assertEquals("网络不可用", failed.state.bannerMessage)
    }

    @Test
    fun refreshingOneSourceTracksItsOwnIdAndReloadsOnSuccess() {
        val started = ReaderReducer.reduce(
            ready(),
            ReaderEvent.RefreshSource("src-tech"),
        )
        assertEquals(setOf("src-tech"), started.state.refreshingSourceIds)
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.RefreshSource("src-tech")),
            started.effects,
        )

        val settled = ReaderReducer.reduce(
            started.state,
            ReaderEvent.RefreshSourceSettled("src-tech"),
        )
        assertTrue(settled.state.refreshingSourceIds.isEmpty())
        assertEquals("「技术与生活」已刷新", settled.state.bannerMessage)
        assertEquals(
            listOf(
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
                ReaderEffect.ReloadSources,
            ),
            settled.effects,
        )
    }

    @Test
    fun refreshingOneSourceFailureKeepsTheListAndShowsTheReason() {
        val started = ReaderReducer.reduce(
            ready(),
            ReaderEvent.RefreshSource("src-tech"),
        ).state
        val settled = ReaderReducer.reduce(
            started,
            ReaderEvent.RefreshSourceSettled("src-tech", message = "HTTP 503"),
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
        val loaded = ReaderReducer.reduce(pageable, ReaderEvent.LoadMore)
        assertTrue(loaded.state.loadingMore)
        assertEquals(
            listOf(ReaderEffect.LoadPage(defaultQuery, PageAnchor.After(token), append = true)),
            loaded.effects,
        )

        val next = readerArticle(
            id = "a7",
            sourceId = "src-tech",
            sourceName = "技术与生活",
            title = "第七篇",
        )
        val appended = ReaderReducer.reduce(
            loaded.state,
            ReaderEvent.PageLoaded(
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

        val source = ReaderReducer.reduce(pageable, ReaderEvent.SelectSource("src-tech"))
        assertNull(source.state.nextToken)
        assertFalse(source.state.hasMore)
        assertEquals(
            listOf<ReaderEffect>(
                ReaderEffect.LoadPage(source.state.query, PageAnchor.Start, append = false),
            ),
            source.effects,
        )

        val filter = ReaderReducer.reduce(
            pageable,
            ReaderEvent.SelectFilter(ReaderFilter.Unread),
        )
        assertNull(filter.state.nextToken)
        assertFalse(filter.state.hasMore)
        assertEquals(
            PageAnchor.Start,
            (filter.effects.single() as ReaderEffect.LoadPage).anchor,
        )
    }

    @Test
    fun staleTokenRestartsTheQueryInsteadOfReusingIt() {
        val stale = ready().copy(
            nextToken = PageToken("old-filter"),
            hasMore = true,
            loadingMore = true,
        )

        val restarted = ReaderReducer.reduce(
            stale,
            ReaderEvent.PageFailed(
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
        val effect = restarted.effects.single() as ReaderEffect.LoadPage
        assertEquals(PageAnchor.Start, effect.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun aPageForAnOldQueryIsDropped() {
        val newQuery = ReaderArticleQuery(filter = ReaderFilter.Unread)
        val state = ReaderReducer.reduce(ready(), ReaderEvent.SelectFilter(ReaderFilter.Unread)).state

        val stale = ReaderReducer.reduce(
            state,
            ReaderEvent.PageLoaded(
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
        val loaded = ReaderReducer.reduce(
            ready().copy(totalCount = 8, nextToken = PageToken("p2"), hasMore = true),
            ReaderEvent.LoadMore,
        ).state
        val failed = ReaderReducer.reduce(
            loaded,
            ReaderEvent.PageFailed(defaultQuery, "更多文章读取失败", append = true),
        )

        assertEquals(ReaderPhase.Ready, failed.state.phase)
        assertEquals(readerTestArticles, failed.state.articles)
        assertFalse(failed.state.loadingMore)
        assertTrue(failed.state.bannerIsError)
        assertEquals("更多文章读取失败", failed.state.bannerMessage)
    }

    @Test
    fun theFirstPageFailureIsAnErrorState() {
        val loaded = sourcesLoaded()
        val failed = ReaderReducer.reduce(
            loaded,
            ReaderEvent.PageFailed(defaultQuery, "离线", append = false),
        )

        assertEquals(ReaderPhase.Error, failed.state.phase)
        assertEquals("离线", failed.state.errorMessage)
        assertFalse(failed.state.isInitialLoading)
    }

    @Test
    fun retryReloadsTheActiveQueryAndOnlyRestartsSourcesWhenTheyFailed() {
        val failed = ReaderReducer.reduce(
            sourcesLoaded(),
            ReaderEvent.PageFailed(defaultQuery, "离线", append = false),
        ).state
        val retried = ReaderReducer.reduce(failed, ReaderEvent.Retry)

        assertEquals(ReaderPhase.Loading, retried.state.phase)
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false)),
            retried.effects,
        )

        val sourceFailure = failed.copy(sourcesError = "列表失败")
        val retriedBoth = ReaderReducer.reduce(sourceFailure, ReaderEvent.Retry)
        assertEquals(
            listOf(
                ReaderEffect.ReloadSources,
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
            ),
            retriedBoth.effects,
        )
    }

    @Test
    fun clickingAnArticleOpensTheRouteForKnownRowsOnly() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ArticleClicked("a1"))
        assertEquals(listOf<ReaderEffect>(ReaderEffect.OpenArticle("a1")), opened.effects)

        val unknown = ReaderReducer.reduce(ready(), ReaderEvent.ArticleClicked("missing"))
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun copyAndShareUseTheRealArticleLink() {
        val copied = ReaderReducer.reduce(ready(), ReaderEvent.CopyArticleLink("a1"))
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.CopyArticleLink("https://src-tech.example/articles/a1")),
            copied.effects,
        )

        val shared = ReaderReducer.reduce(ready(), ReaderEvent.ShareArticle("a1"))
        assertEquals(
            listOf(
                ReaderEffect.ShareArticle(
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
            ReaderReducer.reduce(blankLink, ReaderEvent.CopyArticleLink("a1")).effects.isEmpty(),
        )
    }

    @Test
    fun dismissBannerClearsCopyStatus() {
        val copied = ReaderReducer.reduce(ready(), ReaderEvent.ArticleLinkCopied).state
        assertEquals("已复制文章链接", copied.bannerMessage)

        val dismissed = ReaderReducer.reduce(copied, ReaderEvent.DismissBanner).state
        assertNull(dismissed.bannerMessage)
        assertFalse(dismissed.bannerIsError)
    }
}
