package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.PostIdentityV2
import ai.saniou.thread.v2.dialect.ReplyNestingV2
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadReducerV2Test {

    private fun state(
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        posts: List<ThreadPostV2> = previewPosts(),
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(capabilities),
        dialect = threadDialectV2(capabilities),
        posts = posts,
        phase = ThreadPhaseV2.Ready,
        pageIndex = 1,
        totalPages = 3,
        totalItems = 200,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
        hasNext = true,
        firstUnreadPostId = posts.getOrNull(1)?.id,
    )

    private fun page(
        posts: List<ThreadPostV2>,
        page: Int? = 1,
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        hasNext: Boolean = false,
        hasPrevious: Boolean = false,
        firstUnread: String? = null,
    ): ThreadPageDataV2 = ThreadPageDataV2(
        header = previewHeader(capabilities),
        capabilities = capabilities,
        posts = posts,
        pageIndex = page,
        totalPages = 3,
        nextToken = if (hasNext) PageToken("next-$page") else null,
        previousToken = if (hasPrevious) PageToken("previous-$page") else null,
        hasNext = hasNext,
        hasPrevious = hasPrevious,
        firstUnreadPostId = firstUnread,
        jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
    )

    @Test
    fun dialectIsDerivedFromCapabilities() {
        val tieba = threadDialectV2(PreviewTiebaCapabilities)
        assertEquals(PostIdentityV2.Floor, tieba.identity)
        assertEquals(ReplyNestingV2.OneLevel, tieba.nesting)
        assertTrue(tieba.supportsPoOnly)
        assertTrue(tieba.supportsJump)

        val discourse = threadDialectV2(PreviewDiscourseCapabilities)
        assertEquals(PostIdentityV2.PostNumber, discourse.identity)
        assertEquals(ReplyNestingV2.Tree, discourse.nesting)
        assertEquals(3, discourse.maxNestingDepth)
    }

    @Test
    fun poOnlyAndReverseAreCapabilityGatedAndReload() {
        val plain = state(SourceCapabilities(supportsPagination = true, supportsReplies = true))
        val ignored = ThreadReducerV2.reduce(plain, ThreadEventV2.TogglePoOnly)
        assertFalse(ignored.state.poOnly)
        assertTrue(ignored.effects.isEmpty())

        val tieba = state()
        val po = ThreadReducerV2.reduce(tieba, ThreadEventV2.TogglePoOnly)
        assertTrue(po.state.poOnly)
        assertTrue(po.state.posts.isEmpty())
        val poLoad = po.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Refresh, poLoad.mode)
        assertTrue(poLoad.request.poOnly)

        val reverse = ThreadReducerV2.reduce(tieba, ThreadEventV2.ToggleReverse)
        assertTrue(reverse.state.reverse)
        assertEquals("以下为最新回复", reverse.state.reverseMarker)
        assertTrue(reverse.effects.any { it is ThreadEffectV2.LoadPage })
    }

    @Test
    fun firstUnreadJumpsWhenLoadedAndNotifiesOtherwise() {
        val state = state()
        val target = state.firstUnreadPostId
        assertNotNull(target)

        val jumped = ThreadReducerV2.reduce(state, ThreadEventV2.JumpToFirstUnread)
        assertEquals(target, jumped.state.focusPostId)
        assertEquals(target, jumped.state.highlightPostId)
        assertEquals(
            ThreadEffectV2.ScrollToPost(target),
            jumped.effects.filterIsInstance<ThreadEffectV2.ScrollToPost>().single(),
        )

        val none = ThreadReducerV2.reduce(state.copy(firstUnreadPostId = null), ThreadEventV2.JumpToFirstUnread)
        assertTrue(none.effects.filterIsInstance<ThreadEffectV2.Notify>().isNotEmpty())
    }

    @Test
    fun jumpToFloorValidatesInputAndScrollsToLoadedFloor() {
        val state = state()
        val invalid = ThreadReducerV2.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "abc"),
            ThreadEventV2.SubmitJump,
        )
        assertEquals("请输入楼层数字", invalid.state.jumpError)

        val tooHigh = ThreadReducerV2.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "9999"),
            ThreadEventV2.SubmitJump,
        )
        assertTrue(tooHigh.state.jumpError!!.contains("超出范围"))

        val target = state.posts[1]
        val loaded = ThreadReducerV2.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "#${target.floor}"),
            ThreadEventV2.SubmitJump,
        )
        assertFalse(loaded.state.jumpDialogOpen)
        assertEquals(target.id, loaded.state.focusPostId)
        assertTrue(loaded.effects.any { it is ThreadEffectV2.ScrollToPost })

        val rail = ThreadReducerV2.reduce(state, ThreadEventV2.JumpToFloor("${target.floor}"))
        assertEquals(target.id, rail.state.focusPostId)
    }

    @Test
    fun jumpToUnloadedFloorRequestsTheComputedPageAndFocusesAfterLoad() {
        val state = state().let { it.copy(header = it.header!!.copy(replyCount = 200)) }
        val reduction = ThreadReducerV2.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "90"),
            ThreadEventV2.SubmitJump,
        )
        assertEquals(90L, reduction.state.pendingFocusFloor)
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Jump, load.mode)
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 90L), load.request.jump)
        assertEquals(null, load.request.token)

        val target = ThreadPostV2(
            id = "r90",
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = 90,
            authorName = "dave",
            body = "第 90 楼",
        )
        val loaded = ThreadReducerV2.reduce(
            reduction.state,
            ThreadEventV2.Loaded(page(listOf(target), page = 3), ThreadPageLoadV2.Jump),
        )
        assertEquals("r90", loaded.state.focusPostId)
        assertEquals(null, loaded.state.pendingFocusFloor)
        assertTrue(loaded.effects.any { it == ThreadEffectV2.ScrollToPost("r90") })
    }

    @Test
    fun exactJumpFocusesTheRowResolvedByTheSource() {
        val state = state().copy(
            jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT),
            jumpDialogOpen = true,
            jumpInput = "45",
        )
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SubmitJump)
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 45L), load.request.jump)

        val target = ThreadPostV2(
            id = "p45",
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = 45,
            authorName = "dave",
            body = "第 45 楼",
        )
        val loaded = ThreadReducerV2.reduce(
            reduction.state,
            ThreadEventV2.Loaded(
                page(listOf(target), page = 3, hasNext = true).copy(focusPostId = target.id),
                ThreadPageLoadV2.Jump,
            ),
        )

        assertEquals(target.id, loaded.state.focusPostId)
        assertNull(loaded.state.pendingFocusFloor)
        assertTrue(loaded.effects.contains(ThreadEffectV2.ScrollToPost(target.id)))
    }

    @Test
    fun nearestPageJumpSaysHonestlyWhenTheFloorIsNotOnTheLandingPage() {
        val state = state().copy(
            jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
            jumpDialogOpen = true,
            jumpInput = "45",
        )
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SubmitJump)
        val landed = ThreadReducerV2.reduce(
            reduction.state,
            ThreadEventV2.Loaded(page(listOf(state.posts[2]), page = 2), ThreadPageLoadV2.Jump),
        )

        assertNull(landed.state.focusPostId)
        assertNull(landed.state.pendingFocusFloor)
        val notice = landed.effects.filterIsInstance<ThreadEffectV2.Notify>().single()
        assertTrue(notice.message.contains("第 2 页"))
        assertTrue(notice.message.contains("#45"))
    }

    @Test
    fun pageSliceWithoutRowTotalDoesNotTreatHighestLoadedFloorAsTheEnd() {
        val withoutTotal = ThreadStateV2(
            header = previewHeader(PreviewTiebaCapabilities),
            dialect = threadDialectV2(PreviewTiebaCapabilities),
            posts = listOf(
                ThreadPostV2(
                    id = "p30",
                    topicId = "1001",
                    kind = PostKindV2.Reply,
                    floor = 30,
                    authorName = "b",
                    body = "reply",
                ),
            ),
            phase = ThreadPhaseV2.Ready,
            pageIndex = 1,
            totalPages = 13,
            highestFloor = 30,
            jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
        )

        assertNull(withoutTotal.totalFloors)

        val jump = ThreadReducerV2.reduce(
            withoutTotal.copy(jumpDialogOpen = true, jumpInput = "385"),
            ThreadEventV2.SubmitJump,
        )
        assertNull(jump.state.jumpError)
        assertEquals(385L, jump.state.pendingFocusFloor)
        val load = jump.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 385L), load.request.jump)
    }

    @Test
    fun lastPageWithoutATokenDoesNotFabricateNext() {
        val state = state().copy(
            posts = listOf(previewPosts()[1]),
            pageIndex = 1,
            nextToken = PageToken("last"),
            hasNext = true,
        )
        val last = page(listOf(previewPosts()[2]), page = 2, hasNext = false)

        val loaded = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.Loaded(last, ThreadPageLoadV2.Next),
        )

        assertEquals(2, loaded.state.posts.size)
        assertNull(loaded.state.nextToken)
        assertFalse(loaded.state.hasNext)
        assertEquals(2, loaded.state.pageIndex)
    }

    @Test
    fun staleAppendTokenRestartsAtTheFirstPage() {
        val state = state().copy(
            posts = listOf(previewPosts()[1]),
            pageIndex = 2,
            nextToken = PageToken("stale"),
            hasNext = true,
            phase = ThreadPhaseV2.Ready,
        )

        val reduction = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.LoadFailed("stale token", ThreadPageLoadV2.Next, staleToken = true),
        )

        assertTrue(reduction.state.posts.isEmpty())
        assertNull(reduction.state.nextToken)
        assertEquals(ThreadPhaseV2.Loading, reduction.state.phase)
        val load = reduction.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(ThreadPageLoadV2.Refresh, load.mode)
        assertNull(load.request.token)
    }

    @Test
    fun blockAuthorReportsWhetherTheLocalRuleWasWritten() {
        val state = state()
        val post = state.posts[1]

        val requested = ThreadReducerV2.reduce(state, ThreadEventV2.BlockAuthor(post.id))
        val effect = requested.effects.filterIsInstance<ThreadEffectV2.BlockAuthor>().single()
        assertEquals(post.authorId, effect.authorId)
        assertEquals(post.authorName, effect.authorName)
        assertNull(requested.state.menuPostId)

        val done = ThreadReducerV2.reduce(
            requested.state,
            ThreadEventV2.BlockAuthorSucceeded(authorId = post.authorId, authorName = post.authorName),
        )
        val notice = done.effects.filterIsInstance<ThreadEffectV2.Notify>().single()
        assertTrue(notice.message.contains(post.authorName))

        val failed = ThreadReducerV2.reduce(
            requested.state,
            ThreadEventV2.BlockAuthorFailed("磁盘已满"),
        )
        assertEquals("磁盘已满", failed.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message)
    }

    @Test
    fun blockedRepliesAccumulateAcrossPagesButResetOnRefresh() {
        val state = state()
        val first = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.Loaded(page(blocked = 2), ThreadPageLoadV2.Next),
        )
        assertEquals(2, first.state.blockedCount)

        val second = ThreadReducerV2.reduce(
            first.state,
            ThreadEventV2.Loaded(page(blocked = 3), ThreadPageLoadV2.Next),
        )
        assertEquals(5, second.state.blockedCount)

        val refreshed = ThreadReducerV2.reduce(
            second.state,
            ThreadEventV2.Loaded(page(blocked = 1), ThreadPageLoadV2.Refresh),
        )
        assertEquals(1, refreshed.state.blockedCount)
    }

    private fun page(blocked: Int): ThreadPageDataV2 = ThreadPageDataV2(
        header = previewHeader(PreviewTiebaCapabilities),
        capabilities = PreviewTiebaCapabilities,
        posts = emptyList(),
        blockedCount = blocked,
    )

    @Test
    fun likeIsOptimisticAndRollsBackOnFailure() {
        val state = state()
        val post = state.posts[1]
        val liked = ThreadReducerV2.reduce(state, ThreadEventV2.ToggleLike(post.id))

        assertTrue(liked.state.post(post.id)!!.liked)
        assertEquals(post.likeCount + 1, liked.state.post(post.id)!!.likeCount)
        assertTrue(liked.effects.any { it is ThreadEffectV2.SetLike })

        val failed = ThreadReducerV2.reduce(liked.state, ThreadEventV2.LikeFailed(post.id))
        assertFalse(failed.state.post(post.id)!!.liked)
        assertEquals(post.likeCount, failed.state.post(post.id)!!.likeCount)
        assertTrue(failed.effects.any { it is ThreadEffectV2.Notify })
    }

    @Test
    fun saveIsOptimisticAndRollsBackOnFailure() {
        val state = state()
        val post = state.posts[2]
        val saved = ThreadReducerV2.reduce(state, ThreadEventV2.ToggleSaved(post.id))
        assertTrue(saved.state.post(post.id)!!.saved)
        assertTrue(saved.effects.any { it is ThreadEffectV2.SetSaved })

        val failed = ThreadReducerV2.reduce(saved.state, ThreadEventV2.SaveFailed(post.id))
        assertFalse(failed.state.post(post.id)!!.saved)
    }

    @Test
    fun composerRequiresTextAndRespectsLockAndLimit() {
        val state = state()
        val empty = ThreadReducerV2.reduce(state, ThreadEventV2.SendReply)
        assertTrue(empty.effects.isEmpty())
        assertFalse(empty.state.composer.sending)

        val typed = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.DraftChanged("hello"),
        )
        assertTrue(typed.effects.any { it is ThreadEffectV2.SaveDraft })

        val sent = ThreadReducerV2.reduce(typed.state, ThreadEventV2.SendReply)
        assertTrue(sent.state.composer.sending)
        val draft = sent.effects.filterIsInstance<ThreadEffectV2.SendReply>().single()
        assertEquals("hello", draft.draft.text)

        val locked = typed.state.copy(header = typed.state.header!!.copy(locked = true))
        val blocked = ThreadReducerV2.reduce(locked, ThreadEventV2.SendReply)
        assertTrue(blocked.effects.isEmpty())
    }

    @Test
    fun sendSuccessAppendsTheNewPostAndClearsTheComposer() {
        val state = state().copy(composer = ComposerStateV2(expanded = true, text = "hello"))
        val reply = ThreadPostV2(
            id = "r-new",
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = 25,
            authorName = "me",
            body = "hello",
        )
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SendSucceeded(reply))

        assertEquals("r-new", reduction.state.posts.last().id)
        assertEquals("", reduction.state.composer.text)
        assertFalse(reduction.state.composer.expanded)
        assertFalse(reduction.state.composer.sending)
        assertTrue(reduction.effects.any { it is ThreadEffectV2.Notify })
    }

    @Test
    fun sendFailureKeepsTheDraftAndShowsTheError() {
        val state = state().copy(composer = ComposerStateV2(expanded = true, text = "hello", sending = true))
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SendFailed("网络错误"))

        assertEquals("hello", reduction.state.composer.text)
        assertFalse(reduction.state.composer.sending)
        assertEquals("网络错误", reduction.state.composer.error)
    }

    @Test
    fun nestedPreviewIsCappedThenExpandsAndHonorsDepth() {
        val deep = ThreadPostV2(
            id = "r-deep",
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = 5,
            authorName = "bob",
            nestedTotal = 5,
            nestedReplies = listOf(
                ThreadNestedReplyV2("n1", "a", "1", depth = 0),
                ThreadNestedReplyV2("n2", "b", "2", depth = 1),
                ThreadNestedReplyV2("n3", "c", "3", depth = 2),
                ThreadNestedReplyV2("n4", "d", "4", depth = 3),
                ThreadNestedReplyV2("n5", "e", "5", depth = 4),
            ),
        )
        val state = state(posts = listOf(deep))

        assertEquals(2, state.visibleNested(deep).size)
        assertTrue(state.hasMoreNested(deep))
        assertTrue(state.hasContinuation(deep))

        val expanded = ThreadReducerV2.reduce(state, ThreadEventV2.ToggleNested(deep.id)).state
        // OneLevel caps depth at 1, so only the first two nested rows survive.
        assertEquals(listOf("n1", "n2"), expanded.visibleNested(deep).map { it.id })
        assertFalse(expanded.hasMoreNested(deep))

        val treeState = ThreadReducerV2.reduce(
            state(capabilities = PreviewDiscourseCapabilities, posts = listOf(deep)),
            ThreadEventV2.ToggleNested(deep.id),
        ).state
        assertEquals(listOf("n1", "n2", "n3", "n4"), treeState.visibleNested(deep).map { it.id })
    }

    private fun nestedParent(total: Int, preview: Int = 2) = ThreadPostV2(
        id = "r-nested",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 7,
        authorName = "bob",
        nestedTotal = total,
        nestedReplies = List(preview) { ThreadNestedReplyV2("p$it", "a", "preview $it") },
    )

    private fun nested(id: String) = ThreadNestedReplyV2(id, "a", "server $id")

    @Test
    fun loadingNestedRepliesAsksTheServerForTheFirstPageWithoutACursor() {
        val post = nestedParent(total = 40)
        val state = state(posts = listOf(post))

        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.LoadNestedReplies(post.id))

        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedReplies>().single()
        assertEquals("1001", effect.topicId)
        assertEquals(post.id, effect.postId)
        assertNull(effect.cursor, "the preview is not a page, so the first request starts at the beginning")
        assertFalse(effect.append)
        assertTrue(reduction.state.nestedLoading(post.id))
    }

    @Test
    fun aSecondRequestWhileTheFirstIsInFlightIsIgnored() {
        val post = nestedParent(total = 40)
        val loading = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.LoadNestedReplies(post.id),
        ).state

        val again = ThreadReducerV2.reduce(loading, ThreadEventV2.LoadNestedReplies(post.id))

        assertTrue(again.effects.isEmpty(), "a double click must not issue two requests for one parent")
    }

    @Test
    fun theServerPageReplacesThePreviewInsteadOfStackingOnIt() {
        val post = nestedParent(total = 40)
        val reduction = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPageV2(
                    replies = listOf(nested("s1"), nested("s2"), nested("s3")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        )

        // Preview rows are the head of page 1; keeping both would duplicate rows.
        assertEquals(listOf("s1", "s2", "s3"), reduction.state.visibleNested(post).map { it.id })
        assertFalse(reduction.state.nestedLoading(post.id))
        assertEquals("subcomment:page:2", reduction.state.nestedPage(post.id)?.nextCursor)
        assertTrue(reduction.state.canLoadMoreNested(post))
    }

    @Test
    fun appendingAServerPageKeepsTheEarlierRowsAndDropsRepeats() {
        val post = nestedParent(total = 40)
        val first = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPageV2(
                    replies = listOf(nested("s1"), nested("s2")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        ).state

        val second = ThreadReducerV2.reduce(
            first,
            ThreadEventV2.NestedRepliesLoaded(
                postId = post.id,
                // The server repeats s2 across the page boundary when a reply arrived meanwhile.
                page = NestedRepliesPageV2(
                    replies = listOf(nested("s2"), nested("s3")),
                    nextCursor = null,
                ),
                append = true,
            ),
        )

        assertEquals(listOf("s1", "s2", "s3"), second.state.visibleNested(post).map { it.id })
        assertNull(second.state.nestedPage(post.id)?.nextCursor)
        assertFalse(second.state.canLoadMoreNested(post), "no server cursor means the list ended")
    }

    @Test
    fun appendingAsksTheServerWithTheCursorItReported() {
        val post = nestedParent(total = 40)
        val loaded = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPageV2(
                    replies = listOf(nested("s1")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        ).state

        val reduction = ThreadReducerV2.reduce(loaded, ThreadEventV2.LoadNestedReplies(post.id))

        val effect = reduction.effects.filterIsInstance<ThreadEffectV2.LoadNestedReplies>().single()
        assertEquals("subcomment:page:2", effect.cursor)
        assertTrue(effect.append)
    }

    @Test
    fun aFailedNestedPageKeepsWhatWasAlreadyReadAndOffersRetry() {
        val post = nestedParent(total = 40)
        val loaded = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPageV2(
                    replies = listOf(nested("s1")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        ).state

        val failed = ThreadReducerV2.reduce(
            loaded,
            ThreadEventV2.NestedRepliesFailed(post.id, "网络错误"),
        ).state

        assertEquals(listOf("s1"), failed.visibleNested(post).map { it.id })
        assertEquals("网络错误", failed.nestedError(post.id))
        assertFalse(failed.nestedLoading(post.id))
        assertFalse(failed.canLoadMoreNested(post), "a failed page must be retried, not silently re-requested")

        val retry = ThreadReducerV2.reduce(failed, ThreadEventV2.LoadNestedReplies(post.id))
        assertTrue(retry.effects.filterIsInstance<ThreadEffectV2.LoadNestedReplies>().isNotEmpty())
    }

    @Test
    fun aFailedFirstPageKeepsThePreviewReachable() {
        val post = nestedParent(total = 40)
        val failed = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.NestedRepliesFailed(post.id, "该来源未接入楼中楼"),
        ).state

        // The inline preview is still there, so the reader keeps a way to read it.
        assertEquals(listOf("p0", "p1"), failed.visibleNested(post).map { it.id })
        assertTrue(failed.hasMoreNested(post))
    }

    @Test
    fun serverNestedRowsStillHonorTheDialectDepthCap() {
        val post = nestedParent(total = 40)
        val deep = listOf(
            ThreadNestedReplyV2("s1", "a", "one", depth = 0),
            ThreadNestedReplyV2("s2", "a", "two", depth = 2),
        )
        val state = ThreadReducerV2.reduce(
            state(posts = listOf(post)),
            ThreadEventV2.NestedRepliesLoaded(post.id, NestedRepliesPageV2(replies = deep)),
        ).state

        // Tieba (OneLevel) caps at depth 1.
        assertEquals(listOf("s1"), state.visibleNested(post).map { it.id })
    }

    @Test
    fun previousPagePrependsDedupesAndKeepsTheAnchor() {
        val state = state().copy(
            anchorPostId = "r2",
            pageIndex = 2,
            previousToken = PageToken("previous"),
            hasPrevious = true,
        )
        val older = ThreadPostV2(
            id = "r1",
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = 1,
            authorName = "older",
            body = "older",
        )
        val reduction = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.Loaded(page(listOf(older, state.posts[1]), page = 1, hasPrevious = true), ThreadPageLoadV2.Previous),
        )

        assertEquals(PostKindV2.Original, reduction.state.posts.first().kind)
        assertEquals("r1", reduction.state.posts[1].id)
        assertEquals(1, reduction.state.posts.count { it.id == state.posts[1].id })
        assertEquals(
            ThreadEffectV2.ScrollToPost("r2", highlight = false),
            reduction.effects.filterIsInstance<ThreadEffectV2.ScrollToPost>().single(),
        )
    }

    @Test
    fun nextPageAppendDedupesAndStopsWhenNoMore() {
        val state = state().copy(pageIndex = 1, nextToken = PageToken("next"), hasNext = true)
        val newer = state.posts.first().copy(id = "r4", floor = 4, kind = PostKindV2.Reply)
        val reduction = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.Loaded(page(listOf(state.posts.first(), newer), page = 2, hasNext = false), ThreadPageLoadV2.Next),
        )

        assertEquals(state.posts.size + 1, reduction.state.posts.size)
        assertFalse(reduction.state.hasNext)
        assertEquals(2, reduction.state.pageIndex)
    }

    @Test
    fun pageAppendOrdersRepliesByFloorForTheChosenDirection() {
        fun post(id: String, floor: Long) = ThreadPostV2(
            id = id,
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = floor,
            authorName = id,
            body = id,
        )
        val original = previewPosts().first()
        val outOfOrder = listOf(
            post("floor-96", 96),
            post("floor-97", 97),
        )

        val descending = ThreadReducerV2.reduce(
            state().copy(posts = listOf(original, post("floor-37", 37), post("floor-36", 36)), reverse = true),
            ThreadEventV2.Loaded(page(outOfOrder, page = 2, hasNext = false), ThreadPageLoadV2.Next),
        )
        assertEquals(
            listOf(1L, 97L, 96L, 37L, 36L),
            descending.state.posts.map { it.floor },
        )

        val ascending = ThreadReducerV2.reduce(
            state().copy(posts = listOf(original, post("floor-37", 37), post("floor-36", 36))),
            ThreadEventV2.Loaded(page(outOfOrder, page = 2, hasNext = false), ThreadPageLoadV2.Next),
        )
        assertEquals(
            listOf(1L, 36L, 37L, 96L, 97L),
            ascending.state.posts.map { it.floor },
        )
    }

    @Test
    fun pageFailureIsInsertedAtItsPageAndCanBeRetried() {
        val state = state().copy(pageIndex = 1, nextToken = PageToken("next"), hasNext = true)
        val failed = ThreadReducerV2.reduce(
            state,
            ThreadEventV2.LoadFailed("第 2 页失败", ThreadPageLoadV2.Next),
        )
        assertEquals(1, failed.state.pageErrors.size)
        assertEquals(2, failed.state.pageErrors.single().page)

        val retried = ThreadReducerV2.reduce(failed.state, ThreadEventV2.RetryPage(2))
        assertTrue(retried.state.pageErrors.isEmpty())
        val load = retried.effects.filterIsInstance<ThreadEffectV2.LoadPage>().single()
        assertEquals(PageToken("next"), load.request.token)
    }

    @Test
    fun lockedThreadCannotStartReply() {
        val locked = state().copy(header = state().header!!.copy(locked = true))
        val reduction = ThreadReducerV2.reduce(locked, ThreadEventV2.StartReply)
        assertFalse(reduction.state.composer.expanded)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun deleteRequiresPermissionThenConfirmation() {
        val post = previewPosts()[2].copy(canDelete = true)
        val state = state(posts = listOf(post))
        val requested = ThreadReducerV2.reduce(state, ThreadEventV2.RequestDeletePost(post.id))
        assertEquals(post.id, requested.state.deleteTargetPostId)

        val confirmed = ThreadReducerV2.reduce(requested.state, ThreadEventV2.ConfirmDeletePost(post.id))
        assertTrue(confirmed.effects.any { it is ThreadEffectV2.DeletePost })

        val settled = ThreadReducerV2.reduce(confirmed.state, ThreadEventV2.DeleteSettled(post.id))
        assertTrue(settled.state.posts.isEmpty())
    }

    @Test
    fun aStoredReplyDraftFillsOnlyABlankComposer() {
        val topicId = state().header!!.topicId
        val restored = ThreadReducerV2.reduce(
            state(),
            ThreadEventV2.DraftLoaded(topicId, "上次没发出去"),
        ).state

        assertEquals("上次没发出去", restored.composer.text)
        assertEquals(DraftStatusV2.Saved, restored.composer.draftStatus)

        val typed = state().copy(composer = ComposerStateV2(text = "我正在回复"))
        val untouched = ThreadReducerV2.reduce(
            typed,
            ThreadEventV2.DraftLoaded(topicId, "旧草稿"),
        ).state

        assertEquals("我正在回复", untouched.composer.text)
    }

    @Test
    fun aDraftForAnotherTopicIsIgnored() {
        val before = state()
        val reduction = ThreadReducerV2.reduce(
            before,
            ThreadEventV2.DraftLoaded("another-topic", "不属于这里"),
        )

        assertEquals(before, reduction.state)
    }

    @Test
    fun composerStatusReflectsSaveAndFailure() {
        val typed = ThreadReducerV2.reduce(state(), ThreadEventV2.DraftChanged("hello")).state
        assertEquals(DraftStatusV2.Saving, typed.composer.draftStatus)

        val saved = ThreadReducerV2.reduce(typed, ThreadEventV2.DraftPersisted).state
        assertEquals(DraftStatusV2.Saved, saved.composer.draftStatus)

        val failed = ThreadReducerV2.reduce(saved, ThreadEventV2.DraftSaveFailed).state
        assertEquals(DraftStatusV2.Failed, failed.composer.draftStatus)
        assertEquals("hello", failed.composer.text)
    }

    @Test
    fun anAttachmentIsPickedRemovedAndCarriedIntoTheReply() {
        val attachment = PostAttachment("pic.png", byteArrayOf(1), "image/png")
        val picked = ThreadReducerV2.reduce(
            state().copy(composer = ComposerStateV2(expanded = true, text = "看图")),
            ThreadEventV2.AttachmentPicked(attachment),
        ).state
        assertEquals(attachment, picked.composer.attachment)

        val open = ThreadReducerV2.reduce(picked, ThreadEventV2.OpenAttachments)
        assertEquals(listOf(ThreadEffectV2.PickAttachment), open.effects)

        val sent = ThreadReducerV2.reduce(picked, ThreadEventV2.SendReply)
        val draft = sent.effects.filterIsInstance<ThreadEffectV2.SendReply>().single()
        assertEquals(attachment, draft.draft.attachment)

        val removed = ThreadReducerV2.reduce(picked, ThreadEventV2.AttachmentRemoved).state
        assertEquals(null, removed.composer.attachment)
    }

    @Test
    fun anImageOnlyReplyIsSendable() {
        val imageOnly = state().copy(
            composer = ComposerStateV2(
                expanded = true,
                attachment = PostAttachment("pic.png", byteArrayOf(1), "image/png"),
            ),
        )

        val reduction = ThreadReducerV2.reduce(imageOnly, ThreadEventV2.SendReply)

        assertTrue(reduction.effects.any { it is ThreadEffectV2.SendReply })
        assertTrue(reduction.state.composer.sending)
    }

    private fun deletedFloor() = ThreadPostV2(
        id = "p9",
        topicId = "1001",
        kind = PostKindV2.Reply,
        floor = 9,
        authorName = "alice",
        body = "gone",
        isDeleted = true,
        canRecover = true,
    )

    @Test
    fun aDeletedFloorOffersRecoverAndClearsTheFlagWhenTheServerAccepts() {
        val base = state(posts = previewPosts() + deletedFloor())
        val requested = ThreadReducerV2.reduce(base, ThreadEventV2.RecoverPost("p9"))

        assertEquals(setOf("p9"), requested.state.recoveringPostIds)
        assertEquals(
            ThreadEffectV2.RecoverPost("p9"),
            requested.effects.filterIsInstance<ThreadEffectV2.RecoverPost>().single(),
        )

        val settled = ThreadReducerV2.reduce(
            requested.state,
            ThreadEventV2.RecoverSettled("p9"),
        )
        assertTrue(settled.state.recoveringPostIds.isEmpty())
        val restored = settled.state.post("p9")
        assertFalse(restored!!.isDeleted)
        assertFalse(restored.canRecover, "a restored floor cannot be restored twice")
    }

    @Test
    fun aFailedRecoverKeepsTheFloorDeleted() {
        val base = state(posts = previewPosts() + deletedFloor())
        val requested = ThreadReducerV2.reduce(base, ThreadEventV2.RecoverPost("p9"))
        val failed = ThreadReducerV2.reduce(
            requested.state,
            ThreadEventV2.RecoverSettled("p9", "没有权限"),
        )

        assertTrue(failed.state.recoveringPostIds.isEmpty())
        assertTrue(failed.state.post("p9")!!.isDeleted)
        assertEquals("没有权限", failed.effects.filterIsInstance<ThreadEffectV2.Notify>().single().message)
    }

    @Test
    fun recoverIsRefusedForAFloorTheServerDidNotMarkRecoverable() {
        val plain = deletedFloor().copy(canRecover = false)
        val reduction = ThreadReducerV2.reduce(
            state(posts = previewPosts() + plain),
            ThreadEventV2.RecoverPost("p9"),
        )
        assertTrue(reduction.effects.none { it is ThreadEffectV2.RecoverPost })
        assertTrue(reduction.state.recoveringPostIds.isEmpty())
    }

    @Test
    fun sendSuccessDiscardsTheStoredDraft() {
        val state = state().copy(composer = ComposerStateV2(expanded = true, text = "hello"))
        val reduction = ThreadReducerV2.reduce(state, ThreadEventV2.SendSucceeded(null))

        assertEquals("", reduction.state.composer.text)
        val discard = reduction.effects.filterIsInstance<ThreadEffectV2.DiscardDraft>().single()
        assertEquals(state.header!!.topicId, discard.topicId)
    }
}
