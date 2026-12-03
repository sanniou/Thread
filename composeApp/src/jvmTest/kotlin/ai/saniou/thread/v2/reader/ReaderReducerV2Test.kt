package ai.saniou.thread.v2.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure reducer coverage for the Reader surface: sources, selection, filter,
 * refresh, paging, add/edit/delete source, import/export and article open.
 */
class ReaderReducerV2Test {

    private fun sourcesLoaded(): ReaderStateV2 = ReaderReducerV2.reduce(
        ReaderStateV2(),
        ReaderEventV2.SourcesLoaded(readerTestSources),
    ).state

    private fun ready(): ReaderStateV2 = ReaderReducerV2.reduce(
        sourcesLoaded(),
        ReaderEventV2.ArticlesLoaded(
            articles = readerTestArticles,
            offset = 0,
            hasMore = true,
            append = false,
        ),
    ).state

    @Test
    fun startRequestsTheSourceFlowAndTheFirstPage() {
        val reduction = ReaderReducerV2.reduce(ReaderStateV2(), ReaderEventV2.Start)

        assertEquals(ReaderPhaseV2.Loading, reduction.state.phase)
        assertEquals(
            listOf(
                ReaderEffectV2.ReloadSources,
                ReaderEffectV2.LoadArticles(offset = 0, append = false),
            ),
            reduction.effects,
        )
    }

    @Test
    fun sourcesLoadKeepsAValidSelectionAndDropsStaleArticleRows() {
        val selected = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-tech")).state
        val refreshed = ReaderReducerV2.reduce(
            selected,
            ReaderEventV2.SourcesLoaded(
                listOf(readerTestSources[0], readerTestSources[2]),
            ),
        ).state

        assertEquals("src-tech", refreshed.selectedSourceId)
        assertTrue(refreshed.sourcesLoaded)
        assertEquals(4, refreshed.articles.size)
        assertTrue(refreshed.articles.none { it.sourceId == "src-design" })
    }

    @Test
    fun aDeletedSelectedSourceFallsBackToAllArticles() {
        val selected = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-design")).state
        val refreshed = ReaderReducerV2.reduce(
            selected,
            ReaderEventV2.SourcesLoaded(
                listOf(readerTestSources[0], readerTestSources[2]),
            ),
        ).state

        assertNull(refreshed.selectedSourceId)
    }

    @Test
    fun selectingAnUnknownSourceIsIgnored() {
        val before = ready()
        val reduction = ReaderReducerV2.reduce(before, ReaderEventV2.SelectSource("gone"))

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun sourceAndFilterCountsFollowTheLoadedWindow() {
        val state = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-tech")).state

        assertEquals(3, state.visibleArticles.size)
        assertEquals(3, state.filterCount(ReaderFilterV2.All))
        assertEquals(2, state.filterCount(ReaderFilterV2.Unread))
        assertEquals(1, state.filterCount(ReaderFilterV2.Bookmarked))

        val bookmarked = ReaderReducerV2.reduce(
            state,
            ReaderEventV2.SelectFilter(ReaderFilterV2.Bookmarked),
        ).state
        assertEquals(listOf("a1"), bookmarked.visibleArticles.map { it.id })
        assertTrue(bookmarked.hasActiveFilters)
    }

    @Test
    fun emptyFilteringUsesTheFilteredEmptyReason() {
        val state = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectFilter(ReaderFilterV2.Bookmarked)).state
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.SelectSource("src-tech")).state }

        assertEquals(1, state.visibleArticles.size)
        val empty = ReaderReducerV2.reduce(
            state.copy(articles = state.articles.filterNot { it.bookmarked }),
            ReaderEventV2.SelectSource("src-tech"),
        ).state
        assertTrue(empty.isEmpty)
        assertEquals(
            ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2.FilteredEmpty,
            empty.emptyReason,
        )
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
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 0, append = false)),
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
    fun refreshingOneSourceTracksItsOwnId() {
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
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 0, append = false)),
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
    fun addSourceValidatesNameUrlAndTypeBeforeAnyWrite() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowAddSource)
        assertNotNull(opened.state.sourceDialog)

        val blank = ReaderReducerV2.reduce(opened.state, ReaderEventV2.SaveSource)
        assertEquals("请填写订阅源名称", blank.state.sourceDialog?.error)
        assertTrue(blank.effects.isEmpty())

        val named = blank.state
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogNameChanged("新订阅")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogUrlChanged("ftp://bad")).state }
        val badUrl = ReaderReducerV2.reduce(named, ReaderEventV2.SaveSource)
        assertEquals("订阅地址需以 http:// 或 https:// 开头", badUrl.state.sourceDialog?.error)
        assertTrue(badUrl.effects.isEmpty())

        val json = badUrl.state
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogUrlChanged("https://new.example/feed")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogTypeChanged(ReaderFeedTypeV2.Json)).state }
        assertFalse(json.sourceDialog!!.supportsSubmit)
        val blockedType = ReaderReducerV2.reduce(json, ReaderEventV2.SaveSource)
        assertTrue(blockedType.state.sourceDialog!!.error!!.contains("选择器配置"))
        assertTrue(blockedType.effects.isEmpty())
    }

    @Test
    fun addSourceSubmitsATrimmedRssDraft() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowAddSource).state
        val filled = opened
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogNameChanged("  新订阅  ")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogUrlChanged("  https://new.example/feed.xml  ")).state }
        val submitted = ReaderReducerV2.reduce(filled, ReaderEventV2.SaveSource)

        assertTrue(submitted.state.sourceDialog!!.saving)
        assertEquals(
            listOf(
                ReaderEffectV2.SaveSource(
                    ReaderSourceDraftV2(
                        name = "新订阅",
                        url = "https://new.example/feed.xml",
                        type = ReaderFeedTypeV2.Rss,
                    ),
                ),
            ),
            submitted.effects,
        )
    }

    @Test
    fun addingASourceClosesTheSheetAndReloads() {
        val created = readerSource("src-new", "新订阅")
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowAddSource).state
        val saved = ReaderReducerV2.reduce(
            opened,
            ReaderEventV2.SourceSaved(source = created, created = true),
        )

        assertNull(saved.state.sourceDialog)
        assertTrue(saved.state.sources.any { it.id == "src-new" })
        assertTrue(saved.state.bannerMessage!!.contains("已添加"))
        assertTrue("src-new" in saved.state.refreshingSourceIds)
        assertEquals(
            listOf(
                ReaderEffectV2.LoadArticles(offset = 0, append = false),
                ReaderEffectV2.RefreshSource("src-new"),
            ),
            saved.effects,
        )
    }

    @Test
    fun saveFailureStaysInTheSheetWithTheError() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowAddSource).state
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.SaveSource).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogNameChanged("新订阅")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogUrlChanged("https://new.example/feed")).state }

        val failed = ReaderReducerV2.reduce(
            opened,
            ReaderEventV2.SourceSaveFailed("地址不可达"),
        )

        assertNotNull(failed.state.sourceDialog)
        assertFalse(failed.state.sourceDialog.saving)
        assertEquals("地址不可达", failed.state.sourceDialog.error)
    }

    @Test
    fun editPrefillsTheSourceAndSubmitsAnUpdateDraft() {
        val jsonSource = readerSource(
            id = "src-json",
            name = "JSON 源",
            type = ReaderFeedTypeV2.Json,
            selectorConfig = mapOf("item" to ".item"),
        )
        val state = ReaderReducerV2.reduce(
            ready().let { ReaderReducerV2.reduce(it, ReaderEventV2.SourcesLoaded(readerTestSources + jsonSource)).state },
            ReaderEventV2.ShowEditSource("src-json"),
        )
        val dialog = state.state.sourceDialog!!
        assertTrue(dialog.isEdit)
        assertEquals("src-json", dialog.sourceId)
        assertEquals(mapOf("item" to ".item"), dialog.selectorConfig)
        assertTrue(dialog.supportsSubmit)

        val saved = ReaderReducerV2.reduce(state.state, ReaderEventV2.SaveSource)
        assertEquals(
            listOf(
                ReaderEffectV2.SaveSource(
                    ReaderSourceDraftV2(
                        sourceId = "src-json",
                        name = "JSON 源",
                        url = jsonSource.url,
                        type = ReaderFeedTypeV2.Json,
                        description = "关于 JSON 源 的订阅",
                        selectorConfig = mapOf("item" to ".item"),
                    ),
                ),
            ),
            saved.effects,
        )
    }

    @Test
    fun deletingASourceAsksForConfirmationThenDropsItsRows() {
        val selected = ReaderReducerV2.reduce(ready(), ReaderEventV2.SelectSource("src-tech")).state
        val requested = ReaderReducerV2.reduce(
            selected,
            ReaderEventV2.RequestDeleteSource("src-tech"),
        )
        assertEquals("src-tech", requested.state.pendingDeleteId)
        assertNotNull(requested.state.pendingDeleteSource)

        val confirmed = ReaderReducerV2.reduce(requested.state, ReaderEventV2.ConfirmDeleteSource)
        assertTrue(confirmed.state.deleting)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.DeleteSource("src-tech")),
            confirmed.effects,
        )
        // Scrim/Esc dismissal cannot abandon an in-flight delete.
        assertEquals(
            "src-tech",
            ReaderReducerV2.reduce(confirmed.state, ReaderEventV2.CancelDeleteSource)
                .state.pendingDeleteId,
        )

        val deleted = ReaderReducerV2.reduce(
            confirmed.state,
            ReaderEventV2.SourceDeleted("src-tech"),
        )
        assertFalse(deleted.state.deleting)
        assertNull(deleted.state.pendingDeleteId)
        assertNull(deleted.state.selectedSourceId)
        assertTrue(deleted.state.sources.none { it.id == "src-tech" })
        assertTrue(deleted.state.articles.none { it.sourceId == "src-tech" })
        assertTrue(deleted.state.bannerMessage!!.contains("已删除"))
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 0, append = false)),
            deleted.effects,
        )
    }

    @Test
    fun deleteFailureClosesTheConfirmAndKeepsTheSource() {
        val requested = ReaderReducerV2.reduce(
            ready(),
            ReaderEventV2.RequestDeleteSource("src-tech"),
        ).state.let { ReaderReducerV2.reduce(it, ReaderEventV2.ConfirmDeleteSource).state }

        val failed = ReaderReducerV2.reduce(
            requested,
            ReaderEventV2.SourceDeleteFailed("src-tech", "数据库忙"),
        )

        assertNull(failed.state.pendingDeleteId)
        assertFalse(failed.state.deleting)
        assertTrue(failed.state.sources.any { it.id == "src-tech" })
        assertEquals("删除订阅源失败：数据库忙", failed.state.bannerMessage)
    }

    @Test
    fun exportRunsThroughTheSheetAndKeepsTheGeneratedPayload() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowExport)
        assertEquals(false, opened.state.transfer?.isImport)
        assertEquals(ReaderTransferFormatV2.Opml, opened.state.transfer?.format)

        val submitted = ReaderReducerV2.reduce(opened.state, ReaderEventV2.TransferSubmit)
        assertTrue(submitted.state.transferBusy)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.Export(ReaderTransferFormatV2.Opml)),
            submitted.effects,
        )

        val settled = ReaderReducerV2.reduce(
            submitted.state,
            ReaderEventV2.ExportSettled("<opml/>"),
        )
        assertFalse(settled.state.transferBusy)
        assertEquals("<opml/>", settled.state.transfer?.payload)
        assertTrue(settled.state.transferMessage!!.contains("OPML"))

        val copied = ReaderReducerV2.reduce(settled.state, ReaderEventV2.TransferCopy)
        assertEquals(listOf<ReaderEffectV2>(ReaderEffectV2.CopyText("<opml/>")), copied.effects)
        assertEquals(
            "已复制到剪贴板",
            ReaderReducerV2.reduce(copied.state, ReaderEventV2.TransferCopied)
                .state.transferMessage,
        )
    }

    @Test
    fun changingTheTransferFormatDropsTheGeneratedPayload() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowExport).state
        val settled = ReaderReducerV2.reduce(
            opened,
            ReaderEventV2.ExportSettled("<opml/>"),
        ).state
        val changed = ReaderReducerV2.reduce(
            settled,
            ReaderEventV2.TransferFormatChanged(ReaderTransferFormatV2.Json),
        ).state

        assertEquals(ReaderTransferFormatV2.Json, changed.transfer?.format)
        assertEquals("", changed.transfer?.payload)
        assertNull(changed.transferMessage)
    }

    @Test
    fun aBusyTransferCannotBeDismissed() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowExport).state
        val busy = ReaderReducerV2.reduce(opened, ReaderEventV2.TransferSubmit).state

        val dismissed = ReaderReducerV2.reduce(busy, ReaderEventV2.TransferDismiss)
        assertNotNull(dismissed.state.transfer)
    }

    @Test
    fun importRequiresPayloadAndReportsTheSummary() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowImport).state
        val empty = ReaderReducerV2.reduce(opened, ReaderEventV2.TransferSubmit)
        assertEquals("请粘贴订阅文件内容", empty.state.transferError)
        assertTrue(empty.effects.isEmpty())

        val pasted = ReaderReducerV2.reduce(
            empty.state,
            ReaderEventV2.TransferPayloadChanged("<opml/>"),
        ).state
        val submitted = ReaderReducerV2.reduce(pasted, ReaderEventV2.TransferSubmit)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.Import("<opml/>", ReaderTransferFormatV2.Opml)),
            submitted.effects,
        )

        val settled = ReaderReducerV2.reduce(
            submitted.state,
            ReaderEventV2.ImportSettled(ReaderImportSummaryV2(added = 2, updated = 1, skipped = 3)),
        )
        assertEquals("导入完成：新增 2，更新 1，跳过 3", settled.state.transferMessage)
        assertEquals(
            listOf(
                ReaderEffectV2.ReloadSources,
                ReaderEffectV2.LoadArticles(offset = 0, append = false),
            ),
            settled.effects,
        )
    }

    @Test
    fun importFailureStaysInsideTheSheet() {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowImport).state
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.TransferPayloadChanged("not xml")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.TransferSubmit).state }

        val failed = ReaderReducerV2.reduce(
            opened,
            ReaderEventV2.TransferFailed("No subscriptions found"),
        )
        assertFalse(failed.state.transferBusy)
        assertEquals("No subscriptions found", failed.state.transferError)
    }

    @Test
    fun loadMoreRequestsTheNextOffsetAndAppendsWithoutDuplicates() {
        val loaded = ReaderReducerV2.reduce(ready(), ReaderEventV2.LoadMore)
        assertTrue(loaded.state.loadingMore)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 6, append = true)),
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
            ReaderEventV2.ArticlesLoaded(
                articles = listOf(readerTestArticles.first(), next),
                offset = 6,
                hasMore = false,
                append = true,
            ),
        )
        assertEquals(7, appended.state.articles.size)
        assertEquals(7, appended.state.articles.map { it.id }.distinct().size)
        assertEquals(8, appended.state.nextOffset)
        assertFalse(appended.state.hasMore)
        assertFalse(appended.state.loadingMore)
        assertTrue(appended.effects.isEmpty())
    }

    @Test
    fun theLoadedWindowIsBounded() {
        val full = ready().copy(
            articles = List(ReaderMaxRecentArticlesV2) { index ->
                readerArticle(
                    id = "f$index",
                    sourceId = "src-tech",
                    sourceName = "技术与生活",
                    title = "文章 $index",
                )
            },
            hasMore = true,
        )
        val reduction = ReaderReducerV2.reduce(full, ReaderEventV2.LoadMore)

        assertEquals(full, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun appendFailureKeepsTheListAndFlagsABanner() {
        val loaded = ReaderReducerV2.reduce(ready(), ReaderEventV2.LoadMore).state
        val failed = ReaderReducerV2.reduce(
            loaded,
            ReaderEventV2.ArticlesFailed("更多文章读取失败", append = true),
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
            ReaderEventV2.ArticlesFailed("离线", append = false),
        )

        assertEquals(ReaderPhaseV2.Error, failed.state.phase)
        assertEquals("离线", failed.state.errorMessage)
        assertFalse(failed.state.isInitialLoading)
    }

    @Test
    fun retryReloadsArticlesAndOnlyRestartsSourcesWhenTheyFailed() {
        val failed = ReaderReducerV2.reduce(
            sourcesLoaded(),
            ReaderEventV2.ArticlesFailed("离线", append = false),
        ).state
        val retried = ReaderReducerV2.reduce(failed, ReaderEventV2.Retry)

        assertEquals(ReaderPhaseV2.Loading, retried.state.phase)
        assertEquals(
            listOf<ReaderEffectV2>(ReaderEffectV2.LoadArticles(offset = 0, append = false)),
            retried.effects,
        )

        val sourceFailure = failed.copy(sourcesError = "列表失败")
        val retriedBoth = ReaderReducerV2.reduce(sourceFailure, ReaderEventV2.Retry)
        assertEquals(
            listOf(
                ReaderEffectV2.ReloadSources,
                ReaderEffectV2.LoadArticles(offset = 0, append = false),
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
    @Test
    fun addingAJsonSourcePassesTheSelectorRowsAsAMap() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.AddSelectorRow).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorKeyChanged(0, "itemsPath")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorValueChanged(0, "$.data.items")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.AddSelectorRow).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorKeyChanged(1, "titlePath")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorValueChanged(1, "$.title")).state }

        assertEquals(
            mapOf("itemsPath" to "$.data.items", "titlePath" to "$.title"),
            state.sourceDialog!!.selectorConfig,
        )
        assertTrue(state.sourceDialog!!.supportsSubmit)

        val saved = ReaderReducerV2.reduce(state, ReaderEventV2.SaveSource)

        assertEquals(
            listOf(
                ReaderEffectV2.SaveSource(
                    ReaderSourceDraftV2(
                        name = "JSON 源",
                        url = "https://json.example/feed",
                        type = ReaderFeedTypeV2.Json,
                        selectorConfig = mapOf(
                            "itemsPath" to "$.data.items",
                            "titlePath" to "$.title",
                        ),
                    ),
                ),
            ),
            saved.effects,
        )
        assertTrue(saved.state.sourceDialog!!.saving)
    }

    @Test
    fun addingAnHtmlSourceAcceptsCssSelectorRows() {
        val state = jsonDialogFilled("HTML 源", "https://html.example/list")
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogTypeChanged(ReaderFeedTypeV2.Html)).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.AddSelectorRow).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorKeyChanged(0, "item")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorValueChanged(0, "article.card")).state }

        val saved = ReaderReducerV2.reduce(state, ReaderEventV2.SaveSource)

        val draft = (saved.effects.single() as ReaderEffectV2.SaveSource).draft
        assertEquals(ReaderFeedTypeV2.Html, draft.type)
        assertEquals(mapOf("item" to "article.card"), draft.selectorConfig)
    }

    @Test
    fun anIncompleteSelectorRowIsRejectedWithoutAnEffect() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.AddSelectorRow).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorKeyChanged(0, "itemsPath")).state }

        val rejected = ReaderReducerV2.reduce(state, ReaderEventV2.SaveSource)

        assertEquals(
            "第 1 行选择器需要同时填写键和值",
            rejected.state.sourceDialog!!.error,
        )
        assertTrue(rejected.effects.isEmpty())
        assertFalse(rejected.state.sourceDialog!!.saving)
    }

    @Test
    fun duplicateSelectorKeysAreRejected() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let {
                it.withSelectorRows(
                    ReaderSelectorRowV2("item", ".a"),
                    ReaderSelectorRowV2("item", ".b"),
                )
            }

        val rejected = ReaderReducerV2.reduce(state, ReaderEventV2.SaveSource)

        assertEquals("选择器键重复：item", rejected.state.sourceDialog!!.error)
        assertTrue(rejected.effects.isEmpty())
    }

    @Test
    fun removingASelectorRowDropsOnlyThatPair() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let {
                it.withSelectorRows(
                    ReaderSelectorRowV2("item", ".a"),
                    ReaderSelectorRowV2("title", "h2"),
                )
            }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.RemoveSelectorRow(0)).state }

        assertEquals(listOf("title" to "h2"), state.sourceDialog!!.selectorConfig.toList())
        // Out-of-range removal is a no-op instead of a crash.
        val untouched = ReaderReducerV2.reduce(state, ReaderEventV2.RemoveSelectorRow(9)).state
        assertEquals(state, untouched)
    }

    @Test
    fun switchingToRssDropsTheSelectorRequirementButKeepsTypedRows() {
        val state = jsonDialogFilled("RSS 源", "https://rss.example/feed")
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.AddSelectorRow).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogSelectorKeyChanged(0, "item")).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogTypeChanged(ReaderFeedTypeV2.Rss)).state }

        assertTrue(state.sourceDialog!!.supportsSubmit)
        assertNull(state.sourceDialog!!.selectorError())

        val saved = ReaderReducerV2.reduce(state, ReaderEventV2.SaveSource)
        assertTrue(saved.effects.single() is ReaderEffectV2.SaveSource)
    }

    @Test
    fun editingAJsonSourcePrefillsRowsAndSubmitsTheEditedMap() {
        val jsonSource = readerSource(
            id = "src-json",
            name = "JSON 源",
            type = ReaderFeedTypeV2.Json,
            selectorConfig = mapOf("item" to ".item", "title" to "h2"),
        )
        val opened = ReaderReducerV2.reduce(
            ReaderReducerV2.reduce(
                ready(),
                ReaderEventV2.SourcesLoaded(readerTestSources + jsonSource),
            ).state,
            ReaderEventV2.ShowEditSource("src-json"),
        ).state

        assertEquals(
            listOf("item" to ".item", "title" to "h2"),
            opened.sourceDialog!!.selectors.map { it.key to it.value },
        )
        // Editing without touching the rows round-trips the exact map.
        assertEquals(
            mapOf("item" to ".item", "title" to "h2"),
            opened.sourceDialog!!.selectorConfig,
        )

        val edited = ReaderReducerV2.reduce(
            opened,
            ReaderEventV2.DialogSelectorValueChanged(0, ".card"),
        ).state
        val saved = ReaderReducerV2.reduce(edited, ReaderEventV2.SaveSource)

        val draft = (saved.effects.single() as ReaderEffectV2.SaveSource).draft
        assertEquals("src-json", draft.sourceId)
        assertEquals(mapOf("item" to ".card", "title" to "h2"), draft.selectorConfig)
        assertEquals(ReaderFeedTypeV2.Json, draft.type)
    }

    private fun jsonDialogFilled(name: String, url: String): ReaderStateV2 {
        val opened = ReaderReducerV2.reduce(ready(), ReaderEventV2.ShowAddSource).state
        return opened
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogNameChanged(name)).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogUrlChanged(url)).state }
            .let { ReaderReducerV2.reduce(it, ReaderEventV2.DialogTypeChanged(ReaderFeedTypeV2.Json)).state }
    }

    private fun ReaderStateV2.withSelectorRows(vararg rows: ReaderSelectorRowV2): ReaderStateV2 =
        copy(sourceDialog = sourceDialog!!.copy(selectors = rows.toList()))

}
