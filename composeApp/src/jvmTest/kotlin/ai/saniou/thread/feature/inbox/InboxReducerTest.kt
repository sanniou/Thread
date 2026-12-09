package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.feature.inboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InboxReducerTest {

    private val counts = InboxFilterCounts(all = 4, unread = 3, mentions = 1, system = 2)

    private val loaded = InboxState(
        items = listOf(
            inboxItem(
                id = "m1",
                kind = InboxKind.MENTION,
                title = "提到你",
                timeLabel = "5 分钟前",
                reference = ContentReference(ContentReferenceKind.TOPIC, "1", sourceId = "nmb"),
            ),
            inboxItem(id = "r1", kind = InboxKind.REPLY, title = "回复", timeLabel = "1 小时前", read = true),
            inboxItem(id = "s1", kind = InboxKind.SYSTEM, title = "系统", timeLabel = "昨天", sourceId = "system"),
            inboxItem(id = "a1", kind = InboxKind.ANNOUNCEMENT, title = "公告", timeLabel = "2 天前"),
        ),
        phase = InboxLoadPhase.Ready,
        counts = counts,
        totalCount = 4,
        nextToken = null,
        hasMore = false,
    )

    @Test
    fun filterChipsReloadFromTheRepositoryInsteadOfHidingRows() {
        val unread = InboxReducer.reduce(loaded, InboxEvent.SelectFilter(InboxFilterKind.Unread))

        assertEquals(InboxFilterKind.Unread, unread.state.filter)
        assertTrue(unread.state.items.isEmpty())
        assertEquals(InboxLoadPhase.Loading, unread.state.phase)
        val effect = unread.effects.single() as InboxEffect.Load
        assertEquals(InboxFilterKind.Unread, effect.filter)
        assertEquals(PageAnchor.Start, effect.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun chipCountsAreTheReportedDatabaseCounts() {
        assertEquals(4, loaded.count(InboxFilterKind.All))
        assertEquals(3, loaded.count(InboxFilterKind.Unread))
        assertEquals(1, loaded.count(InboxFilterKind.Mentions))
        assertEquals(2, loaded.count(InboxFilterKind.System))
        assertEquals(3, loaded.unreadCount)
    }

    @Test
    fun clickingUnreadMarksReadAndOpensTheDetail() {
        val reduction = InboxReducer.reduce(loaded, InboxEvent.ItemClicked("m1"))

        assertTrue(reduction.state.item("m1")!!.read)
        assertEquals("m1", reduction.state.detailId)
        assertEquals(2, reduction.state.counts.unread)
        val effect = reduction.effects.single() as InboxEffect.PersistRead
        assertEquals("m1", effect.id)
        assertEquals("nmb", effect.sourceId)
    }

    @Test
    fun clickingReadRowOnlyOpensTheDetail() {
        val reduction = InboxReducer.reduce(loaded, InboxEvent.ItemClicked("r1"))

        assertEquals("r1", reduction.state.detailId)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun markReadRollsBackWhenTheRepositoryWriteFails() {
        val marked = InboxReducer.reduce(loaded, InboxEvent.MarkRead("r1"))
        assertTrue(marked.effects.isEmpty())

        val unread = loaded.copy(items = loaded.items.map { it.copy(read = false) })
        val optimistic = InboxReducer.reduce(unread, InboxEvent.MarkRead("r1"))
        assertTrue(optimistic.state.item("r1")!!.read)
        assertEquals(2, optimistic.state.counts.unread)
        assertEquals("r1", (optimistic.effects.single() as InboxEffect.PersistRead).id)

        val rolledBack = InboxReducer.reduce(
            optimistic.state,
            InboxEvent.MarkReadFailed("r1", "写入失败"),
        )
        assertFalse(rolledBack.state.item("r1")!!.read)
        assertEquals(3, rolledBack.state.counts.unread)
        assertTrue(rolledBack.effects.single() is InboxEffect.Notify)
    }

    @Test
    fun markAllReadRollsBackTheCapturedReadFlagsAndCounts() {
        val reduction = InboxReducer.reduce(loaded, InboxEvent.MarkAllRead)

        assertTrue(reduction.state.items.all { it.read })
        assertEquals(0, reduction.state.counts.unread)
        assertEquals(loaded.items.associate { it.id to it.read }, reduction.state.readBackup)
        assertEquals(
            InboxFilterKind.All,
            (reduction.effects.single() as InboxEffect.PersistAllRead).filter,
        )

        val failed = InboxReducer.reduce(
            reduction.state,
            InboxEvent.MarkAllReadFailed("离线"),
        )
        assertEquals(loaded.items.map { it.read }, failed.state.items.map { it.read })
        assertNull(failed.state.readBackup)
        assertTrue(failed.effects.any { it is InboxEffect.LoadCounts })
    }

    @Test
    fun markAllReadUsesTheDatabaseUnreadCountEvenWhenLoadedRowsAreRead() {
        val allLoadedRead = loaded.copy(
            items = loaded.items.map { it.copy(read = true) },
            counts = InboxFilterCounts(all = 9, unread = 4, mentions = 1, system = 2),
        )

        val reduction = InboxReducer.reduce(allLoadedRead, InboxEvent.MarkAllRead)

        assertEquals(0, reduction.state.counts.unread)
        assertEquals(
            InboxFilterKind.All,
            (reduction.effects.single() as InboxEffect.PersistAllRead).filter,
        )
    }

    @Test
    fun deleteThenUndoRestoresTheRowCountsAndRecreatesItInTheRepository() {
        val deleted = InboxReducer.reduce(loaded, InboxEvent.Delete("r1"))

        assertEquals(listOf("m1", "s1", "a1"), deleted.state.items.map { it.id })
        assertEquals(1, deleted.state.deleted?.index)
        assertEquals(3, deleted.state.totalCount)
        assertEquals(3, deleted.state.counts.all)
        assertEquals("r1", (deleted.effects.single() as InboxEffect.DeleteRow).item.id)

        val undone = InboxReducer.reduce(deleted.state, InboxEvent.UndoDelete)

        assertEquals(listOf("m1", "r1", "s1", "a1"), undone.state.items.map { it.id })
        assertNull(undone.state.deleted)
        assertEquals(4, undone.state.totalCount)
        assertEquals(4, undone.state.counts.all)
        val restore = undone.effects.filterIsInstance<InboxEffect.RestoreRow>().single()
        assertEquals("r1", restore.event.id)
        assertTrue(undone.effects.any { it is InboxEffect.Notify })
    }

    @Test
    fun failedDeleteRestoresTheRowWithoutAnUndoBar() {
        val deleted = InboxReducer.reduce(loaded, InboxEvent.Delete("m1"))
        val failed = InboxReducer.reduce(
            deleted.state,
            InboxEvent.DeleteFailed("m1", "数据库错误"),
        )

        assertEquals(listOf("m1", "r1", "s1", "a1"), failed.state.items.map { it.id })
        assertEquals(4, failed.state.counts.all)
        assertNull(failed.state.deleted)
    }

    @Test
    fun pagedLoadMergesByStableKeyAndTracksTheWindow() {
        val empty = InboxState()
        val firstToken = PageToken("inbox-page-2")
        val first = InboxReducer.reduce(
            empty,
            InboxEvent.Loaded(
                items = listOf(
                    inboxItem("m1", InboxKind.MENTION, "提到你", "刚刚"),
                    inboxItem("r1", InboxKind.REPLY, "回复", "1 小时前"),
                ),
                totalCount = 4,
                counts = InboxFilterCounts(all = 4, unread = 3, mentions = 1),
                nextToken = firstToken,
            ),
        )
        assertEquals(firstToken, first.state.nextToken)
        assertTrue(first.state.hasMore)
        assertEquals(InboxLoadPhase.Ready, first.state.phase)
        assertEquals(4, first.state.totalCount)

        val loadMore = InboxReducer.reduce(first.state, InboxEvent.LoadMore)
        assertEquals(
            PageAnchor.After(firstToken),
            (loadMore.effects.single() as InboxEffect.Load).anchor,
        )

        val second = InboxReducer.reduce(
            loadMore.state,
            InboxEvent.Loaded(
                items = listOf(
                    inboxItem("r1", InboxKind.REPLY, "回复", "1 小时前"),
                    inboxItem("s1", InboxKind.SYSTEM, "系统", "昨天"),
                ),
                totalCount = 4,
                counts = first.state.counts,
                nextToken = null,
                append = true,
            ),
        )

        assertEquals(listOf("m1", "r1", "s1"), second.state.items.map { it.id })
        assertNull(second.state.nextToken)
        assertFalse(second.state.hasMore)
        assertEquals(3, second.state.items.size)

        val full = InboxReducer.reduce(
            second.state,
            InboxEvent.Loaded(
                items = listOf(inboxItem("a1", InboxKind.ANNOUNCEMENT, "公告", "2 天前")),
                totalCount = 4,
                counts = second.state.counts,
                nextToken = null,
                append = true,
            ),
        )
        // A page that proves there is no further row ends the walk.
        assertNull(full.state.nextToken)
        assertEquals(4, full.state.items.size)
    }

    @Test
    fun staleTokenRestartsTheFilterInsteadOfReusingIt() {
        val stale = loaded.copy(nextToken = PageToken("old-filter"), hasMore = true)

        val restart = InboxReducer.reduce(
            stale,
            InboxEvent.LoadFailed("stale", append = true, staleToken = true),
        )

        assertNull(restart.state.nextToken)
        assertFalse(restart.state.hasMore)
        assertTrue(restart.state.items.isEmpty())
        val effect = restart.effects.single() as InboxEffect.Load
        assertEquals(PageAnchor.Start, effect.anchor)
        assertEquals(InboxFilterKind.All, effect.filter)
        assertFalse(effect.append)
    }

    @Test
    fun appendFailureKeepsRowsAndRetryReadsTheSameToken() {
        val token = PageToken("inbox-page-2")
        val first = InboxReducer.reduce(
            InboxState(),
            InboxEvent.Loaded(
                items = listOf(inboxItem("m1", InboxKind.MENTION, "提到你", "刚刚")),
                totalCount = 9,
                counts = counts,
                nextToken = token,
            ),
        )
        val failed = InboxReducer.reduce(
            first.state,
            InboxEvent.LoadFailed("timeout", append = true),
        )
        assertEquals(1, failed.state.items.size)
        assertEquals("timeout", failed.state.appendError)
        assertNull(failed.state.errorMessage)

        assertFalse(failed.state.loadingMore)
        val retried = InboxReducer.reduce(failed.state, InboxEvent.Retry)
        val effect = retried.effects.single() as InboxEffect.Load
        assertEquals(PageAnchor.After(token), effect.anchor)
        assertTrue(effect.append)
        assertNull(retried.state.appendError)
        assertTrue(retried.state.loadingMore)

        // A second LoadMore while the first is in flight is ignored.
        assertTrue(
            InboxReducer.reduce(retried.state, InboxEvent.LoadMore).effects.isEmpty(),
        )

        val landed = InboxReducer.reduce(
            retried.state,
            InboxEvent.Loaded(
                items = listOf(inboxItem("s1", InboxKind.SYSTEM, "系统", "昨天")),
                totalCount = 9,
                counts = counts,
                nextToken = null,
                append = true,
            ),
        )
        assertFalse(landed.state.loadingMore)
    }

    @Test
    fun detailOffersOpenOnlyForRouteableReferences() {
        val mention = InboxReducer.reduce(loaded, InboxEvent.ItemClicked("m1"))
        val open = InboxReducer.reduce(mention.state, InboxEvent.OpenContent)
        assertEquals("m1", (open.effects.single() as InboxEffect.OpenItem).item.id)

        val system = InboxReducer.reduce(loaded, InboxEvent.ItemClicked("s1"))
        assertFalse(system.state.detailItem!!.canOpenContent)
        assertTrue(InboxReducer.reduce(system.state, InboxEvent.OpenContent).effects.isEmpty())
    }

    @Test
    fun copyLinkUsesTheStoredCanonicalUrlOnly() {
        val withLink = loaded.copy(
            items = listOf(
                inboxItem(
                    id = "m2",
                    kind = InboxKind.REPLY,
                    title = "带链接的回复",
                    timeLabel = "刚刚",
                    reference = ContentReference(
                        kind = ContentReferenceKind.TOPIC,
                        id = "42",
                        sourceId = "nmb",
                        canonicalUrl = "https://nmb.example/t/42",
                    ),
                ),
            ),
            detailId = "m2",
        )
        val copied = InboxReducer.reduce(withLink, InboxEvent.CopyLink)
        assertEquals(
            "https://nmb.example/t/42",
            (copied.effects.first() as InboxEffect.CopyLink).link,
        )

        assertTrue(
            InboxReducer.reduce(loaded.copy(detailId = "s1"), InboxEvent.CopyLink)
                .effects.isEmpty(),
        )
    }

    @Test
    fun muteSheetTogglesOptimisticallyThenReloadsTheFilteredPage() {
        val open = InboxReducer.reduce(loaded, InboxEvent.OpenMutes)
        assertTrue(open.state.muteSheetOpen)
        assertTrue(open.effects.single() is InboxEffect.LoadMutes)

        val withSources = InboxReducer.reduce(
            open.state,
            InboxEvent.MutesLoaded(
                listOf(
                    InboxMuteSource("nmb", "A岛", muted = false),
                    InboxMuteSource("tieba", "贴吧", muted = true),
                ),
            ),
        )
        assertEquals(2, withSources.state.muteSources.size)

        val toggled = InboxReducer.reduce(
            withSources.state,
            InboxEvent.SetSourceMuted("nmb", muted = true),
        )
        assertTrue(toggled.state.muteSource("nmb")!!.muted)
        assertTrue("nmb" in toggled.state.muteSavingSourceIds)
        val persist = toggled.effects.single() as InboxEffect.PersistMute
        assertEquals("nmb", persist.sourceId)
        assertTrue(persist.muted)

        val settled = InboxReducer.reduce(toggled.state, InboxEvent.MuteSettled("nmb", true))
        assertTrue(settled.state.muteSavingSourceIds.isEmpty())
        // Muting is a repository change: the page re-reads the filtered rows.
        assertTrue(settled.effects.single() is InboxEffect.Load)
    }

    @Test
    fun failedMuteRevertsTheToggle() {
        val withSources = loaded.copy(
            muteSheetOpen = true,
            muteSources = listOf(InboxMuteSource("nmb", "A岛", muted = false)),
        )
        val toggled = InboxReducer.reduce(
            withSources,
            InboxEvent.SetSourceMuted("nmb", muted = true),
        )
        val failed = InboxReducer.reduce(
            toggled.state,
            InboxEvent.MuteFailed("nmb", "写入失败"),
        )

        assertFalse(failed.state.muteSource("nmb")!!.muted)
        assertTrue(failed.state.muteSavingSourceIds.isEmpty())
        assertEquals("写入失败", failed.state.muteError)
    }

    @Test
    fun emptyReasonDistinguishesFilteredFromNoContent() {
        assertNull(loaded.emptyReason())
        assertEquals(
            ThreadEmptyReason.NoContent,
            InboxState(phase = InboxLoadPhase.Ready).emptyReason(),
        )
        assertEquals(
            ThreadEmptyReason.FilteredEmpty,
            InboxState(
                items = emptyList(),
                filter = InboxFilterKind.Unread,
                phase = InboxLoadPhase.Ready,
                counts = InboxFilterCounts(all = 3),
            ).emptyReason(),
        )
    }
    @Test
    fun syncNowIsIgnoredWithoutASyncPort() {
        val reduction = InboxReducer.reduce(loaded, InboxEvent.SyncNow)

        assertTrue(reduction.effects.isEmpty())
        assertEquals(loaded, reduction.state)
    }

    @Test
    fun syncNowRunsOneRealPassThroughThePort() {
        val withSync = loaded.copy(sync = InboxSyncStatus())

        val reduction = InboxReducer.reduce(withSync, InboxEvent.SyncNow)

        // The page never flips a local "running" flag; only the port's status does.
        assertFalse(reduction.state.sync!!.running)
        assertEquals(listOf(InboxEffect.RunSync), reduction.effects)
    }

    @Test
    fun syncStatusCopyComesFromTheRealRunState() {
        assertEquals(
            "正在同步…",
            InboxSyncStatus(running = true).statusLabel,
        )
        assertEquals(
            "同步失败：discourse: 401",
            InboxSyncStatus(failureMessage = "discourse: 401", lastSuccessLabel = "刚刚").statusLabel,
        )
        assertEquals(
            "上次同步 3 分钟前",
            InboxSyncStatus(lastSuccessLabel = "3 分钟前").statusLabel,
        )
        assertEquals("尚未同步", InboxSyncStatus().statusLabel)
        assertNull(loaded.syncStatusLabel)
    }

    @Test
    fun finishedSyncThatWroteRowsReloadsTheFirstPageAndCounts() {
        val running = loaded.copy(sync = InboxSyncStatus(running = true))

        val finished = InboxReducer.reduce(
            running,
            InboxEvent.SyncStatusChanged(
                InboxSyncStatus(running = false, lastSuccessLabel = "刚刚", upserted = 3),
            ),
        )

        assertFalse(finished.state.sync!!.running)
        val load = finished.effects.filterIsInstance<InboxEffect.Load>().single()
        assertEquals(PageAnchor.Start, load.anchor)
        assertFalse(load.append)
        assertEquals(listOf<InboxEffect>(InboxEffect.LoadCounts), finished.effects.filter { it is InboxEffect.LoadCounts })
    }

    @Test
    fun finishedSyncWithoutRowsDoesNotReload() {
        val running = loaded.copy(sync = InboxSyncStatus(running = true))

        val finished = InboxReducer.reduce(
            running,
            InboxEvent.SyncStatusChanged(InboxSyncStatus(running = false, upserted = 0)),
        )

        assertTrue(finished.effects.isEmpty())
        assertEquals(loaded.items, finished.state.items)
    }

    @Test
    fun dayHeadersFollowTheRealBucketsAndAppendingKeepsExistingRuns() {
        val state = InboxState(
            items = listOf(
                inboxItem("a", InboxKind.MENTION, "a", "刚刚", dayBucket = InboxDayBucket.Today),
                inboxItem("b", InboxKind.REPLY, "b", "1 小时前", dayBucket = InboxDayBucket.Today),
                inboxItem("c", InboxKind.SYSTEM, "c", "昨天", dayBucket = InboxDayBucket.Yesterday),
                inboxItem("d", InboxKind.ANNOUNCEMENT, "d", "3 天前", dayBucket = InboxDayBucket.Earlier),
                // A high-priority older row can start a new run after an older bucket:
                // the repository order is priority-first, and rows are never moved.
                inboxItem("e", InboxKind.MENTION, "e", "刚刚", dayBucket = InboxDayBucket.Today),
            ),
            phase = InboxLoadPhase.Ready,
        )

        assertEquals(
            listOf(
                InboxDayBucket.Today,
                InboxDayBucket.Yesterday,
                InboxDayBucket.Earlier,
                InboxDayBucket.Today,
            ),
            state.sections.map { it.bucket },
        )
        assertEquals(
            listOf(listOf("a", "b"), listOf("c"), listOf("d"), listOf("e")),
            state.sections.map { section -> section.items.map { it.id } },
        )
        // Header keys are unique even when the same bucket appears twice.
        assertEquals(state.sections.size, state.sections.map { it.key }.distinct().size)

        val appended = state.copy(
            items = state.items + inboxItem(
                "f",
                InboxKind.REPLY,
                "f",
                "刚刚",
                dayBucket = InboxDayBucket.Today,
            ),
        )
        // The appended row continues the last run: no new header, and the earlier
        // headers keep their keys.
        assertEquals(4, appended.sections.size)
        assertEquals(listOf("e", "f"), appended.sections.last().items.map { it.id })
        assertEquals(state.sections.dropLast(1).map { it.key }, appended.sections.dropLast(1).map { it.key })
    }

    @Test
    fun serverReadFailureKeepsTheRowReadAndRetriesOnlyTheServerCall() {
        val marked = InboxReducer.reduce(loaded, InboxEvent.MarkRead("m1")).state
        assertTrue(marked.item("m1")!!.read)
        val failure = InboxServerReadFailure(
            sourceId = "nmb",
            sourceName = "A岛",
            message = "超时",
            notificationId = "9001",
        )

        val failed = InboxReducer.reduce(
            marked,
            InboxEvent.ServerReadFailed(listOf(failure)),
        )
        // The local read is not rolled back by a server-only failure.
        assertTrue(failed.state.item("m1")!!.read)
        assertEquals(listOf(failure), failed.state.serverReadFailures)

        val retry = InboxReducer.reduce(failed.state, InboxEvent.RetryServerRead(failure))
        assertEquals(setOf("nmb"), retry.state.retryingServerReadSourceIds)
        assertEquals(
            failure,
            (retry.effects.single() as InboxEffect.RetryServerRead).failure,
        )

        val settled = InboxReducer.reduce(
            retry.state,
            InboxEvent.ServerReadRetrySettled(failure),
        )
        assertTrue(settled.state.serverReadFailures.isEmpty())
        assertTrue(settled.state.retryingServerReadSourceIds.isEmpty())
    }

    @Test
    fun serverReadFailureCanBeDismissedWithoutChangingTheRow() {
        val failure = InboxServerReadFailure("nmb", "A岛", "离线")
        val failed = InboxReducer.reduce(
            loaded,
            InboxEvent.ServerReadFailed(listOf(failure)),
        ).state

        val dismissed = InboxReducer.reduce(
            failed,
            InboxEvent.DismissServerReadFailure("nmb"),
        )

        assertTrue(dismissed.state.serverReadFailures.isEmpty())
        assertEquals(loaded.items.map { it.read }, dismissed.state.items.map { it.read })
    }

    @Test
    fun theStoredNoticeShowsOnlyWhenEnabledAndUnread() {
        val notice = InboxNotice(
            id = "n1",
            content = "社区公告内容",
            timeLabel = "2 小时前",
            enabled = true,
            read = false,
        )

        val shown = InboxReducer.reduce(loaded, InboxEvent.NoticeLoaded(notice))
        assertEquals(notice, shown.state.visibleNotice)

        val dismiss = InboxReducer.reduce(shown.state, InboxEvent.DismissNotice)
        assertTrue(dismiss.state.noticeDismissing)
        assertEquals("n1", (dismiss.effects.single() as InboxEffect.PersistNoticeRead).id)

        val done = InboxReducer.reduce(dismiss.state, InboxEvent.NoticeDismissed("n1"))
        assertNull(done.state.visibleNotice)

        assertNull(
            InboxReducer.reduce(loaded, InboxEvent.NoticeLoaded(notice.copy(read = true)))
                .state.visibleNotice,
        )
        assertNull(
            InboxReducer.reduce(loaded, InboxEvent.NoticeLoaded(notice.copy(enabled = false)))
                .state.visibleNotice,
        )
    }

    @Test
    fun aFailedNoticeReadStaysVisibleAndReportsTheError() {
        val notice = InboxNotice("n1", "内容", "刚刚", enabled = true, read = false)
        val shown = InboxReducer.reduce(loaded, InboxEvent.NoticeLoaded(notice)).state
        val dismissing = InboxReducer.reduce(shown, InboxEvent.DismissNotice).state

        val failed = InboxReducer.reduce(
            dismissing,
            InboxEvent.NoticeDismissFailed("写入失败"),
        )

        assertEquals("写入失败", failed.state.noticeError)
        assertTrue(!failed.state.noticeDismissing)
        assertEquals(notice, failed.state.visibleNotice)
    }
}
