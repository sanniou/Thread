package ai.saniou.thread.v2.inbox

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.v2.inboxItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InboxReducerV2Test {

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
    )

    @Test
    fun filtersCoverAllUnreadMentionsAndSystem() {
        assertEquals(4, loaded.visibleItems.size)
        assertEquals(3, loaded.visibleItemsFor(InboxFilterKindV2.Unread).size)
        assertEquals(listOf("m1"), loaded.visibleItemsFor(InboxFilterKindV2.Mentions).map { it.id })
        assertEquals(
            listOf("s1", "a1"),
            loaded.visibleItemsFor(InboxFilterKindV2.System).map { it.id },
        )
        assertEquals(3, loaded.count(InboxFilterKindV2.Unread))
        assertEquals(2, loaded.count(InboxFilterKindV2.System))
    }

    @Test
    fun clickingUnreadMarksReadAndOpens() {
        val reduction = InboxReducerV2.reduce(loaded, InboxEventV2.ItemClicked("m1"))

        assertTrue(reduction.state.item("m1")!!.read)
        assertEquals(2, reduction.state.unreadCount)
        assertEquals(2, reduction.effects.size)
        assertTrue(reduction.effects[0] is InboxEffectV2.OpenItem)
        assertEquals("m1", (reduction.effects[1] as InboxEffectV2.PersistRead).id)
    }

    @Test
    fun markReadRollsBackWhenTheRepositoryWriteFails() {
        val marked = InboxReducerV2.reduce(loaded, InboxEventV2.MarkRead("r1"))
        // r1 was already read, so the reducer is a no-op.
        assertTrue(marked.effects.isEmpty())

        val unread = loaded.copy(items = loaded.items.map { it.copy(read = false) })
        val optimistic = InboxReducerV2.reduce(unread, InboxEventV2.MarkRead("r1"))
        assertTrue(optimistic.state.item("r1")!!.read)
        assertEquals("r1", (optimistic.effects.single() as InboxEffectV2.PersistRead).id)

        val rolledBack = InboxReducerV2.reduce(
            optimistic.state,
            InboxEventV2.MarkReadFailed("r1", "写入失败"),
        )
        assertFalse(rolledBack.state.item("r1")!!.read)
        assertTrue(rolledBack.effects.single() is InboxEffectV2.Notify)
    }

    @Test
    fun markAllReadRollsBackTheCapturedReadFlags() {
        val reduction = InboxReducerV2.reduce(loaded, InboxEventV2.MarkAllRead)

        assertTrue(reduction.state.items.all { it.read })
        assertEquals(0, reduction.state.unreadCount)
        assertEquals(loaded.items.associate { it.id to it.read }, reduction.state.readBackup)
        assertTrue(reduction.effects.single() is InboxEffectV2.PersistAllRead)

        val failed = InboxReducerV2.reduce(
            reduction.state,
            InboxEventV2.MarkAllReadFailed("离线"),
        )
        assertEquals(loaded.items.map { it.read }, failed.state.items.map { it.read })
        assertNull(failed.state.readBackup)
    }

    @Test
    fun deleteThenUndoRestoresTheRowAndRecreatesItInTheRepository() {
        val deleted = InboxReducerV2.reduce(loaded, InboxEventV2.Delete("r1"))

        assertEquals(listOf("m1", "s1", "a1"), deleted.state.items.map { it.id })
        assertEquals(1, deleted.state.deleted?.index)
        assertEquals("r1", (deleted.effects.single() as InboxEffectV2.DeleteRow).item.id)

        val undone = InboxReducerV2.reduce(deleted.state, InboxEventV2.UndoDelete)

        assertEquals(listOf("m1", "r1", "s1", "a1"), undone.state.items.map { it.id })
        assertNull(undone.state.deleted)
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
        assertNull(failed.state.deleted)
    }

    @Test
    fun loadedReplacesRowsAndClearsAStaleError() {
        val error = loaded.copy(errorMessage = "旧错误", phase = InboxLoadPhaseV2.Ready)
        val next = InboxReducerV2.reduce(
            error,
            InboxEventV2.Loaded(error.items.take(2)),
        )

        assertEquals(listOf("m1", "r1"), next.state.items.map { it.id })
        assertNull(next.state.errorMessage)
        assertEquals(InboxLoadPhaseV2.Ready, next.state.phase)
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
                items = listOf(inboxItem("r1", InboxKind.REPLY, "回复", "1 小时前", read = true)),
                filter = InboxFilterKindV2.Unread,
                phase = InboxLoadPhaseV2.Ready,
            ).emptyReason(),
        )
    }
}

private fun InboxStateV2.visibleItemsFor(filter: InboxFilterKindV2): List<InboxItemV2> =
    InboxReducerV2.reduce(copy(filter = InboxFilterKindV2.All), InboxEventV2.SelectFilter(filter))
        .state.visibleItems
