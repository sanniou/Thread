package ai.saniou.thread.v2.history

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.paging.PageToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Pure reducer transitions of the v2 History surface.
 *
 * The reducer is where the paging contract turns into UI behaviour: an append must
 * dedupe by row id, a stale token must restart from the first page instead of
 * merging another query's rows, and a failed append must keep the loaded rows and
 * keep the token so the footer retry requests the same page again.
 */
class HistoryReducerV2Test {

    @Test
    fun appendDedupesRowsThatWereAlreadyLoaded() {
        val first = loaded(rows("a", "b"), nextToken = token("p1"))
        val appended = HistoryReducerV2.reduce(
            first,
            HistoryEventV2.Loaded(
                items = rows("b", "c"),
                nextToken = token("p2"),
                append = true,
                totalItems = 3,
            ),
        )

        assertEquals(listOf(rowId("a"), rowId("b"), rowId("c")), appended.state.items.map { it.id })
        assertEquals(token("p2"), appended.state.nextToken)
        assertTrue(appended.state.hasMore)
        assertEquals(HistoryPhaseV2.Ready, appended.state.phase)
    }

    @Test
    fun staleTokenRestartsFromTheFirstPageWithABanner() {
        val state = loaded(rows("a", "b"), nextToken = token("p1")).copy(
            phase = HistoryPhaseV2.LoadingMore,
        )

        val restarted = HistoryReducerV2.reduce(
            state,
            HistoryEventV2.LoadFailed(
                message = "token expired",
                append = true,
                staleToken = true,
            ),
        )

        assertNull(restarted.state.nextToken, "the stale token must not survive")
        assertTrue(!restarted.state.hasMore)
        assertNotNull(restarted.state.bannerMessage)
        assertNull(restarted.state.appendError)
        val load = assertIs<HistoryEffectV2.Load>(restarted.effects.single())
        assertTrue(!load.append, "a restart reads the first page")
        assertEquals(HistoryPhaseV2.Refreshing, restarted.state.phase)
        // Rows stay on screen while the first page is re-read.
        assertEquals(listOf(rowId("a"), rowId("b")), restarted.state.items.map { it.id })
    }

    @Test
    fun failedAppendKeepsRowsAndTheTokenForRetry() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val failed = HistoryReducerV2.reduce(
            state,
            HistoryEventV2.LoadFailed(message = "network", append = true),
        )

        assertEquals(listOf(rowId("a"), rowId("b")), failed.state.items.map { it.id })
        assertEquals("network", failed.state.appendError)
        assertNull(failed.state.errorMessage)
        assertEquals(token("p1"), failed.state.nextToken)
        assertTrue(failed.effects.isEmpty(), "a failed page schedules no retry of its own")

        // The footer retry reuses the stored token: recomputing a position is what
        // the keyset contract forbids.
        val retried = HistoryReducerV2.reduce(failed.state, HistoryEventV2.Retry)
        val load = assertIs<HistoryEffectV2.Load>(retried.effects.single())
        assertTrue(load.append)
        assertEquals(HistoryPhaseV2.LoadingMore, retried.state.phase)
    }

    @Test
    fun firstPageFailureShowsAnErrorAndKeepsNoAppendError() {
        val failed = HistoryReducerV2.reduce(
            HistoryStateV2(phase = HistoryPhaseV2.Loading),
            HistoryEventV2.LoadFailed(message = "boom"),
        )

        assertEquals("boom", failed.state.errorMessage)
        assertNull(failed.state.appendError)
        assertEquals(HistoryPhaseV2.Ready, failed.state.phase)
    }

    @Test
    fun changingTheFilterClearsRowsAndRequestsTheFirstPage() {
        val state = loaded(rows("a"), nextToken = token("p1"), filter = HistoryFilterV2.All)

        val switched = HistoryReducerV2.reduce(
            state,
            HistoryEventV2.SelectFilter(HistoryFilterV2.Articles),
        )

        assertEquals(HistoryFilterV2.Articles, switched.state.filter)
        assertTrue(switched.state.items.isEmpty())
        assertNull(switched.state.nextToken)
        assertEquals(0, switched.state.totalItems)
        val load = assertIs<HistoryEffectV2.Load>(switched.effects.single())
        assertEquals(HistoryFilterV2.Articles, load.query.filter)
        assertTrue(!load.append)
    }

    @Test
    fun selectingTheCurrentFilterIsANoOp() {
        val state = loaded(rows("a"), filter = HistoryFilterV2.Posts)

        val same = HistoryReducerV2.reduce(
            state,
            HistoryEventV2.SelectFilter(HistoryFilterV2.Posts),
        )

        assertEquals(state, same.state)
        assertTrue(same.effects.isEmpty())
    }

    @Test
    fun clearRequiresConfirmationAndEmptiesTheList() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val requested = HistoryReducerV2.reduce(state, HistoryEventV2.RequestClear)
        assertTrue(requested.state.clearConfirmOpen)
        assertTrue(requested.effects.isEmpty(), "opening the sheet writes nothing")

        val confirmed = HistoryReducerV2.reduce(requested.state, HistoryEventV2.ConfirmClear)
        assertIs<HistoryEffectV2.ClearHistory>(confirmed.effects.single())
        assertTrue(!confirmed.state.clearConfirmOpen)

        val cleared = HistoryReducerV2.reduce(confirmed.state, HistoryEventV2.Cleared)
        assertTrue(cleared.state.items.isEmpty())
        assertNull(cleared.state.nextToken)
        assertEquals(0, cleared.state.totalItems)
        assertNotNull(cleared.state.bannerMessage)
    }

    @Test
    fun removingOneRowDropsItAndAFailureRestoresItInPlace() {
        val state = loaded(rows("a", "b", "c"))

        val requested = HistoryReducerV2.reduce(state, HistoryEventV2.RequestRemove(rowId("b")))
        assertEquals(rowId("b"), requested.state.pendingRemovalId)

        val confirmed = HistoryReducerV2.reduce(requested.state, HistoryEventV2.ConfirmRemove)
        assertEquals(listOf(rowId("a"), rowId("c")), confirmed.state.items.map { it.id })
        assertEquals(2, confirmed.state.totalItems)
        val effect = assertIs<HistoryEffectV2.RemoveRow>(confirmed.effects.single())
        assertEquals(rowId("b"), effect.row.id)

        val failed = HistoryReducerV2.reduce(
            confirmed.state,
            HistoryEventV2.RemoveFailed(id = rowId("b"), message = "write failed"),
        )
        assertEquals(listOf(rowId("a"), rowId("b"), rowId("c")), failed.state.items.map { it.id })
        assertEquals(3, failed.state.totalItems)
        assertEquals("write failed", failed.state.bannerMessage)
    }

    @Test
    fun removeIsRefusedForARowWithoutAStoredId() {
        val state = loaded(rows("a"), historyIds = mapOf(rowId("a") to 0L))

        val requested = HistoryReducerV2.reduce(state, HistoryEventV2.RequestRemove(rowId("a")))

        assertNull(requested.state.pendingRemovalId, "an unstored row cannot be deleted")
        assertTrue(requested.effects.isEmpty())
    }

    @Test
    fun saveForLaterIsHiddenWithoutARealWriter() {
        val state = loaded(rows("a"))

        val attempted = HistoryReducerV2.reduce(state, HistoryEventV2.SaveForLater(rowId("a")))

        assertNull(attempted.state.savingForLaterId)
        assertTrue(attempted.effects.isEmpty(), "no writer means no effect")
    }

    @Test
    fun saveForLaterWritesOnceAndShowsTheSavedState() {
        val state = loaded(rows("a")).copy(readLaterAvailable = true)

        val saving = HistoryReducerV2.reduce(state, HistoryEventV2.SaveForLater(rowId("a")))
        assertEquals(rowId("a"), saving.state.savingForLaterId)
        assertIs<HistoryEffectV2.SaveForLater>(saving.effects.single())

        // A second press while the write is in flight must not queue another write.
        val pressedAgain = HistoryReducerV2.reduce(saving.state, HistoryEventV2.SaveForLater(rowId("a")))
        assertTrue(pressedAgain.effects.isEmpty())

        val saved = HistoryReducerV2.reduce(pressedAgain.state, HistoryEventV2.SavedForLater(rowId("a")))
        assertNull(saved.state.savingForLaterId)
        assertTrue(rowId("a") in saved.state.savedForLaterIds)
    }

    @Test
    fun failedSaveForLaterClearsThePendingStateAndReports() {
        val state = loaded(rows("a")).copy(
            readLaterAvailable = true,
            savingForLaterId = rowId("a"),
        )

        val failed = HistoryReducerV2.reduce(
            state,
            HistoryEventV2.SaveForLaterFailed(id = rowId("a"), message = "disk full"),
        )

        assertNull(failed.state.savingForLaterId)
        assertEquals("disk full", failed.state.bannerMessage)
        assertTrue(rowId("a") !in failed.state.savedForLaterIds)
    }

    @Test
    fun openingARowSelectsItAndEmitsTheOpenEffect() {
        val state = loaded(rows("a", "b"))

        val opened = HistoryReducerV2.reduce(state, HistoryEventV2.RowClicked(rowId("b")))

        assertEquals(rowId("b"), opened.state.selectedId)
        val effect = assertIs<HistoryEffectV2.OpenRow>(opened.effects.single())
        assertEquals(rowId("b"), effect.row.id)
    }

    @Test
    fun loadMoreWithoutATokenDoesNothing() {
        val state = loaded(rows("a"), nextToken = null)

        val loadMore = HistoryReducerV2.reduce(state, HistoryEventV2.LoadMore)

        assertTrue(loadMore.effects.isEmpty())
        assertEquals(HistoryPhaseV2.Ready, loadMore.state.phase)
    }

    // ---- 导出 / 发言 / 浏览记录 ----

    @Test
    fun exportAsksForExactlyTheLoadedRowsAndSaysItIsRunning() {
        val state = loaded(rows("a", "b"))
        val started = HistoryReducerV2.reduce(state, HistoryEventV2.Export)

        assertTrue(started.state.exporting)
        val effect = assertIs<HistoryEffectV2.Export>(started.effects.single())
        assertEquals(state.items.map { it.id }, effect.rows.map { it.id })

        // A second press while the first write is in flight is ignored.
        assertTrue(HistoryReducerV2.reduce(started.state, HistoryEventV2.Export).effects.isEmpty())

        val done = HistoryReducerV2.reduce(
            started.state,
            HistoryEventV2.Exported("已导出 2 条历史到 /tmp/h.md"),
        )
        assertTrue(!done.state.exporting)
        assertEquals("已导出 2 条历史到 /tmp/h.md", done.state.bannerMessage)
    }

    @Test
    fun exportingAnEmptyListDoesNotClaimAFile() {
        val empty = HistoryReducerV2.reduce(HistoryStateV2(), HistoryEventV2.Loaded(items = emptyList())).state
        val reduction = HistoryReducerV2.reduce(empty, HistoryEventV2.Export)

        assertTrue(reduction.effects.isEmpty())
        assertTrue(!reduction.state.exporting)
        assertEquals("没有可导出的历史", reduction.state.bannerMessage)
    }

    @Test
    fun recentlyVisitedForumsOnlyOpenWhenTheRowIsReal() {
        val channel = HistoryChannelV2(
            sourceId = "tieba",
            channelId = "4",
            name = "吧",
            visitedAtMs = 10L,
        )
        val state = HistoryReducerV2.reduce(
            loaded(rows("a")),
            HistoryEventV2.ChannelsLoaded(listOf(channel)),
        ).state
        assertEquals(listOf(channel), state.recentChannels)

        val opened = HistoryReducerV2.reduce(state, HistoryEventV2.ChannelClicked("tieba", "4"))
        assertEquals(channel, assertIs<HistoryEffectV2.OpenChannel>(opened.effects.single()).channel)

        // A click for a channel that is not in the loaded list is a no-op, not a guess.
        val unknown = HistoryReducerV2.reduce(state, HistoryEventV2.ChannelClicked("nmb", "999"))
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun aReplyRowIsRecognisedAs发言AndCarriesItsFloor() {
        val reply = HistoryRowV2(
            item = ai.saniou.thread.domain.model.history.HistoryReply(
                replyId = "tieba:42:9001",
                sourceId = "tieba",
                topicId = "42",
                topicTitle = "主题",
                postId = "9001",
                floor = 7,
                excerpt = "回复内容",
                accessTime = Instant.fromEpochMilliseconds(1_000L),
            ),
            title = "主题",
            sourceName = "tieba",
            relativeLabel = "1 小时前",
            absoluteLabel = "2026-12-05 10:00",
        )

        assertTrue(reply.isReply)
        assertTrue(reply.opensThread)
        assertEquals("7", reply.positionLabel)
    }

    private fun loaded(
        rows: List<HistoryRowV2>,
        nextToken: PageToken? = null,
        filter: HistoryFilterV2 = HistoryFilterV2.All,
        historyIds: Map<String, Long> = emptyMap(),
    ): HistoryStateV2 = HistoryReducerV2.reduce(
        HistoryStateV2(filter = filter),
        HistoryEventV2.Loaded(
            items = if (historyIds.isEmpty()) rows else rows.map { row ->
                row.withHistoryId(historyIds[row.id] ?: 1L)
            },
            nextToken = nextToken,
            totalItems = rows.size,
        ),
    ).state

    private fun token(value: String) = PageToken(value)

    /** The presentation row id is the domain `uniqueId`, not the bare topic id. */
    private fun rowId(shortId: String): String = "post_nmb_$shortId"

    private fun rows(vararg ids: String): List<HistoryRowV2> = ids.mapIndexed { index, id ->
        HistoryRowV2(
            item = HistoryPost(topic(id), Instant.fromEpochMilliseconds(1_000L - index), 1L),
            title = "Topic $id",
            sourceName = "nmb",
            relativeLabel = "1 小时前",
            absoluteLabel = "2026-12-05 10:00",
            unread = index == 0,
        )
    }

    private fun HistoryRowV2.withHistoryId(historyId: Long): HistoryRowV2 = copy(
        item = when (val current = item) {
            is HistoryPost -> current.copy(historyId = historyId)
            is HistoryArticle -> current.copy(historyId = historyId)
            // A 发言 row is not a History row; it keeps its own id.
            is ai.saniou.thread.domain.model.history.HistoryReply -> current
        },
    )

    private fun topic(id: String) = Topic(
        id = id,
        channelId = "4",
        channelName = "Channel",
        title = "Topic $id",
        content = "content",
        summary = "summary",
        author = Author(id = "author", name = "Author"),
        createdAt = Instant.fromEpochMilliseconds(1),
        commentCount = 0,
        sourceId = "nmb",
        sourceName = "nmb",
        sourceUrl = "https://forum.test/t/$id",
    )

    @Suppress("unused")
    private fun articleRow(id: String): HistoryRowV2 = HistoryRowV2(
        item = HistoryArticle(
            article = Article(
                id = id,
                feedSourceId = "feed",
                title = "Article $id",
                description = "description",
                content = "content",
                link = "https://reader.test/$id",
                publishDate = Instant.fromEpochMilliseconds(1),
            ),
            sourceName = "Feed",
            accessTime = Instant.fromEpochMilliseconds(1_000),
            historyId = 1L,
        ),
        title = "Article $id",
        sourceName = "Feed",
        relativeLabel = "1 小时前",
        absoluteLabel = "2026-12-05 10:00",
    )
}
