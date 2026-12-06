package ai.saniou.thread.v2.inbox

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.v2.inboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InboxReducerV2Test {

    private val counts = InboxFilterCounts(all = 4, unread = 3, mentions = 1, system = 2)

    private val loaded = InboxStateV2(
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
        phase = InboxLoadPhaseV2.Ready,
        counts = counts,
        totalCount = 4,
        nextToken = null,
        hasMore = false,
    )

    @Test
    fun filterChipsReloadFromTheRepositoryInsteadOfHidingRows() {
        val unread = InboxReducerV2.reduce(loaded, InboxEventV2.SelectFilter(InboxFilterKindV2.Unread))

        assertEquals(InboxFilterKindV2.Unread, unread.state.filter)
        assertTrue(unread.state.items.isEmpty())
        assertEquals(InboxLoadPhaseV2.Loading, unread.state.phase)
        val effect = unread.effects.single() as InboxEffectV2.Load
        assertEquals(InboxFilterKindV2.Unread, effect.filter)
        assertEquals(PageAnchor.Start, effect.anchor)
        assertFalse(effect.append)
    }

    @Test
    fun chipCountsAreTheReportedDatabaseCounts() {
        assertEquals(4, loaded.count(InboxFilterKindV2.All))
        assertEquals(3, loaded.count(InboxFilterKindV2.Unread))
        assertEquals(1, loaded.count(InboxFilterKindV2.Mentions))
        assertEquals(2, loaded.count(InboxFilterKindV2.System))
        assertEquals(3, loaded.unreadCount)
    }

    @Test
    fun clickingUnreadMarksReadAndOpensTheDetail() {
        val reduction = InboxReducerV2.reduce(loaded, InboxEventV2.ItemClicked("m1"))

        assertTrue(reduction.state.item("m1")!!.read)
        assertEquals("m1", reduction.state.detailId)
        assertEquals(2, reduction.state.counts.unread)
        val effect = reduction.effects.single() as InboxEffectV2.PersistRead
        assertEquals("m1", effect.id)
        assertEquals("nmb", effect.sourceId)
    }

    @Test
    fun clickingReadRowOnlyOpensTheDetail() {
        val reduction = InboxReducerV2.reduce(loaded, InboxEventV2.ItemClicked("r1"))

        assertEquals("r1", reduction.state.detailId)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun markReadRollsBackWhenTheRepositoryWriteFails() {
        val marked = InboxReducerV2.reduce(loaded, InboxEventV2.MarkRead("r1"))
        assertTrue(marked.effects.isEmpty())

        val unread = loaded.copy(items = loaded.items.map { it.copy(read = false) })
        val optimistic = InboxReducerV2.reduce(unread, InboxEventV2.MarkRead("r1"))
        assertTrue(optimistic.state.item("r1")!!.read)
        assertEquals(2, optimistic.state.counts.unread)
        assertEquals("r1", (optimistic.effects.single() as InboxEffectV2.PersistRead).id)

        val rolledBack = InboxReducerV2.reduce(
            optimistic.state,
            InboxEventV2.MarkReadFailed("r1", "写入失败"),
        )
        assertFalse(rolledBack.state.item("r1")!!.read)
        assertEquals(3, rolledBack.state.counts.unread)
        assertTrue(rolledBack.effects.single() is InboxEffectV2.Notify)
    }

    @Test
    fun markAllReadRollsBackTheCapturedReadFlagsAndCounts() {
        val reduction = InboxReducerV2.reduce(loaded, InboxEventV2.MarkAllRead)

        assertTrue(reduction.state.items.all { it.read })
        assertEquals(0, reduction.state.counts.unread)
        assertEquals(loaded.items.associate { it.id to it.read }, reduction.state.readBackup)
        assertEquals(
            InboxFilterKindV2.All,
            (reduction.effects.single() as InboxEffectV2.PersistAllRead).filter,
        )

        val failed = InboxReducerV2.reduce(
            reduction.state,
            InboxEventV2.MarkAllReadFailed("离线"),
        )
        assertEquals(loaded.items.map { it.read }, failed.state.items.map { it.read })
        assertNull(failed.state.readBackup)
        assertTrue(failed.effects.any { it is InboxEffectV2.LoadCounts })
    }

    @Test
    fun markAllReadUsesTheDatabaseUnreadCountEvenWhenLoadedRowsAreRead() {
        val allLoadedRead = loaded.copy(
            items = loaded.items.map { it.copy(read = true) },
            counts = InboxFilterCounts(all = 9, unread = 4, mentions = 1, system = 2),
        )

        val reduction = InboxReducerV2.reduce(allLoadedRead, InboxEventV2.MarkAllRead)

        assertEquals(0, reduction.state.counts.unread)
        assertEquals(
            InboxFilterKindV2.All,
            (reduction.effects.single() as InboxEffectV2.PersistAllRead).filter,
        )
    }

    @Test
    fun deleteThenUndoRestoresTheRowCountsAndRecreatesItInTheRepository() {
        val deleted = InboxReducerV2.reduce(loaded, InboxEventV2.Delete("r1"))

        assertEquals(listOf("m1", "s1", "a1"), deleted.state.items.map { it.id })
        assertEquals(1, deleted.state.deleted?.index)
        assertEquals(3, deleted.state.totalCount)
        assertEquals(3, deleted.state.counts.all)
        assertEquals("r1", (deleted.effects.single() as InboxEffectV2.DeleteRow).item.id)

        val undone = InboxReducerV2.reduce(deleted.state, InboxEventV2.UndoDelete)

        assertEquals(listOf("m1", "r1", "s1", "a1"), undone.state.items.map { it.id })
        assertNull(undone.state.deleted)
        assertEquals(4, undone.state.totalCount)
        assertEquals(4, undone.state.counts.all)
        val restore = undone.effects.filterIsInstance<InboxEffectV2.RestoreRow>().single()
        assertEquals("r1", restore.event.id)
        assertTrue(undone.effects.any { it is InboxEffectV2.Notify })
    }

    @Test
    fun failedDeleteRestoresTheRowWithoutAnUndoBar() {
        val deleted = InboxReducerV2.reduce(loaded, InboxEventV2.Delete("m1"))
        val failed = InboxReducerV2.reduce(
            deleted.state,
            InboxEventV2.DeleteFailed("m1", "数据库错误"),
        )

        assertEquals(listOf("m1", "r1", "s1", "a1"), failed.state.items.map { it.id })
        assertEquals(4, failed.state.counts.all)
        assertNull(failed.state.deleted)
    }

    @Test
    fun pagedLoadMergesByStableKeyAndTracksTheWindow() {
        val empty = InboxStateV2()
        val firstToken = PageToken("inbox-page-2")
        val first = InboxReducerV2.reduce(
            empty,
            InboxEventV2.Loaded(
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
        assertEquals(InboxLoadPhaseV2.Ready, first.state.phase)
        assertEquals(4, first.state.totalCount)

        val loadMore = InboxReducerV2.reduce(first.state, InboxEventV2.LoadMore)
        assertEquals(
            PageAnchor.After(firstToken),
            (loadMore.effects.single() as InboxEffectV2.Load).anchor,
        )

        val second = InboxReducerV2.reduce(
            loadMore.state,
            InboxEventV2.Loaded(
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

        val full = InboxReducerV2.reduce(
            second.state,
            InboxEventV2.Loaded(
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

        val restart = InboxReducerV2.reduce(
            stale,
            InboxEventV2.LoadFailed("stale", append = true, staleToken = true),
        )

        assertNull(restart.state.nextToken)
        assertFalse(restart.state.hasMore)
        assertTrue(restart.state.items.isEmpty())
        val effect = restart.effects.single() as InboxEffectV2.Load
        assertEquals(PageAnchor.Start, effect.anchor)
        assertEquals(InboxFilterKindV2.All, effect.filter)
        assertFalse(effect.append)
    }

    @Test
    fun appendFailureKeepsRowsAndRetryReadsTheSameToken() {
        val token = PageToken("inbox-page-2")
        val first = InboxReducerV2.reduce(
            InboxStateV2(),
            InboxEventV2.Loaded(
                items = listOf(inboxItem("m1", InboxKind.MENTION, "提到你", "刚刚")),
                totalCount = 9,
                counts = counts,
                nextToken = token,
            ),
        )
        val failed = InboxReducerV2.reduce(
            first.state,
            InboxEventV2.LoadFailed("timeout", append = true),
        )
        assertEquals(1, failed.state.items.size)
        assertEquals("timeout", failed.state.appendError)
        assertNull(failed.state.errorMessage)

        assertFalse(failed.state.loadingMore)
        val retried = InboxReducerV2.reduce(failed.state, InboxEventV2.Retry)
        val effect = retried.effects.single() as InboxEffectV2.Load
        assertEquals(PageAnchor.After(token), effect.anchor)
        assertTrue(effect.append)
        assertNull(retried.state.appendError)
        assertTrue(retried.state.loadingMore)

        // A second LoadMore while the first is in flight is ignored.
        assertTrue(
            InboxReducerV2.reduce(retried.state, InboxEventV2.LoadMore).effects.isEmpty(),
        )

        val landed = InboxReducerV2.reduce(
            retried.state,
            InboxEventV2.Loaded(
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
        val mention = InboxReducerV2.reduce(loaded, InboxEventV2.ItemClicked("m1"))
        val open = InboxReducerV2.reduce(mention.state, InboxEventV2.OpenContent)
        assertEquals("m1", (open.effects.single() as InboxEffectV2.OpenItem).item.id)

        val system = InboxReducerV2.reduce(loaded, InboxEventV2.ItemClicked("s1"))
        assertFalse(system.state.detailItem!!.canOpenContent)
        assertTrue(InboxReducerV2.reduce(system.state, InboxEventV2.OpenContent).effects.isEmpty())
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
        val copied = InboxReducerV2.reduce(withLink, InboxEventV2.CopyLink)
        assertEquals(
            "https://nmb.example/t/42",
            (copied.effects.first() as InboxEffectV2.CopyLink).link,
        )

        assertTrue(
            InboxReducerV2.reduce(loaded.copy(detailId = "s1"), InboxEventV2.CopyLink)
                .effects.isEmpty(),
        )
    }

    @Test
    fun muteSheetTogglesOptimisticallyThenReloadsTheFilteredPage() {
        val open = InboxReducerV2.reduce(loaded, InboxEventV2.OpenMutes)
        assertTrue(open.state.muteSheetOpen)
        assertTrue(open.effects.single() is InboxEffectV2.LoadMutes)

        val withSources = InboxReducerV2.reduce(
            open.state,
            InboxEventV2.MutesLoaded(
                listOf(
                    InboxMuteSourceV2("nmb", "A岛", muted = false),
                    InboxMuteSourceV2("tieba", "贴吧", muted = true),
                ),
            ),
        )
        assertEquals(2, withSources.state.muteSources.size)

        val toggled = InboxReducerV2.reduce(
            withSources.state,
            InboxEventV2.SetSourceMuted("nmb", muted = true),
        )
        assertTrue(toggled.state.muteSource("nmb")!!.muted)
        assertTrue("nmb" in toggled.state.muteSavingSourceIds)
        val persist = toggled.effects.single() as InboxEffectV2.PersistMute
        assertEquals("nmb", persist.sourceId)
        assertTrue(persist.muted)

        val settled = InboxReducerV2.reduce(toggled.state, InboxEventV2.MuteSettled("nmb", true))
        assertTrue(settled.state.muteSavingSourceIds.isEmpty())
        // Muting is a repository change: the page re-reads the filtered rows.
        assertTrue(settled.effects.single() is InboxEffectV2.Load)
    }

    @Test
    fun failedMuteRevertsTheToggle() {
        val withSources = loaded.copy(
            muteSheetOpen = true,
            muteSources = listOf(InboxMuteSourceV2("nmb", "A岛", muted = false)),
        )
        val toggled = InboxReducerV2.reduce(
            withSources,
            InboxEventV2.SetSourceMuted("nmb", muted = true),
        )
        val failed = InboxReducerV2.reduce(
            toggled.state,
            InboxEventV2.MuteFailed("nmb", "写入失败"),
        )

        assertFalse(failed.state.muteSource("nmb")!!.muted)
        assertTrue(failed.state.muteSavingSourceIds.isEmpty())
        assertEquals("写入失败", failed.state.muteError)
    }

    @Test
    fun emptyReasonDistinguishesFilteredFromNoContent() {
        assertNull(loaded.emptyReason())
        assertEquals(
            ThreadEmptyReasonV2.NoContent,
            InboxStateV2(phase = InboxLoadPhaseV2.Ready).emptyReason(),
        )
        assertEquals(
            ThreadEmptyReasonV2.FilteredEmpty,
            InboxStateV2(
                items = emptyList(),
                filter = InboxFilterKindV2.Unread,
                phase = InboxLoadPhaseV2.Ready,
                counts = InboxFilterCounts(all = 3),
            ).emptyReason(),
        )
    }
    @Test
    fun syncNowIsIgnoredWithoutASyncPort() {
        val reduction = InboxReducerV2.reduce(loaded, InboxEventV2.SyncNow)

        assertTrue(reduction.effects.isEmpty())
        assertEquals(loaded, reduction.state)
    }

    @Test
    fun syncNowRunsOneRealPassThroughThePort() {
        val withSync = loaded.copy(sync = InboxSyncStatusV2())

        val reduction = InboxReducerV2.reduce(withSync, InboxEventV2.SyncNow)

        // The page never flips a local "running" flag; only the port's status does.
        assertFalse(reduction.state.sync!!.running)
        assertEquals(listOf(InboxEffectV2.RunSync), reduction.effects)
    }

    @Test
    fun syncStatusCopyComesFromTheRealRunState() {
        assertEquals(
            "正在同步…",
            InboxSyncStatusV2(running = true).statusLabel,
        )
        assertEquals(
            "同步失败：discourse: 401",
            InboxSyncStatusV2(failureMessage = "discourse: 401", lastSuccessLabel = "刚刚").statusLabel,
        )
        assertEquals(
            "上次同步 3 分钟前",
            InboxSyncStatusV2(lastSuccessLabel = "3 分钟前").statusLabel,
        )
        assertEquals("尚未同步", InboxSyncStatusV2().statusLabel)
        assertNull(loaded.syncStatusLabel)
    }

    @Test
    fun finishedSyncThatWroteRowsReloadsTheFirstPageAndCounts() {
        val running = loaded.copy(sync = InboxSyncStatusV2(running = true))

        val finished = InboxReducerV2.reduce(
            running,
            InboxEventV2.SyncStatusChanged(
                InboxSyncStatusV2(running = false, lastSuccessLabel = "刚刚", upserted = 3),
            ),
        )

        assertFalse(finished.state.sync!!.running)
        val load = finished.effects.filterIsInstance<InboxEffectV2.Load>().single()
        assertEquals(PageAnchor.Start, load.anchor)
        assertFalse(load.append)
        assertEquals(listOf<InboxEffectV2>(InboxEffectV2.LoadCounts), finished.effects.filter { it is InboxEffectV2.LoadCounts })
    }

    @Test
    fun finishedSyncWithoutRowsDoesNotReload() {
        val running = loaded.copy(sync = InboxSyncStatusV2(running = true))

        val finished = InboxReducerV2.reduce(
            running,
            InboxEventV2.SyncStatusChanged(InboxSyncStatusV2(running = false, upserted = 0)),
        )

        assertTrue(finished.effects.isEmpty())
        assertEquals(loaded.items, finished.state.items)
    }

    @Test
    fun dayHeadersFollowTheRealBucketsAndAppendingKeepsExistingRuns() {
        val state = InboxStateV2(
            items = listOf(
                inboxItem("a", InboxKind.MENTION, "a", "刚刚", dayBucket = InboxDayBucketV2.Today),
                inboxItem("b", InboxKind.REPLY, "b", "1 小时前", dayBucket = InboxDayBucketV2.Today),
                inboxItem("c", InboxKind.SYSTEM, "c", "昨天", dayBucket = InboxDayBucketV2.Yesterday),
                inboxItem("d", InboxKind.ANNOUNCEMENT, "d", "3 天前", dayBucket = InboxDayBucketV2.Earlier),
                // A high-priority older row can start a new run after an older bucket:
                // the repository order is priority-first, and rows are never moved.
                inboxItem("e", InboxKind.MENTION, "e", "刚刚", dayBucket = InboxDayBucketV2.Today),
            ),
            phase = InboxLoadPhaseV2.Ready,
        )

        assertEquals(
            listOf(
                InboxDayBucketV2.Today,
                InboxDayBucketV2.Yesterday,
                InboxDayBucketV2.Earlier,
                InboxDayBucketV2.Today,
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
                dayBucket = InboxDayBucketV2.Today,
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
        val marked = InboxReducerV2.reduce(loaded, InboxEventV2.MarkRead("m1")).state
        assertTrue(marked.item("m1")!!.read)
        val failure = InboxServerReadFailureV2(
            sourceId = "nmb",
            sourceName = "A岛",
            message = "超时",
            notificationId = "9001",
        )

        val failed = InboxReducerV2.reduce(
            marked,
            InboxEventV2.ServerReadFailed(listOf(failure)),
        )
        // The local read is not rolled back by a server-only failure.
        assertTrue(failed.state.item("m1")!!.read)
        assertEquals(listOf(failure), failed.state.serverReadFailures)

        val retry = InboxReducerV2.reduce(failed.state, InboxEventV2.RetryServerRead(failure))
        assertEquals(setOf("nmb"), retry.state.retryingServerReadSourceIds)
        assertEquals(
            failure,
            (retry.effects.single() as InboxEffectV2.RetryServerRead).failure,
        )

        val settled = InboxReducerV2.reduce(
            retry.state,
            InboxEventV2.ServerReadRetrySettled(failure),
        )
        assertTrue(settled.state.serverReadFailures.isEmpty())
        assertTrue(settled.state.retryingServerReadSourceIds.isEmpty())
    }

    @Test
    fun serverReadFailureCanBeDismissedWithoutChangingTheRow() {
        val failure = InboxServerReadFailureV2("nmb", "A岛", "离线")
        val failed = InboxReducerV2.reduce(
            loaded,
            InboxEventV2.ServerReadFailed(listOf(failure)),
        ).state

        val dismissed = InboxReducerV2.reduce(
            failed,
            InboxEventV2.DismissServerReadFailure("nmb"),
        )

        assertTrue(dismissed.state.serverReadFailures.isEmpty())
        assertEquals(loaded.items.map { it.read }, dismissed.state.items.map { it.read })
    }

    @Test
    fun theStoredNoticeShowsOnlyWhenEnabledAndUnread() {
        val notice = InboxNoticeV2(
            id = "n1",
            content = "社区公告内容",
            timeLabel = "2 小时前",
            enabled = true,
            read = false,
        )

        val shown = InboxReducerV2.reduce(loaded, InboxEventV2.NoticeLoaded(notice))
        assertEquals(notice, shown.state.visibleNotice)

        val dismiss = InboxReducerV2.reduce(shown.state, InboxEventV2.DismissNotice)
        assertTrue(dismiss.state.noticeDismissing)
        assertEquals("n1", (dismiss.effects.single() as InboxEffectV2.PersistNoticeRead).id)

        val done = InboxReducerV2.reduce(dismiss.state, InboxEventV2.NoticeDismissed("n1"))
        assertNull(done.state.visibleNotice)

        assertNull(
            InboxReducerV2.reduce(loaded, InboxEventV2.NoticeLoaded(notice.copy(read = true)))
                .state.visibleNotice,
        )
        assertNull(
            InboxReducerV2.reduce(loaded, InboxEventV2.NoticeLoaded(notice.copy(enabled = false)))
                .state.visibleNotice,
        )
    }

    @Test
    fun aFailedNoticeReadStaysVisibleAndReportsTheError() {
        val notice = InboxNoticeV2("n1", "内容", "刚刚", enabled = true, read = false)
        val shown = InboxReducerV2.reduce(loaded, InboxEventV2.NoticeLoaded(notice)).state
        val dismissing = InboxReducerV2.reduce(shown, InboxEventV2.DismissNotice).state

        val failed = InboxReducerV2.reduce(
            dismissing,
            InboxEventV2.NoticeDismissFailed("写入失败"),
        )

        assertEquals("写入失败", failed.state.noticeError)
        assertTrue(!failed.state.noticeDismissing)
        assertEquals(notice, failed.state.visibleNotice)
    }
}
