package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.feature.compose.ComposePoll
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.compose.ComposeAttachment
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.feature.dialect.ReplyNesting
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadReducerTest {

    private fun page(
        posts: List<ThreadPost>,
        page: Int? = 1,
        capabilities: SourceCapabilities = PreviewTiebaCapabilities,
        hasNext: Boolean = false,
        hasPrevious: Boolean = false,
        firstUnread: String? = null,
    ): ThreadPageData = ThreadPageData(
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
        val tieba = threadDialect(PreviewTiebaCapabilities)
        assertEquals(PostIdentity.Floor, tieba.identity)
        assertEquals(ReplyNesting.OneLevel, tieba.nesting)
        assertTrue(tieba.supportsPoOnly)
        assertTrue(tieba.supportsJump)

        val discourse = threadDialect(PreviewDiscourseCapabilities)
        assertEquals(PostIdentity.PostNumber, discourse.identity)
        assertEquals(ReplyNesting.Tree, discourse.nesting)
        assertEquals(3, discourse.maxNestingDepth)
    }

    @Test
    fun poOnlyAndReverseAreCapabilityGatedAndReload() {
        val plain = threadState(SourceCapabilities(supportsPagination = true, supportsReplies = true))
        val ignored = ThreadReducer.reduce(plain, ThreadEvent.TogglePoOnly)
        assertFalse(ignored.state.poOnly)
        assertTrue(ignored.effects.isEmpty())

        val tieba = threadState()
        val po = ThreadReducer.reduce(tieba, ThreadEvent.TogglePoOnly)
        assertTrue(po.state.poOnly)
        assertTrue(po.state.posts.isEmpty())
        val poLoad = po.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(ThreadPageLoad.Refresh, poLoad.mode)
        assertTrue(poLoad.request.poOnly)

        val reverse = ThreadReducer.reduce(tieba, ThreadEvent.ToggleReverse)
        assertTrue(reverse.state.reverse)
        assertEquals("以下为最新回复", reverse.state.reverseMarker)
        assertTrue(reverse.effects.any { it is ThreadEffect.LoadPage })
    }

    @Test
    fun firstUnreadJumpsWhenLoadedAndNotifiesOtherwise() {
        val state = threadState()
        val target = state.firstUnreadPostId
        assertNotNull(target)

        val jumped = ThreadReducer.reduce(state, ThreadEvent.JumpToFirstUnread)
        assertEquals(target, jumped.state.focusPostId)
        assertEquals(target, jumped.state.highlightPostId)
        assertEquals(
            ThreadEffect.ScrollToPost(target),
            jumped.effects.filterIsInstance<ThreadEffect.ScrollToPost>().single(),
        )

        val none = ThreadReducer.reduce(state.copy(firstUnreadPostId = null), ThreadEvent.JumpToFirstUnread)
        assertTrue(none.effects.filterIsInstance<ThreadEffect.Notify>().isNotEmpty())
    }

    @Test
    fun jumpToFloorValidatesInputAndScrollsToLoadedFloor() {
        val state = threadState()
        val invalid = ThreadReducer.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "abc"),
            ThreadEvent.SubmitJump,
        )
        assertEquals("请输入楼层数字", invalid.state.jumpError)

        val tooHigh = ThreadReducer.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "9999"),
            ThreadEvent.SubmitJump,
        )
        assertTrue(tooHigh.state.jumpError!!.contains("超出范围"))

        val target = state.posts[1]
        val loaded = ThreadReducer.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "#${target.floor}"),
            ThreadEvent.SubmitJump,
        )
        assertFalse(loaded.state.jumpDialogOpen)
        assertEquals(target.id, loaded.state.focusPostId)
        assertTrue(loaded.effects.any { it is ThreadEffect.ScrollToPost })

        val rail = ThreadReducer.reduce(state, ThreadEvent.JumpToFloor("${target.floor}"))
        assertEquals(target.id, rail.state.focusPostId)
    }

    @Test
    fun aResolvedReferenceRevealsTheLoadedPostWithoutRequestingAPage() {
        // A reference resolves to a post id, not a floor: the reducer must move the viewport
        // to that row and never turn the id into a page request.
        val state = threadState()
        val target = state.posts[1]

        val reduction = ThreadReducer.reduce(state, ThreadEvent.RevealPost(target.id))

        assertEquals(target.id, reduction.state.scrollRequest?.postId)
        assertTrue(reduction.effects.any { it is ThreadEffect.ScrollToPost })
        assertTrue(reduction.effects.none { it is ThreadEffect.LoadPage })
    }

    @Test
    fun aPageJumpSourceAsksForAPageAndNeverSeedsTheFieldWithAReplyId() {
        // NMB: a reply is `No.<id>` and has no floor, so the jump dialog must ask for a page
        // and prefill the current one. Seeding it with a floor asked for page 65-million-something.
        val pageJump = JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT)
        val state = threadState().copy(
            jumpCapability = pageJump,
            dialect = threadDialect(
                PreviewTiebaCapabilities.copy(
                    hasPageJump = true,
                    hasJumpPage = false,
                    supportsTopicWindow = false,
                ),
            ),
            pageIndex = 3,
            totalPages = 52,
            focusPostId = "r-1",
        )

        val opened = ThreadReducer.reduce(state, ThreadEvent.OpenJumpDialog)
        assertTrue(opened.state.jumpDialogOpen, "跳页入口必须真的出现")
        assertEquals("3", opened.state.jumpInput, "预填当前页，而不是回复 id")

        val tooHigh = ThreadReducer.reduce(
            opened.state.copy(jumpInput = "53"),
            ThreadEvent.SubmitJump,
        )
        assertEquals("页码超出范围（共 52 页）", tooHigh.state.jumpError)
        assertTrue(
            tooHigh.effects.none { it is ThreadEffect.LoadPage },
            "an out-of-range page must not be requested",
        )

        val submitted = ThreadReducer.reduce(
            opened.state.copy(jumpInput = "3"),
            ThreadEvent.SubmitJump,
        )
        val load = submitted.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(JumpRequest(JumpTarget.PAGE, 3L), load.request.jump)
        assertEquals(ThreadPageLoad.Jump, load.mode)

        // A page jump has no target post id; the landing page itself is the destination, so
        // the reducer must still ask the viewport to move (the old code replaced the rows at
        // the old scroll index, which read as "jump does nothing").
        val landing = ThreadPost(
            id = "r-69920996",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 0,
            postLabel = "No.69920996",
            authorName = "dave",
            body = "第 3 页第一条",
        )
        val loaded = ThreadReducer.reduce(
            submitted.state,
            ThreadEvent.Loaded(
                page(listOf(landing), page = 3).copy(
                    jumpCapability = pageJump,
                    totalPages = 52,
                ),
                ThreadPageLoad.Jump,
            ),
        )
        assertEquals(landing.id, loaded.state.scrollRequest?.postId)
        assertTrue(loaded.effects.any { it == ThreadEffect.ScrollToPost(landing.id, false) })

        val blank = ThreadReducer.reduce(
            opened.state.copy(jumpInput = "abc"),
            ThreadEvent.SubmitJump,
        )
        assertEquals("请输入页码", blank.state.jumpError)
    }

    @Test
    fun jumpToUnloadedFloorRequestsTheComputedPageAndFocusesAfterLoad() {
        val state = threadState().let { it.copy(header = it.header!!.copy(replyCount = 200)) }
        val reduction = ThreadReducer.reduce(
            state.copy(jumpDialogOpen = true, jumpInput = "90"),
            ThreadEvent.SubmitJump,
        )
        assertEquals(90L, reduction.state.pendingFocusFloor)
        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(ThreadPageLoad.Jump, load.mode)
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 90L), load.request.jump)
        assertEquals(null, load.request.token)

        val target = ThreadPost(
            id = "r90",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 90,
            authorName = "dave",
            body = "第 90 楼",
        )
        val loaded = ThreadReducer.reduce(
            reduction.state,
            ThreadEvent.Loaded(page(listOf(target), page = 3), ThreadPageLoad.Jump),
        )
        assertEquals("r90", loaded.state.focusPostId)
        assertEquals(null, loaded.state.pendingFocusFloor)
        assertTrue(loaded.effects.any { it == ThreadEffect.ScrollToPost("r90") })
    }

    @Test
    fun exactJumpFocusesTheRowResolvedByTheSource() {
        val state = threadState().copy(
            jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT),
            jumpDialogOpen = true,
            jumpInput = "45",
        )
        val reduction = ThreadReducer.reduce(state, ThreadEvent.SubmitJump)
        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 45L), load.request.jump)

        val target = ThreadPost(
            id = "p45",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 45,
            authorName = "dave",
            body = "第 45 楼",
        )
        val loaded = ThreadReducer.reduce(
            reduction.state,
            ThreadEvent.Loaded(
                page(listOf(target), page = 3, hasNext = true).copy(focusPostId = target.id),
                ThreadPageLoad.Jump,
            ),
        )

        assertEquals(target.id, loaded.state.focusPostId)
        assertNull(loaded.state.pendingFocusFloor)
        assertTrue(loaded.effects.contains(ThreadEffect.ScrollToPost(target.id)))
    }

    @Test
    fun nearestPageJumpSaysHonestlyWhenTheFloorIsNotOnTheLandingPage() {
        val state = threadState().copy(
            jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
            jumpDialogOpen = true,
            jumpInput = "45",
        )
        val reduction = ThreadReducer.reduce(state, ThreadEvent.SubmitJump)
        val landed = ThreadReducer.reduce(
            reduction.state,
            ThreadEvent.Loaded(page(listOf(state.posts[2]), page = 2), ThreadPageLoad.Jump),
        )

        assertNull(landed.state.focusPostId)
        assertNull(landed.state.pendingFocusFloor)
        val notice = landed.effects.filterIsInstance<ThreadEffect.Notify>().single()
        assertTrue(notice.message.contains("第 2 页"))
        assertTrue(notice.message.contains("#45"))
    }

    @Test
    fun pageSliceWithoutRowTotalDoesNotTreatHighestLoadedFloorAsTheEnd() {
        val withoutTotal = ThreadState(
            header = previewHeader(PreviewTiebaCapabilities),
            dialect = threadDialect(PreviewTiebaCapabilities),
            posts = listOf(
                ThreadPost(
                    id = "p30",
                    topicId = "1001",
                    kind = PostKind.Reply,
                    floor = 30,
                    authorName = "b",
                    body = "reply",
                ),
            ),
            phase = ThreadPhase.Ready,
            pageIndex = 1,
            totalPages = 13,
            highestFloor = 30,
            jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
        )

        assertNull(withoutTotal.totalFloors)

        val jump = ThreadReducer.reduce(
            withoutTotal.copy(jumpDialogOpen = true, jumpInput = "385"),
            ThreadEvent.SubmitJump,
        )
        assertNull(jump.state.jumpError)
        assertEquals(385L, jump.state.pendingFocusFloor)
        val load = jump.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(JumpRequest(JumpTarget.POST_NUMBER, 385L), load.request.jump)
    }

    @Test
    fun aThreadNoSourceDeclaresNoFloorTotalEvenWhenItKnowsTheReplyCount() {
        // NMB numbers posts by id (`No.65471724`), not floors. It does report a reply total,
        // and deriving `total + 1` from it printed `#No.… / 991` and offered floor jumps the
        // source cannot honour. The page count is a separate fact and still shows.
        val state = ThreadState(
            dialect = threadDialect(
                SourceCapabilities(
                    commentPageSize = 19,
                    supportsPagination = true,
                    hasPageJump = true,
                ),
            ),
            posts = emptyList(),
            phase = ThreadPhase.Ready,
            pageIndex = 3,
            totalPages = 52,
            totalItems = 990,
        )

        assertNull(state.totalFloors)
        assertEquals(52, state.totalPages)
    }

    @Test
    fun lastPageWithoutATokenDoesNotFabricateNext() {
        val state = threadState().copy(
            posts = listOf(previewPosts()[1]),
            pageIndex = 1,
            nextToken = PageToken("last"),
            hasNext = true,
        )
        val last = page(listOf(previewPosts()[2]), page = 2, hasNext = false)

        val loaded = ThreadReducer.reduce(
            state,
            ThreadEvent.Loaded(last, ThreadPageLoad.Next),
        )

        assertEquals(2, loaded.state.posts.size)
        assertNull(loaded.state.nextToken)
        assertFalse(loaded.state.hasNext)
        assertEquals(2, loaded.state.pageIndex)
    }

    @Test
    fun aNextPageThatAddsNothingEndsTheWalkEvenIfTheAdapterStillClaimsMore() {
        // NMB's `ReplyCount` can outlive the rows it promised. Without this guard the footer
        // asked for page after page forever (a live 990-reply thread walked 2…11 in seconds).
        val state = threadState().copy(
            posts = listOf(previewPosts()[1]),
            pageIndex = 1,
            nextToken = PageToken("next-1"),
            hasNext = true,
        )
        // Page 2 repeats a post already loaded: nothing new was appended.
        val repeated = page(listOf(previewPosts()[1]), page = 2, hasNext = true)

        val loaded = ThreadReducer.reduce(
            state,
            ThreadEvent.Loaded(repeated, ThreadPageLoad.Next),
        )

        assertFalse(loaded.state.hasNext, "没有新增楼层就没有下一页")
    }

    @Test
    fun staleAppendTokenRestartsAtTheFirstPage() {
        val state = threadState().copy(
            posts = listOf(previewPosts()[1]),
            pageIndex = 2,
            nextToken = PageToken("stale"),
            hasNext = true,
            phase = ThreadPhase.Ready,
        )

        val reduction = ThreadReducer.reduce(
            state,
            ThreadEvent.LoadFailed("stale token", ThreadPageLoad.Next, staleToken = true),
        )

        assertTrue(reduction.state.posts.isEmpty())
        assertNull(reduction.state.nextToken)
        assertEquals(ThreadPhase.Loading, reduction.state.phase)
        val load = reduction.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(ThreadPageLoad.Refresh, load.mode)
        assertNull(load.request.token)
    }

    @Test
    fun blockAuthorReportsWhetherTheLocalRuleWasWritten() {
        val state = threadState()
        val post = state.posts[1]

        val requested = ThreadReducer.reduce(state, ThreadEvent.BlockAuthor(post.id))
        val effect = requested.effects.filterIsInstance<ThreadEffect.BlockAuthor>().single()
        assertEquals(post.authorId, effect.authorId)
        assertEquals(post.authorName, effect.authorName)
        assertNull(requested.state.menuPostId)

        val done = ThreadReducer.reduce(
            requested.state,
            ThreadEvent.BlockAuthorSucceeded(authorId = post.authorId, authorName = post.authorName),
        )
        val notice = done.effects.filterIsInstance<ThreadEffect.Notify>().single()
        assertTrue(notice.message.contains(post.authorName))

        val failed = ThreadReducer.reduce(
            requested.state,
            ThreadEvent.BlockAuthorFailed("磁盘已满"),
        )
        assertEquals("磁盘已满", failed.effects.filterIsInstance<ThreadEffect.Notify>().single().message)
    }

    @Test
    fun blockedRepliesAccumulateAcrossPagesButResetOnRefresh() {
        val state = threadState()
        val first = ThreadReducer.reduce(
            state,
            ThreadEvent.Loaded(page(blocked = 2), ThreadPageLoad.Next),
        )
        assertEquals(2, first.state.blockedCount)

        val second = ThreadReducer.reduce(
            first.state,
            ThreadEvent.Loaded(page(blocked = 3), ThreadPageLoad.Next),
        )
        assertEquals(5, second.state.blockedCount)

        val refreshed = ThreadReducer.reduce(
            second.state,
            ThreadEvent.Loaded(page(blocked = 1), ThreadPageLoad.Refresh),
        )
        assertEquals(1, refreshed.state.blockedCount)
    }

    private fun page(blocked: Int): ThreadPageData = ThreadPageData(
        header = previewHeader(PreviewTiebaCapabilities),
        capabilities = PreviewTiebaCapabilities,
        posts = emptyList(),
        blockedCount = blocked,
    )

    @Test
    fun likeIsOptimisticAndRollsBackOnFailure() {
        val state = threadState()
        val post = state.posts[1]
        val liked = ThreadReducer.reduce(state, ThreadEvent.ToggleLike(post.id))

        assertTrue(liked.state.post(post.id)!!.liked)
        assertEquals(post.likeCount + 1, liked.state.post(post.id)!!.likeCount)
        assertTrue(liked.effects.any { it is ThreadEffect.SetLike })

        val failed = ThreadReducer.reduce(liked.state, ThreadEvent.LikeFailed(post.id))
        assertFalse(failed.state.post(post.id)!!.liked)
        assertEquals(post.likeCount, failed.state.post(post.id)!!.likeCount)
        assertTrue(failed.effects.any { it is ThreadEffect.Notify })
    }

    @Test
    fun saveIsOptimisticAndRollsBackOnFailure() {
        val state = threadState()
        val post = state.posts[2]
        val saved = ThreadReducer.reduce(state, ThreadEvent.ToggleSaved(post.id))
        assertTrue(saved.state.post(post.id)!!.saved)
        assertTrue(saved.effects.any { it is ThreadEffect.SetSaved })

        val failed = ThreadReducer.reduce(saved.state, ThreadEvent.SaveFailed(post.id))
        assertFalse(failed.state.post(post.id)!!.saved)
    }

    @Test
    fun composerRequiresTextAndRespectsLockAndLimit() {
        val state = threadState()
        val empty = ThreadReducer.reduce(state, ThreadEvent.SendReply)
        assertTrue(empty.effects.isEmpty())
        assertFalse(empty.state.composer.sending)

        val typed = ThreadReducer.reduce(
            state,
            ThreadEvent.DraftChanged("hello"),
        )
        assertTrue(typed.effects.any { it is ThreadEffect.SaveDraft })

        val sent = ThreadReducer.reduce(typed.state, ThreadEvent.SendReply)
        assertTrue(sent.state.composer.sending)
        val draft = sent.effects.filterIsInstance<ThreadEffect.SendReply>().single()
        assertEquals("hello", draft.draft.text)

        val locked = typed.state.copy(header = typed.state.header!!.copy(locked = true))
        val blocked = ThreadReducer.reduce(locked, ThreadEvent.SendReply)
        assertTrue(blocked.effects.isEmpty())
    }

    @Test
    fun sendSuccessAppendsTheNewPostAndClearsTheComposer() {
        val state = threadState().copy(composer = ComposerState(expanded = true, text = "hello"))
        val reply = ThreadPost(
            id = "r-new",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 25,
            authorName = "me",
            body = "hello",
        )
        val reduction = ThreadReducer.reduce(state, ThreadEvent.SendSucceeded(reply))

        assertEquals("r-new", reduction.state.posts.last().id)
        assertEquals("", reduction.state.composer.text)
        assertFalse(reduction.state.composer.expanded)
        assertFalse(reduction.state.composer.sending)
        assertTrue(reduction.effects.any { it is ThreadEffect.Notify })
    }

    @Test
    fun sendFailureKeepsTheDraftAndShowsTheError() {
        val state = threadState().copy(composer = ComposerState(expanded = true, text = "hello", sending = true))
        val reduction = ThreadReducer.reduce(state, ThreadEvent.SendFailed("网络错误"))

        assertEquals("hello", reduction.state.composer.text)
        assertFalse(reduction.state.composer.sending)
        assertEquals("网络错误", reduction.state.composer.error)
    }

    @Test
    fun nestedPreviewIsCappedThenExpandsAndHonorsDepth() {
        val deep = ThreadPost(
            id = "r-deep",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 5,
            authorName = "bob",
            nestedTotal = 5,
            nestedReplies = listOf(
                ThreadNestedReply("n1", "a", "1", depth = 0),
                ThreadNestedReply("n2", "b", "2", depth = 1),
                ThreadNestedReply("n3", "c", "3", depth = 2),
                ThreadNestedReply("n4", "d", "4", depth = 3),
                ThreadNestedReply("n5", "e", "5", depth = 4),
            ),
        )
        val state = threadState(posts = listOf(deep))

        assertEquals(2, state.visibleNested(deep).size)
        assertTrue(state.hasMoreNested(deep))
        assertTrue(state.hasContinuation(deep))

        val expanded = ThreadReducer.reduce(state, ThreadEvent.ToggleNested(deep.id)).state
        // OneLevel caps depth at 1, so only the first two nested rows survive.
        assertEquals(listOf("n1", "n2"), expanded.visibleNested(deep).map { it.id })
        assertFalse(expanded.hasMoreNested(deep))

        val treeState = ThreadReducer.reduce(
            threadState(capabilities = PreviewDiscourseCapabilities, posts = listOf(deep)),
            ThreadEvent.ToggleNested(deep.id),
        ).state
        assertEquals(listOf("n1", "n2", "n3", "n4"), treeState.visibleNested(deep).map { it.id })
    }

    private fun nestedParent(total: Int, preview: Int = 2) = ThreadPost(
        id = "r-nested",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 7,
        authorName = "bob",
        nestedTotal = total,
        nestedReplies = List(preview) { ThreadNestedReply("p$it", "a", "preview $it") },
    )

    private fun nested(id: String) = ThreadNestedReply(id, "a", "server $id")

    @Test
    fun loadingNestedRepliesAsksTheServerForTheFirstPageWithoutACursor() {
        val post = nestedParent(total = 40)
        val state = threadState(posts = listOf(post))

        val reduction = ThreadReducer.reduce(state, ThreadEvent.LoadNestedReplies(post.id))

        val effect = reduction.effects.filterIsInstance<ThreadEffect.LoadNestedReplies>().single()
        assertEquals("1001", effect.topicId)
        assertEquals(post.id, effect.postId)
        assertNull(effect.cursor, "the preview is not a page, so the first request starts at the beginning")
        assertFalse(effect.append)
        assertTrue(reduction.state.nestedLoading(post.id))
    }

    @Test
    fun aSecondRequestWhileTheFirstIsInFlightIsIgnored() {
        val post = nestedParent(total = 40)
        val loading = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.LoadNestedReplies(post.id),
        ).state

        val again = ThreadReducer.reduce(loading, ThreadEvent.LoadNestedReplies(post.id))

        assertTrue(again.effects.isEmpty(), "a double click must not issue two requests for one parent")
    }

    @Test
    fun theServerPageReplacesThePreviewInsteadOfStackingOnIt() {
        val post = nestedParent(total = 40)
        val reduction = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPage(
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
        val first = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPage(
                    replies = listOf(nested("s1"), nested("s2")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        ).state

        val second = ThreadReducer.reduce(
            first,
            ThreadEvent.NestedRepliesLoaded(
                postId = post.id,
                // The server repeats s2 across the page boundary when a reply arrived meanwhile.
                page = NestedRepliesPage(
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
        val loaded = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPage(
                    replies = listOf(nested("s1")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        ).state

        val reduction = ThreadReducer.reduce(loaded, ThreadEvent.LoadNestedReplies(post.id))

        val effect = reduction.effects.filterIsInstance<ThreadEffect.LoadNestedReplies>().single()
        assertEquals("subcomment:page:2", effect.cursor)
        assertTrue(effect.append)
    }

    @Test
    fun aFailedNestedPageKeepsWhatWasAlreadyReadAndOffersRetry() {
        val post = nestedParent(total = 40)
        val loaded = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.NestedRepliesLoaded(
                postId = post.id,
                page = NestedRepliesPage(
                    replies = listOf(nested("s1")),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        ).state

        val failed = ThreadReducer.reduce(
            loaded,
            ThreadEvent.NestedRepliesFailed(post.id, "网络错误"),
        ).state

        assertEquals(listOf("s1"), failed.visibleNested(post).map { it.id })
        assertEquals("网络错误", failed.nestedError(post.id))
        assertFalse(failed.nestedLoading(post.id))
        assertFalse(failed.canLoadMoreNested(post), "a failed page must be retried, not silently re-requested")

        val retry = ThreadReducer.reduce(failed, ThreadEvent.LoadNestedReplies(post.id))
        assertTrue(retry.effects.filterIsInstance<ThreadEffect.LoadNestedReplies>().isNotEmpty())
    }

    @Test
    fun aFailedFirstPageKeepsThePreviewReachable() {
        val post = nestedParent(total = 40)
        val failed = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.NestedRepliesFailed(post.id, "该来源未接入楼中楼"),
        ).state

        // The inline preview is still there, so the reader keeps a way to read it.
        assertEquals(listOf("p0", "p1"), failed.visibleNested(post).map { it.id })
        assertTrue(failed.hasMoreNested(post))
    }

    @Test
    fun serverNestedRowsStillHonorTheDialectDepthCap() {
        val post = nestedParent(total = 40)
        val deep = listOf(
            ThreadNestedReply("s1", "a", "one", depth = 0),
            ThreadNestedReply("s2", "a", "two", depth = 2),
        )
        val state = ThreadReducer.reduce(
            threadState(posts = listOf(post)),
            ThreadEvent.NestedRepliesLoaded(post.id, NestedRepliesPage(replies = deep)),
        ).state

        // Tieba (OneLevel) caps at depth 1.
        assertEquals(listOf("s1"), state.visibleNested(post).map { it.id })
    }

    @Test
    fun previousPagePrependsDedupesAndKeepsTheAnchor() {
        val state = threadState().copy(
            anchorPostId = "r2",
            pageIndex = 2,
            previousToken = PageToken("previous"),
            hasPrevious = true,
        )
        val older = ThreadPost(
            id = "r1",
            topicId = "1001",
            kind = PostKind.Reply,
            floor = 1,
            authorName = "older",
            body = "older",
        )
        val reduction = ThreadReducer.reduce(
            state,
            ThreadEvent.Loaded(page(listOf(older, state.posts[1]), page = 1, hasPrevious = true), ThreadPageLoad.Previous),
        )

        assertEquals(PostKind.Original, reduction.state.posts.first().kind)
        assertEquals("r1", reduction.state.posts[1].id)
        assertEquals(1, reduction.state.posts.count { it.id == state.posts[1].id })
        assertEquals(
            ThreadEffect.ScrollToPost("r2", highlight = false),
            reduction.effects.filterIsInstance<ThreadEffect.ScrollToPost>().single(),
        )
    }

    @Test
    fun nextPageAppendDedupesAndStopsWhenNoMore() {
        val state = threadState().copy(pageIndex = 1, nextToken = PageToken("next"), hasNext = true)
        val newer = state.posts.first().copy(id = "r4", floor = 4, kind = PostKind.Reply)
        val reduction = ThreadReducer.reduce(
            state,
            ThreadEvent.Loaded(page(listOf(state.posts.first(), newer), page = 2, hasNext = false), ThreadPageLoad.Next),
        )

        assertEquals(state.posts.size + 1, reduction.state.posts.size)
        assertFalse(reduction.state.hasNext)
        assertEquals(2, reduction.state.pageIndex)
    }

    @Test
    fun pageAppendOrdersRepliesByFloorForTheChosenDirection() {
        fun post(id: String, floor: Long) = ThreadPost(
            id = id,
            topicId = "1001",
            kind = PostKind.Reply,
            floor = floor,
            authorName = id,
            body = id,
        )
        val original = previewPosts().first()
        val outOfOrder = listOf(
            post("floor-96", 96),
            post("floor-97", 97),
        )

        val descending = ThreadReducer.reduce(
            threadState().copy(posts = listOf(original, post("floor-37", 37), post("floor-36", 36)), reverse = true),
            ThreadEvent.Loaded(page(outOfOrder, page = 2, hasNext = false), ThreadPageLoad.Next),
        )
        assertEquals(
            listOf(1L, 97L, 96L, 37L, 36L),
            descending.state.posts.map { it.floor },
        )

        val ascending = ThreadReducer.reduce(
            threadState().copy(posts = listOf(original, post("floor-37", 37), post("floor-36", 36))),
            ThreadEvent.Loaded(page(outOfOrder, page = 2, hasNext = false), ThreadPageLoad.Next),
        )
        assertEquals(
            listOf(1L, 36L, 37L, 96L, 97L),
            ascending.state.posts.map { it.floor },
        )
    }

    @Test
    fun pageFailureIsInsertedAtItsPageAndCanBeRetried() {
        val state = threadState().copy(pageIndex = 1, nextToken = PageToken("next"), hasNext = true)
        val failed = ThreadReducer.reduce(
            state,
            ThreadEvent.LoadFailed("第 2 页失败", ThreadPageLoad.Next),
        )
        assertEquals(1, failed.state.pageErrors.size)
        assertEquals(2, failed.state.pageErrors.single().page)

        val retried = ThreadReducer.reduce(failed.state, ThreadEvent.RetryPage(2))
        assertTrue(retried.state.pageErrors.isEmpty())
        val load = retried.effects.filterIsInstance<ThreadEffect.LoadPage>().single()
        assertEquals(PageToken("next"), load.request.token)
    }

    @Test
    fun lockedThreadCannotStartReply() {
        val locked = threadState().copy(header = threadState().header!!.copy(locked = true))
        val reduction = ThreadReducer.reduce(locked, ThreadEvent.StartReply)
        assertFalse(reduction.state.composer.expanded)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun deleteRequiresPermissionThenConfirmation() {
        val post = previewPosts()[2].copy(canDelete = true)
        val state = threadState(posts = listOf(post))
        val requested = ThreadReducer.reduce(state, ThreadEvent.RequestDeletePost(post.id))
        assertEquals(post.id, requested.state.deleteTargetPostId)

        val confirmed = ThreadReducer.reduce(requested.state, ThreadEvent.ConfirmDeletePost(post.id))
        assertTrue(confirmed.effects.any { it is ThreadEffect.DeletePost })

        val settled = ThreadReducer.reduce(confirmed.state, ThreadEvent.DeleteSettled(post.id))
        assertTrue(settled.state.posts.isEmpty())
    }

    @Test
    fun aStoredReplyDraftFillsOnlyABlankComposer() {
        val topicId = threadState().header!!.topicId
        val restored = ThreadReducer.reduce(
            threadState(),
            ThreadEvent.DraftLoaded(topicId, "上次没发出去"),
        ).state

        assertEquals("上次没发出去", restored.composer.text)
        assertEquals(DraftStatus.Saved, restored.composer.draftStatus)

        val typed = threadState().copy(composer = ComposerState(text = "我正在回复"))
        val untouched = ThreadReducer.reduce(
            typed,
            ThreadEvent.DraftLoaded(topicId, "旧草稿"),
        ).state

        assertEquals("我正在回复", untouched.composer.text)
    }

    @Test
    fun aDraftForAnotherTopicIsIgnored() {
        val before = threadState()
        val reduction = ThreadReducer.reduce(
            before,
            ThreadEvent.DraftLoaded("another-topic", "不属于这里"),
        )

        assertEquals(before, reduction.state)
    }

    @Test
    fun composerStatusReflectsSaveAndFailure() {
        val typed = ThreadReducer.reduce(threadState(), ThreadEvent.DraftChanged("hello")).state
        assertEquals(DraftStatus.Saving, typed.composer.draftStatus)

        val saved = ThreadReducer.reduce(typed, ThreadEvent.DraftPersisted).state
        assertEquals(DraftStatus.Saved, saved.composer.draftStatus)

        val failed = ThreadReducer.reduce(saved, ThreadEvent.DraftSaveFailed).state
        assertEquals(DraftStatus.Failed, failed.composer.draftStatus)
        assertEquals("hello", failed.composer.text)
    }
}
