package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Server post windows: initial window, earlier/later edges built from the real id stream, floor
 * jumps, stable merge and the rule that a failed edge never replaces the loaded stream.
 */
class ThreadReducerWindowTest {

    private val op = ThreadPostV2(
        id = "op-1001",
        topicId = "1001",
        kind = PostKindV2.Original,
        floor = 1,
        authorName = "alice",
        body = "op",
    )

    private fun reply(floor: Long, id: String = "p$floor") = ThreadPostV2(
        id = id,
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = floor,
        authorName = "u$floor",
        body = "floor $floor",
    )

    /** Real shape: one stream entry per floor, so `stream[n - 1]` is floor `n`. */
    private val stream: List<String> = listOf("1") + (2L..60L).map { "p$it" }

    private fun state(
        posts: List<ThreadPostV2> = listOf(op, reply(20), reply(21), reply(22)),
        capabilities: SourceCapabilities = PreviewDiscourseCapabilities,
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(capabilities).copy(replyCount = 60),
        dialect = threadDialectV2(capabilities),
        posts = posts,
        phase = ThreadPhaseV2.Ready,
        stream = stream,
        highestFloor = 60,
        serverWindows = true,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT),
        hasNext = true,
        hasPrevious = true,
    )

    private fun window(
        posts: List<ThreadPostV2>,
        stream: List<String> = emptyList(),
        highest: Long = 0,
        reactions: List<String> = emptyList(),
        focus: String? = null,
    ) = ThreadPageDataV2(
        header = previewHeader(PreviewDiscourseCapabilities),
        capabilities = PreviewDiscourseCapabilities,
        posts = posts,
        stream = stream,
        highestPostNumber = highest,
        availableReactions = reactions,
        serverWindows = true,
        focusPostId = focus,
    )

    @Test
    fun initialWindowKeepsTheStreamAndDecidesBothEdges() {
        val loaded = ThreadReducerV2.reduce(
            state(posts = emptyList(), capabilities = PreviewDiscourseCapabilities)
                .copy(stream = emptyList(), serverWindows = false, hasNext = false, hasPrevious = false),
            ThreadEventV2.Loaded(
                window(
                    posts = listOf(op, reply(19), reply(20)),
                    stream = stream,
                    highest = 60,
                    reactions = listOf("heart", "+1"),
                ),
            ),
        )

        assertEquals(stream, loaded.state.stream)
        assertEquals(60L, loaded.state.highestFloor)
        assertEquals(listOf("heart", "+1"), loaded.state.availableReactions)
        assertTrue(loaded.state.serverWindows)
        assertTrue(loaded.state.hasPrevious, "floors 2..18 are not loaded yet")
        assertTrue(loaded.state.hasNext, "floors 21..60 are not loaded yet")
        assertEquals(60L, loaded.state.totalFloors)
    }

    @Test
    fun laterEdgeAsksForTheRealPostIdsAfterTheLastLoadedPost() {
        val loaded = ThreadReducerV2.reduce(
            state().copy(anchorPostId = "p22"),
            ThreadEventV2.LoadNextPage,
        )
        assertEquals(ThreadPageLoadV2.Next, loaded.state.loadingPage)
        val request = loaded.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single().request
        assertTrue(request.window)
        assertEquals((23L..42L).map { "p$it" }, request.postIds)

        val merged = ThreadReducerV2.reduce(
            loaded.state,
            ThreadEventV2.Loaded(
                window(posts = (23L..42L).map { reply(it) }, stream = stream, highest = 60),
                ThreadPageLoadV2.Next,
            ),
        )
        assertEquals(24, merged.state.posts.size)
        assertEquals("op-1001", merged.state.posts.first().id)
        assertEquals("p42", merged.state.posts.last().id)
        assertNull(merged.state.windowError)
        assertTrue(merged.state.hasNext)
    }

    @Test
    fun earlierEdgeAsksForTheIdsBeforeTheFirstLoadedPostAndKeepsTheAnchor() {
        val loaded = ThreadReducerV2.reduce(
            state().copy(anchorPostId = "p20"),
            ThreadEventV2.LoadPreviousPage,
        )
        val request = loaded.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single().request
        // Floor 1 is the OP and is never part of the reply window, so the slice starts at p2.
        assertEquals((2L..19L).map { "p$it" }, request.postIds)

        val merged = ThreadReducerV2.reduce(
            loaded.state,
            ThreadEventV2.Loaded(
                window(posts = (2L..19L).map { reply(it) }, stream = stream, highest = 60),
                ThreadPageLoadV2.Previous,
            ),
        )
        assertEquals(
            ThreadEffectV2.ScrollToPost("p20", highlight = false),
            merged.effects.filterIsInstance<ThreadEffectV2.ScrollToPost>().single(),
        )
        assertEquals(1, merged.state.scrollRequest?.nonce)
        assertEquals("p2", merged.state.posts[1].id)
        assertFalse(merged.state.hasPrevious, "floor 1 was reached")
    }

    @Test
    fun floorJumpRequestsTheServerWindowAndFocusesTheResolvedPost() {
        val reduction = ThreadReducerV2.reduce(
            state().copy(jumpDialogOpen = true, jumpInput = "45"),
            ThreadEventV2.SubmitJump,
        )
        assertEquals(45L, reduction.state.pendingFocusFloor)
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Jump, load.mode)
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 45L), load.request.jump)
        assertTrue(load.request.postIds.isEmpty())

        val jumped = ThreadReducerV2.reduce(
            reduction.state,
            ThreadEventV2.Loaded(
                window(
                    posts = (43L..47L).map { reply(it) },
                    stream = stream,
                    highest = 60,
                    focus = "p45",
                ),
                ThreadPageLoadV2.Jump,
            ),
        )
        assertEquals("p45", jumped.state.focusPostId)
        assertEquals("p45", jumped.state.scrollRequest?.postId)
        assertNull(jumped.state.pendingFocusFloor)
        // The OP survives a window that does not contain post #1: bookmark/poll stay addressable.
        assertEquals("op-1001", jumped.state.posts.first().id)
        assertEquals(6, jumped.state.posts.size)
    }

    @Test
    fun jumpToAnAlreadyLoadedFloorOnlyScrolls() {
        val reduction = ThreadReducerV2.reduce(
            state().copy(jumpDialogOpen = true, jumpInput = "#21"),
            ThreadEventV2.SubmitJump,
        )
        assertTrue(reduction.effects.none { it is ThreadEffectV2.LoadPage })
        assertEquals("p21", reduction.state.focusPostId)
        assertEquals(1, reduction.state.scrollRequest?.nonce)
    }

    @Test
    fun firstUnreadJumpResolvesAnUnloadedPostThroughTheStream() {
        val state = state().copy(
            firstUnreadPostId = "p50",
            posts = listOf(op, reply(20)),
        )
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.JumpToFirstUnread)
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Jump, load.mode)
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 50L), load.request.jump)
        assertEquals(50L, reduction.state.pendingFocusFloor)
    }

    @Test
    fun aFailedEdgeKeepsTheLoadedHeaderAndPostsAndOffersRetry() {
        val before = state()
        val failed = ThreadReducerV2.reduce(
            before,
            ThreadEventV2.LoadFailed("网络中断", ThreadPageLoadV2.Next),
        )
        assertEquals(before.posts, failed.state.posts)
        assertEquals(before.header, failed.state.header)
        assertEquals(ThreadPhaseV2.Ready, failed.state.phase)
        assertNull(failed.state.loadingPage)
        assertEquals(false, failed.state.windowError?.earlier)
        assertTrue(failed.state.pageErrors.isEmpty(), "window failures are not page failures")

        val retried = ThreadReducerV2.reduce(failed.state, ThreadEventV2.RetryWindow(earlier = false))
        assertNull(retried.state.windowError)
        val request = retried.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single().request
        assertEquals((23L..42L).map { "p$it" }, request.postIds)
    }

    @Test
    fun appendingALaterWindowNeverScrollsAwayFromTheReader() {
        val focused = state(posts = listOf(op, reply(20))).copy(focusPostId = "p20")
        val appended = ThreadReducerV2.reduce(
            focused,
            ThreadEventV2.Loaded(
                window(posts = (21L..22L).map { reply(it) }, stream = stream, highest = 60),
                ThreadPageLoadV2.Next,
            ),
        )
        assertTrue(appended.effects.none { it is ThreadEffectV2.ScrollToPost })
        assertNull(appended.state.scrollRequest)
        assertEquals("p20", appended.state.focusPostId)
    }

    @Test
    fun suggestedTopicsSurviveAWindowThatCannotCarryThem() {
        val suggested = listOf(
            ThreadSuggestedTopicV2(topicId = "9001", title = "推荐 A", replyCount = 12),
            ThreadSuggestedTopicV2(topicId = "9002", title = "推荐 B"),
        )
        val first = ThreadReducerV2.reduce(
            state(posts = emptyList(), capabilities = PreviewDiscourseCapabilities)
                .copy(stream = emptyList(), serverWindows = false, hasNext = false, hasPrevious = false),
            ThreadEventV2.Loaded(
                window(posts = listOf(op, reply(19)), stream = stream, highest = 60)
                    .copy(suggestedTopics = suggested),
            ),
        )
        assertEquals(suggested, first.state.suggestedTopics)

        // A later posts window never carries 相关话题 (the server only sends them for the
        // topic-level request), so the footer must not disappear while the reader scrolls.
        val appended = ThreadReducerV2.reduce(
            first.state,
            ThreadEventV2.Loaded(
                window(posts = (20L..21L).map { reply(it) }, stream = stream, highest = 60),
                ThreadPageLoadV2.Next,
            ),
        )
        assertEquals(suggested, appended.state.suggestedTopics)
    }

    @Test
    fun mergeIsStableByIdAndKeepsServerCopies() {
        val stale = reply(21).copy(body = "stale", likeCount = 0)
        val fresh = reply(21).copy(body = "fresh", likeCount = 7)
        val merged = ThreadReducerV2.reduce(
            state(posts = listOf(op, reply(20), stale)),
            ThreadEventV2.Loaded(
                window(posts = listOf(fresh, reply(22)), stream = stream, highest = 60),
                ThreadPageLoadV2.Next,
            ),
        )
        assertEquals(4, merged.state.posts.size)
        assertEquals(1, merged.state.posts.count { it.id == "p21" })
        assertEquals("fresh", merged.state.post("p21")?.body)
        assertEquals(7L, merged.state.post("p21")?.likeCount)
        assertEquals(listOf(1L, 20L, 21L, 22L), merged.state.posts.mapNotNull { it.floor })
    }
}
