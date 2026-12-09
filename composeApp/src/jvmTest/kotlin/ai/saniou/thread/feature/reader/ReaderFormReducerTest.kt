package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure reducer coverage for the source sheets and subscription transfer:
 * add/edit validation, selector rows, delete confirmation and OPML/JSON flow.
 */
class ReaderFormReducerTest {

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
    fun addSourceValidatesNameUrlAndTypeBeforeAnyWrite() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowAddSource)
        assertNotNull(opened.state.sourceDialog)

        val blank = ReaderReducer.reduce(opened.state, ReaderEvent.SaveSource)
        assertEquals("请填写订阅源名称", blank.state.sourceDialog?.error)
        assertTrue(blank.effects.isEmpty())

        val named = blank.state
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogNameChanged("新订阅")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogUrlChanged("ftp://bad")).state }
        val badUrl = ReaderReducer.reduce(named, ReaderEvent.SaveSource)
        assertEquals("订阅地址需以 http:// 或 https:// 开头", badUrl.state.sourceDialog?.error)
        assertTrue(badUrl.effects.isEmpty())

        val json = badUrl.state
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogUrlChanged("https://new.example/feed")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogTypeChanged(ReaderFeedType.Json)).state }
        assertFalse(json.sourceDialog!!.supportsSubmit)
        val blockedType = ReaderReducer.reduce(json, ReaderEvent.SaveSource)
        assertTrue(blockedType.state.sourceDialog!!.error!!.contains("选择器配置"))
        assertTrue(blockedType.effects.isEmpty())
    }

    @Test
    fun addSourceSubmitsATrimmedRssDraft() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowAddSource).state
        val filled = opened
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogNameChanged("  新订阅  ")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogUrlChanged("  https://new.example/feed.xml  ")).state }
        val submitted = ReaderReducer.reduce(filled, ReaderEvent.SaveSource)

        assertTrue(submitted.state.sourceDialog!!.saving)
        assertEquals(
            listOf(
                ReaderEffect.SaveSource(
                    ReaderSourceDraft(
                        name = "新订阅",
                        url = "https://new.example/feed.xml",
                        type = ReaderFeedType.Rss,
                    ),
                ),
            ),
            submitted.effects,
        )
    }

    @Test
    fun addingASourceClosesTheSheetAndReloads() {
        val created = readerSource("src-new", "新订阅")
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowAddSource).state
        val saved = ReaderReducer.reduce(
            opened,
            ReaderEvent.SourceSaved(source = created, created = true),
        )

        assertNull(saved.state.sourceDialog)
        assertTrue(saved.state.sources.any { it.id == "src-new" })
        assertTrue(saved.state.bannerMessage!!.contains("已添加"))
        assertTrue("src-new" in saved.state.refreshingSourceIds)
        assertEquals(
            listOf(
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
                ReaderEffect.RefreshSource("src-new"),
            ),
            saved.effects,
        )
    }

    @Test
    fun saveFailureStaysInTheSheetWithTheError() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowAddSource).state
            .let { ReaderReducer.reduce(it, ReaderEvent.SaveSource).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogNameChanged("新订阅")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogUrlChanged("https://new.example/feed")).state }

        val failed = ReaderReducer.reduce(
            opened,
            ReaderEvent.SourceSaveFailed("地址不可达"),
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
            type = ReaderFeedType.Json,
            selectorConfig = mapOf("item" to ".item"),
        )
        val state = ReaderReducer.reduce(
            ready().let {
                ReaderReducer.reduce(
                    it,
                    ReaderEvent.SourcesLoaded(readerTestSources + jsonSource),
                ).state
            },
            ReaderEvent.ShowEditSource("src-json"),
        )
        val dialog = state.state.sourceDialog!!
        assertTrue(dialog.isEdit)
        assertEquals("src-json", dialog.sourceId)
        assertEquals(mapOf("item" to ".item"), dialog.selectorConfig)
        assertTrue(dialog.supportsSubmit)

        val saved = ReaderReducer.reduce(state.state, ReaderEvent.SaveSource)
        assertEquals(
            listOf(
                ReaderEffect.SaveSource(
                    ReaderSourceDraft(
                        sourceId = "src-json",
                        name = "JSON 源",
                        url = jsonSource.url,
                        type = ReaderFeedType.Json,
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
        val selected = ReaderReducer.reduce(ready(), ReaderEvent.SelectSource("src-tech")).state
        val requested = ReaderReducer.reduce(
            selected,
            ReaderEvent.RequestDeleteSource("src-tech"),
        )
        assertEquals("src-tech", requested.state.pendingDeleteId)
        assertNotNull(requested.state.pendingDeleteSource)

        val confirmed = ReaderReducer.reduce(requested.state, ReaderEvent.ConfirmDeleteSource)
        assertTrue(confirmed.state.deleting)
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.DeleteSource("src-tech")),
            confirmed.effects,
        )
        // Scrim/Esc dismissal cannot abandon an in-flight delete.
        assertEquals(
            "src-tech",
            ReaderReducer.reduce(confirmed.state, ReaderEvent.CancelDeleteSource)
                .state.pendingDeleteId,
        )

        val deleted = ReaderReducer.reduce(
            confirmed.state,
            ReaderEvent.SourceDeleted("src-tech"),
        )
        assertFalse(deleted.state.deleting)
        assertNull(deleted.state.pendingDeleteId)
        assertNull(deleted.state.selectedSourceId)
        assertTrue(deleted.state.sources.none { it.id == "src-tech" })
        assertTrue(deleted.state.articles.none { it.sourceId == "src-tech" })
        assertTrue(deleted.state.bannerMessage!!.contains("已删除"))
        assertEquals(
            listOf(
                ReaderEffect.ReloadSources,
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
            ),
            deleted.effects,
        )
    }

    @Test
    fun deleteFailureClosesTheConfirmAndKeepsTheSource() {
        val requested = ReaderReducer.reduce(
            ready(),
            ReaderEvent.RequestDeleteSource("src-tech"),
        ).state.let { ReaderReducer.reduce(it, ReaderEvent.ConfirmDeleteSource).state }

        val failed = ReaderReducer.reduce(
            requested,
            ReaderEvent.SourceDeleteFailed("src-tech", "数据库忙"),
        )

        assertNull(failed.state.pendingDeleteId)
        assertFalse(failed.state.deleting)
        assertTrue(failed.state.sources.any { it.id == "src-tech" })
        assertEquals("删除订阅源失败：数据库忙", failed.state.bannerMessage)
    }

    @Test
    fun exportRunsThroughTheSheetAndKeepsTheGeneratedPayload() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowExport)
        assertEquals(false, opened.state.transfer?.isImport)
        assertEquals(ReaderTransferFormat.Opml, opened.state.transfer?.format)

        val submitted = ReaderReducer.reduce(opened.state, ReaderEvent.TransferSubmit)
        assertTrue(submitted.state.transferBusy)
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.Export(ReaderTransferFormat.Opml)),
            submitted.effects,
        )

        val settled = ReaderReducer.reduce(
            submitted.state,
            ReaderEvent.ExportSettled("<opml/>"),
        )
        assertFalse(settled.state.transferBusy)
        assertEquals("<opml/>", settled.state.transfer?.payload)
        assertTrue(settled.state.transferMessage!!.contains("OPML"))

        val copied = ReaderReducer.reduce(settled.state, ReaderEvent.TransferCopy)
        assertEquals(listOf<ReaderEffect>(ReaderEffect.CopyText("<opml/>")), copied.effects)
        assertEquals(
            "已复制到剪贴板",
            ReaderReducer.reduce(copied.state, ReaderEvent.TransferCopied)
                .state.transferMessage,
        )
    }

    @Test
    fun changingTheTransferFormatDropsTheGeneratedPayload() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowExport).state
        val settled = ReaderReducer.reduce(
            opened,
            ReaderEvent.ExportSettled("<opml/>"),
        ).state
        val changed = ReaderReducer.reduce(
            settled,
            ReaderEvent.TransferFormatChanged(ReaderTransferFormat.Json),
        ).state

        assertEquals(ReaderTransferFormat.Json, changed.transfer?.format)
        assertEquals("", changed.transfer?.payload)
        assertNull(changed.transferMessage)
    }

    @Test
    fun aBusyTransferCannotBeDismissed() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowExport).state
        val busy = ReaderReducer.reduce(opened, ReaderEvent.TransferSubmit).state

        val dismissed = ReaderReducer.reduce(busy, ReaderEvent.TransferDismiss)
        assertNotNull(dismissed.state.transfer)
    }

    @Test
    fun importRequiresPayloadAndReportsTheSummary() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowImport).state
        val empty = ReaderReducer.reduce(opened, ReaderEvent.TransferSubmit)
        assertEquals("请粘贴订阅文件内容", empty.state.transferError)
        assertTrue(empty.effects.isEmpty())

        val pasted = ReaderReducer.reduce(
            empty.state,
            ReaderEvent.TransferPayloadChanged("<opml/>"),
        ).state
        val submitted = ReaderReducer.reduce(pasted, ReaderEvent.TransferSubmit)
        assertEquals(
            listOf<ReaderEffect>(ReaderEffect.Import("<opml/>", ReaderTransferFormat.Opml)),
            submitted.effects,
        )

        val settled = ReaderReducer.reduce(
            submitted.state,
            ReaderEvent.ImportSettled(ReaderImportSummary(added = 2, updated = 1, skipped = 3)),
        )
        assertEquals("导入完成：新增 2，更新 1，跳过 3", settled.state.transferMessage)
        assertEquals(
            listOf(
                ReaderEffect.ReloadSources,
                ReaderEffect.LoadPage(defaultQuery, PageAnchor.Start, append = false),
            ),
            settled.effects,
        )
    }

    @Test
    fun importFailureStaysInsideTheSheet() {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowImport).state
            .let { ReaderReducer.reduce(it, ReaderEvent.TransferPayloadChanged("not xml")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.TransferSubmit).state }

        val failed = ReaderReducer.reduce(
            opened,
            ReaderEvent.TransferFailed("No subscriptions found"),
        )
        assertFalse(failed.state.transferBusy)
        assertEquals("No subscriptions found", failed.state.transferError)
    }

    @Test
    fun addingAJsonSourcePassesTheSelectorRowsAsAMap() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let { ReaderReducer.reduce(it, ReaderEvent.AddSelectorRow).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorKeyChanged(0, "itemsPath")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorValueChanged(0, "$.data.items")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.AddSelectorRow).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorKeyChanged(1, "titlePath")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorValueChanged(1, "$.title")).state }

        assertEquals(
            mapOf("itemsPath" to "$.data.items", "titlePath" to "$.title"),
            state.sourceDialog!!.selectorConfig,
        )
        assertTrue(state.sourceDialog!!.supportsSubmit)

        val saved = ReaderReducer.reduce(state, ReaderEvent.SaveSource)

        assertEquals(
            listOf(
                ReaderEffect.SaveSource(
                    ReaderSourceDraft(
                        name = "JSON 源",
                        url = "https://json.example/feed",
                        type = ReaderFeedType.Json,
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
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogTypeChanged(ReaderFeedType.Html)).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.AddSelectorRow).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorKeyChanged(0, "item")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorValueChanged(0, "article.card")).state }

        val saved = ReaderReducer.reduce(state, ReaderEvent.SaveSource)

        val draft = (saved.effects.single() as ReaderEffect.SaveSource).draft
        assertEquals(ReaderFeedType.Html, draft.type)
        assertEquals(mapOf("item" to "article.card"), draft.selectorConfig)
    }

    @Test
    fun anIncompleteSelectorRowIsRejectedWithoutAnEffect() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let { ReaderReducer.reduce(it, ReaderEvent.AddSelectorRow).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorKeyChanged(0, "itemsPath")).state }

        val rejected = ReaderReducer.reduce(state, ReaderEvent.SaveSource)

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
                    ReaderSelectorRow("item", ".a"),
                    ReaderSelectorRow("item", ".b"),
                )
            }

        val rejected = ReaderReducer.reduce(state, ReaderEvent.SaveSource)

        assertEquals("选择器键重复：item", rejected.state.sourceDialog!!.error)
        assertTrue(rejected.effects.isEmpty())
    }

    @Test
    fun removingASelectorRowDropsOnlyThatPair() {
        val state = jsonDialogFilled("JSON 源", "https://json.example/feed")
            .let {
                it.withSelectorRows(
                    ReaderSelectorRow("item", ".a"),
                    ReaderSelectorRow("title", "h2"),
                )
            }
            .let { ReaderReducer.reduce(it, ReaderEvent.RemoveSelectorRow(0)).state }

        assertEquals(listOf("title" to "h2"), state.sourceDialog!!.selectorConfig.toList())
        // Out-of-range removal is a no-op instead of a crash.
        val untouched = ReaderReducer.reduce(state, ReaderEvent.RemoveSelectorRow(9)).state
        assertEquals(state, untouched)
    }

    @Test
    fun switchingToRssDropsTheSelectorRequirementButKeepsTypedRows() {
        val state = jsonDialogFilled("RSS 源", "https://rss.example/feed")
            .let { ReaderReducer.reduce(it, ReaderEvent.AddSelectorRow).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogSelectorKeyChanged(0, "item")).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogTypeChanged(ReaderFeedType.Rss)).state }

        assertTrue(state.sourceDialog!!.supportsSubmit)
        assertNull(state.sourceDialog!!.selectorError())

        val saved = ReaderReducer.reduce(state, ReaderEvent.SaveSource)
        assertTrue(saved.effects.single() is ReaderEffect.SaveSource)
    }

    @Test
    fun editingAJsonSourcePrefillsRowsAndSubmitsTheEditedMap() {
        val jsonSource = readerSource(
            id = "src-json",
            name = "JSON 源",
            type = ReaderFeedType.Json,
            selectorConfig = mapOf("item" to ".item", "title" to "h2"),
        )
        val opened = ReaderReducer.reduce(
            ReaderReducer.reduce(
                ready(),
                ReaderEvent.SourcesLoaded(readerTestSources + jsonSource),
            ).state,
            ReaderEvent.ShowEditSource("src-json"),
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

        val edited = ReaderReducer.reduce(
            opened,
            ReaderEvent.DialogSelectorValueChanged(0, ".card"),
        ).state
        val saved = ReaderReducer.reduce(edited, ReaderEvent.SaveSource)

        val draft = (saved.effects.single() as ReaderEffect.SaveSource).draft
        assertEquals("src-json", draft.sourceId)
        assertEquals(mapOf("item" to ".card", "title" to "h2"), draft.selectorConfig)
        assertEquals(ReaderFeedType.Json, draft.type)
    }

    private fun jsonDialogFilled(name: String, url: String): ReaderState {
        val opened = ReaderReducer.reduce(ready(), ReaderEvent.ShowAddSource).state
        return opened
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogNameChanged(name)).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogUrlChanged(url)).state }
            .let { ReaderReducer.reduce(it, ReaderEvent.DialogTypeChanged(ReaderFeedType.Json)).state }
    }

    private fun ReaderState.withSelectorRows(vararg rows: ReaderSelectorRow): ReaderState =
        copy(sourceDialog = sourceDialog!!.copy(selectors = rows.toList()))
}
