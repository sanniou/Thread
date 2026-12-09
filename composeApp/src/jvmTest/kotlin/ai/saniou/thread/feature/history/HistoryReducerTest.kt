package ai.saniou.thread.feature.history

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
 * Pure reducer transitions of the History surface.
 *
 * The reducer is where the paging contract turns into UI behaviour: an append must
 * dedupe by row id, a stale token must restart from the first page instead of
 * merging another query's rows, and a failed append must keep the loaded rows and
 * keep the token so the footer retry requests the same page again.
 */
class HistoryReducerTest {

    @Test
    fun appendDedupesRowsThatWereAlreadyLoaded() {
        val first = loaded(rows("a", "b"), nextToken = token("p1"))
        val appended = HistoryReducer.reduce(
            first,
            HistoryEvent.Loaded(
                items = rows("b", "c"),
                nextToken = token("p2"),
                append = true,
                totalItems = 3,
            ),
        )

        assertEquals(listOf(rowId("a"), rowId("b"), rowId("c")), appended.state.items.map { it.id })
        assertEquals(token("p2"), appended.state.nextToken)
        assertTrue(appended.state.hasMore)
        assertEquals(HistoryPhase.Ready, appended.state.phase)
    }

    @Test
    fun staleTokenRestartsFromTheFirstPageWithABanner() {
        val state = loaded(rows("a", "b"), nextToken = token("p1")).copy(
            phase = HistoryPhase.LoadingMore,
        )

        val restarted = HistoryReducer.reduce(
            state,
            HistoryEvent.LoadFailed(
                message = "token expired",
                append = true,
                staleToken = true,
            ),
        )

        assertNull(restarted.state.nextToken, "the stale token must not survive")
        assertTrue(!restarted.state.hasMore)
        assertNotNull(restarted.state.bannerMessage)
        assertNull(restarted.state.appendError)
        val load = assertIs<HistoryEffect.Load>(restarted.effects.single())
        assertTrue(!load.append, "a restart reads the first page")
        assertEquals(HistoryPhase.Refreshing, restarted.state.phase)
        // Rows stay on screen while the first page is re-read.
        assertEquals(listOf(rowId("a"), rowId("b")), restarted.state.items.map { it.id })
    }

    @Test
    fun failedAppendKeepsRowsAndTheTokenForRetry() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val failed = HistoryReducer.reduce(
            state,
            HistoryEvent.LoadFailed(message = "network", append = true),
        )

        assertEquals(listOf(rowId("a"), rowId("b")), failed.state.items.map { it.id })
        assertEquals("network", failed.state.appendError)
        assertNull(failed.state.errorMessage)
        assertEquals(token("p1"), failed.state.nextToken)
        assertTrue(failed.effects.isEmpty(), "a failed page schedules no retry of its own")

        // The footer retry reuses the stored token: recomputing a position is what
        // the keyset contract forbids.
        val retried = HistoryReducer.reduce(failed.state, HistoryEvent.Retry)
        val load = assertIs<HistoryEffect.Load>(retried.effects.single())
        assertTrue(load.append)
        assertEquals(HistoryPhase.LoadingMore, retried.state.phase)
    }

    @Test
    fun firstPageFailureShowsAnErrorAndKeepsNoAppendError() {
        val failed = HistoryReducer.reduce(
            HistoryState(phase = HistoryPhase.Loading),
            HistoryEvent.LoadFailed(message = "boom"),
        )

        assertEquals("boom", failed.state.errorMessage)
        assertNull(failed.state.appendError)
        assertEquals(HistoryPhase.Ready, failed.state.phase)
    }

    @Test
    fun changingTheFilterClearsRowsAndRequestsTheFirstPage() {
        val state = loaded(rows("a"), nextToken = token("p1"), filter = HistoryFilter.All)

        val switched = HistoryReducer.reduce(
            state,
            HistoryEvent.SelectFilter(HistoryFilter.Articles),
        )

        assertEquals(HistoryFilter.Articles, switched.state.filter)
        assertTrue(switched.state.items.isEmpty())
        assertNull(switched.state.nextToken)
        assertEquals(0, switched.state.totalItems)
        val load = assertIs<HistoryEffect.Load>(switched.effects.single())
        assertEquals(HistoryFilter.Articles, load.query.filter)
        assertTrue(!load.append)
    }

    @Test
    fun selectingTheCurrentFilterIsANoOp() {
        val state = loaded(rows("a"), filter = HistoryFilter.Posts)

        val same = HistoryReducer.reduce(
            state,
            HistoryEvent.SelectFilter(HistoryFilter.Posts),
        )

        assertEquals(state, same.state)
        assertTrue(same.effects.isEmpty())
    }

    @Test
    fun clearRequiresConfirmationAndEmptiesTheList() {
        val state = loaded(rows("a", "b"), nextToken = token("p1"))

        val requested = HistoryReducer.reduce(state, HistoryEvent.RequestClear)
        assertTrue(requested.state.clearConfirmOpen)
        assertTrue(requested.effects.isEmpty(), "opening the sheet writes nothing")

        val confirmed = HistoryReducer.reduce(requested.state, HistoryEvent.ConfirmClear)
        assertIs<HistoryEffect.ClearHistory>(confirmed.effects.single())
        assertTrue(!confirmed.state.clearConfirmOpen)

        val cleared = HistoryReducer.reduce(confirmed.state, HistoryEvent.Cleared)
        assertTrue(cleared.state.items.isEmpty())
        assertNull(cleared.state.nextToken)
        assertEquals(0, cleared.state.totalItems)
        assertNotNull(cleared.state.bannerMessage)
    }

    @Test
    fun removingOneRowDropsItAndAFailureRestoresItInPlace() {
        val state = loaded(rows("a", "b", "c"))

        val requested = HistoryReducer.reduce(state, HistoryEvent.RequestRemove(rowId("b")))
        assertEquals(rowId("b"), requested.state.pendingRemovalId)

        val confirmed = HistoryReducer.reduce(requested.state, HistoryEvent.ConfirmRemove)
        assertEquals(listOf(rowId("a"), rowId("c")), confirmed.state.items.map { it.id })
        assertEquals(2, confirmed.state.totalItems)
        val effect = assertIs<HistoryEffect.RemoveRow>(confirmed.effects.single())
        assertEquals(rowId("b"), effect.row.id)

        val failed = HistoryReducer.reduce(
            confirmed.state,
            HistoryEvent.RemoveFailed(id = rowId("b"), message = "write failed"),
        )
        assertEquals(listOf(rowId("a"), rowId("b"), rowId("c")), failed.state.items.map { it.id })
        assertEquals(3, failed.state.totalItems)
        assertEquals("write failed", failed.state.bannerMessage)
    }

    @Test
    fun removeIsRefusedForARowWithoutAStoredId() {
        val state = loaded(rows("a"), historyIds = mapOf(rowId("a") to 0L))

        val requested = HistoryReducer.reduce(state, HistoryEvent.RequestRemove(rowId("a")))

        assertNull(requested.state.pendingRemovalId, "an unstored row cannot be deleted")
        assertTrue(requested.effects.isEmpty())
    }

    @Test
    fun saveForLaterIsHiddenWithoutARealWriter() {
        val state = loaded(rows("a"))

        val attempted = HistoryReducer.reduce(state, HistoryEvent.SaveForLater(rowId("a")))

        assertNull(attempted.state.savingForLaterId)
        assertTrue(attempted.effects.isEmpty(), "no writer means no effect")
    }

    @Test
    fun saveForLaterWritesOnceAndShowsTheSavedState() {
        val state = loaded(rows("a")).copy(readLaterAvailable = true)

        val saving = HistoryReducer.reduce(state, HistoryEvent.SaveForLater(rowId("a")))
        assertEquals(rowId("a"), saving.state.savingForLaterId)
        assertIs<HistoryEffect.SaveForLater>(saving.effects.single())

        // A second press while the write is in flight must not queue another write.
        val pressedAgain = HistoryReducer.reduce(saving.state, HistoryEvent.SaveForLater(rowId("a")))
        assertTrue(pressedAgain.effects.isEmpty())

        val saved = HistoryReducer.reduce(pressedAgain.state, HistoryEvent.SavedForLater(rowId("a")))
        assertNull(saved.state.savingForLaterId)
        assertTrue(rowId("a") in saved.state.savedForLaterIds)
    }

    @Test
    fun failedSaveForLaterClearsThePendingStateAndReports() {
        val state = loaded(rows("a")).copy(
            readLaterAvailable = true,
            savingForLaterId = rowId("a"),
        )

        val failed = HistoryReducer.reduce(
            state,
            HistoryEvent.SaveForLaterFailed(id = rowId("a"), message = "disk full"),
        )

        assertNull(failed.state.savingForLaterId)
        assertEquals("disk full", failed.state.bannerMessage)
        assertTrue(rowId("a") !in failed.state.savedForLaterIds)
    }

    @Test
    fun openingARowSelectsItAndEmitsTheOpenEffect() {
        val state = loaded(rows("a", "b"))

        val opened = HistoryReducer.reduce(state, HistoryEvent.RowClicked(rowId("b")))

        assertEquals(rowId("b"), opened.state.selectedId)
        val effect = assertIs<HistoryEffect.OpenRow>(opened.effects.single())
        assertEquals(rowId("b"), effect.row.id)
    }

    @Test
    fun loadMoreWithoutATokenDoesNothing() {
        val state = loaded(rows("a"), nextToken = null)

        val loadMore = HistoryReducer.reduce(state, HistoryEvent.LoadMore)

        assertTrue(loadMore.effects.isEmpty())
        assertEquals(HistoryPhase.Ready, loadMore.state.phase)
    }

    // ---- 导出 / 发言 / 浏览记录 ----

    @Test
    fun exportAsksForExactlyTheLoadedRowsAndSaysItIsRunning() {
        val state = loaded(rows("a", "b"))
        val started = HistoryReducer.reduce(state, HistoryEvent.Export)

        assertTrue(started.state.exporting)
        val effect = assertIs<HistoryEffect.Export>(started.effects.single())
        assertEquals(state.items.map { it.id }, effect.rows.map { it.id })

        // A second press while the first write is in flight is ignored.
        assertTrue(HistoryReducer.reduce(started.state, HistoryEvent.Export).effects.isEmpty())

        val done = HistoryReducer.reduce(
            started.state,
            HistoryEvent.Exported("已导出 2 条历史到 /tmp/h.md"),
        )
        assertTrue(!done.state.exporting)
        assertEquals("已导出 2 条历史到 /tmp/h.md", done.state.bannerMessage)
    }

    @Test
    fun exportingAnEmptyListDoesNotClaimAFile() {
        val empty = HistoryReducer.reduce(HistoryState(), HistoryEvent.Loaded(items = emptyList())).state
        val reduction = HistoryReducer.reduce(empty, HistoryEvent.Export)

        assertTrue(reduction.effects.isEmpty())
        assertTrue(!reduction.state.exporting)
        assertEquals("没有可导出的历史", reduction.state.bannerMessage)
    }

    @Test
    fun recentlyVisitedForumsOnlyOpenWhenTheRowIsReal() {
        val channel = HistoryChannel(
            sourceId = "tieba",
            channelId = "4",
            name = "吧",
            visitedAtMs = 10L,
        )
        val state = HistoryReducer.reduce(
            loaded(rows("a")),
            HistoryEvent.ChannelsLoaded(listOf(channel)),
        ).state
        assertEquals(listOf(channel), state.recentChannels)

        val opened = HistoryReducer.reduce(state, HistoryEvent.ChannelClicked("tieba", "4"))
        assertEquals(channel, assertIs<HistoryEffect.OpenChannel>(opened.effects.single()).channel)

        // A click for a channel that is not in the loaded list is a no-op, not a guess.
        val unknown = HistoryReducer.reduce(state, HistoryEvent.ChannelClicked("nmb", "999"))
        assertTrue(unknown.effects.isEmpty())
    }

    @Test
    fun aReplyRowIsRecognisedAs发言AndCarriesItsFloor() {
        val reply = HistoryRow(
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
        rows: List<HistoryRow>,
        nextToken: PageToken? = null,
        filter: HistoryFilter = HistoryFilter.All,
        historyIds: Map<String, Long> = emptyMap(),
    ): HistoryState = HistoryReducer.reduce(
        HistoryState(filter = filter),
        HistoryEvent.Loaded(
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

    private fun rows(vararg ids: String): List<HistoryRow> = ids.mapIndexed { index, id ->
        HistoryRow(
            item = HistoryPost(topic(id), Instant.fromEpochMilliseconds(1_000L - index), 1L),
            title = "Topic $id",
            sourceName = "nmb",
            relativeLabel = "1 小时前",
            absoluteLabel = "2026-12-05 10:00",
            unread = index == 0,
        )
    }

    private fun HistoryRow.withHistoryId(historyId: Long): HistoryRow = copy(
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
    private fun articleRow(id: String): HistoryRow = HistoryRow(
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
