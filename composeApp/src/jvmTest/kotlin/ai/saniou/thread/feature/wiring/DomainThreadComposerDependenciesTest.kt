package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicWindow
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.paging.SubCommentCursor
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.BookmarkConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.model.chat.PmParticipant
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.domain.source.PostActionConnector
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.domain.source.TopicTrackingConnector
import ai.saniou.thread.feature.thread.ReplyDraft
import ai.saniou.thread.feature.thread.SetLike
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.feature.thread.ThreadWatchLevel
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * The reply-dock half of the thread adapter: stored reply drafts, the attachment/water/
 * author/poll submit path and the quote-floor resolution.
 *
 * Split from `DomainThreadDependenciesTest` (reads, actions, rules) so each suite stays a
 * readable unit; both drive the same adapter and the shared fakes.
 */
class DomainThreadComposerDependenciesTest {

    @Test
    fun replyDraftsUseTheRealRepositoryUnderTheTopicKey() = runTest {
        val store = FakePostDraftStore()
        val dependencies = threadDependencies(draftRepository = store)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.saveDraft("t1", "没发出去的回复")

        val saved = store.stored.values.single()
        assertEquals(PostDraftKey("discourse", PostDraftTargetKind.TOPIC, "t1"), saved.key)
        assertEquals("没发出去的回复", saved.draft.content)
        assertEquals("没发出去的回复", dependencies.loadDraft("t1"))

        dependencies.discardDraft("t1")
        assertNull(dependencies.loadDraft("t1"))
        assertEquals(
            PostDraftKey("discourse", PostDraftTargetKind.TOPIC, "t1"),
            store.discarded.single(),
        )
    }

    @Test
    fun aDraftIsReadableBeforeTheThreadLoads() = runTest {
        val store = FakePostDraftStore()
        store.save(
            SavedPostDraft(
                key = PostDraftKey("discourse", PostDraftTargetKind.TOPIC, "t1"),
                draft = PostDraft(content = "早期草稿"),
                updatedAtEpochMillis = 1,
            ),
        )
        val dependencies = threadDependencies(draftRepository = store)

        // No loadThread yet: the adapter must find the draft through the index.
        assertEquals("早期草稿", dependencies.loadDraft("t1"))
        dependencies.discardDraft("t1")
        assertNull(dependencies.loadDraft("t1"))
    }

    @Test
    fun sendReplyCarriesThePickedAttachmentIntoTheConnectorDraft() = runTest {
        val postRepository = FakeReplyPostRepository()
        val attachment = PostAttachment("pic.png", byteArrayOf(1), "image/png")
        val dependencies = threadDependencies(
            postRepository = postRepository,
            picker = AttachmentPicker { attachment },
        )
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.sendReply(
            ReplyDraft(
                topicId = "t1",
                sourceId = "discourse",
                text = "看图",
                attachments = listOf(attachment),
            ),
        ).getOrThrow()

        assertEquals(
            listOf(attachment),
            postRepository.drafts.single().resolvedAttachments,
        )
        assertEquals("看图", postRepository.drafts.single().content)
        assertEquals(attachment, dependencies.pickAttachment())
    }

    @Test
    fun sendReplyForwardsWaterAuthorAndPollOnlyWhenTheSourceDeclaresThem() = runTest {
        val postRepository = FakeReplyPostRepository()
        val declared = SourceCapabilities(
            supportsReplies = true,
            supportsPollCreation = true,
            supportsWatermark = true,
            supportsOriginalImage = true,
            supportsAnonymousAuthor = true,
        )
        val dependencies = threadDependencies(
            sourceRepository = FakeThreadSourceRepository(declared),
            postRepository = postRepository,
        )
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.sendReply(
            ReplyDraft(
                topicId = "t1",
                sourceId = "discourse",
                text = "附带投票",
                water = true,
                original = true,
                authorName = " 路人甲 ",
                poll = PostPollDraft(
                    question = "Q",
                    options = listOf("A", "B"),
                    multiple = true,
                    minSelections = 1,
                    maxSelections = 2,
                    chartType = PollChartType.Donut,
                ),
            ),
        ).getOrThrow()

        val draft = postRepository.drafts.single()
        assertTrue(draft.water)
        assertTrue(draft.original)
        assertEquals("路人甲", draft.name)
        assertEquals("Q", draft.poll?.question)
        assertEquals(PollChartType.Donut, draft.poll?.chartType)

        val plainPosts = FakeReplyPostRepository()
        val plain = threadDependencies(
            sourceRepository = FakeThreadSourceRepository(SourceCapabilities(supportsReplies = true)),
            postRepository = plainPosts,
        )
        plain.loadThread(threadRequest()).getOrThrow()
        plain.sendReply(
            ReplyDraft(
                topicId = "t1",
                sourceId = "tieba",
                text = "普通回复",
                water = true,
                original = true,
                authorName = "冒名",
                poll = PostPollDraft("Q", listOf("A", "B")),
            ),
        ).getOrThrow()

        val strippedDraft = plainPosts.drafts.single()
        assertFalse(strippedDraft.water, "a source without the flag must not receive water=true")
        assertFalse(strippedDraft.original, "a source without saveOrigin must not receive original=true")
        assertNull(strippedDraft.name)
        assertNull(strippedDraft.poll)
    }

    /**
     * Discourse threads a reply by floor, but the composer only knows the quoted post id, so the
     * adapter resolves it from the loaded window instead of sending a guessed number.
     */
    @Test
    fun sendReplyResolvesTheQuotedPostIdToItsFloor() = runTest {
        val postRepository = FakeReplyPostRepository()
        val dependencies = threadDependencies(postRepository = postRepository)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.sendReply(
            ReplyDraft(
                topicId = "t1",
                sourceId = "discourse",
                text = "引用二楼",
                quotePostId = "p3",
            ),
        ).getOrThrow()

        val draft = postRepository.drafts.single()
        assertEquals("p3", draft.quotePostId)
        assertEquals(3L, draft.quotePostFloor)
    }

    /** The 楼中楼 target crosses the seam as `subPostId`, with its floor kept as the anchor. */
    @Test
    fun sendReplyCarriesTheNestedTargetAsASubPostId() = runTest {
        val postRepository = FakeReplyPostRepository()
        val dependencies = threadDependencies(postRepository = postRepository)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.sendReply(
            ReplyDraft(
                topicId = "t1",
                sourceId = "discourse",
                text = "回楼中楼",
                replyToPostId = "p3-1",
                quotePostId = "p3",
            ),
        ).getOrThrow()

        val draft = postRepository.drafts.single()
        assertEquals("p3-1", draft.subPostId)
        assertEquals("p3", draft.quotePostId)
        assertEquals(3L, draft.quotePostFloor)
    }

    /**
     * A quote target outside the loaded window keeps its id but resolves to no floor: the adapter
     * says so instead of claiming a wrong floor, and each connector decides what that means
     * (Discourse refuses, Tieba/NMB still carry their own anchor fields).
     */
    @Test
    fun aQuoteTargetOutsideTheLoadedWindowSendsNoFloor() = runTest {
        val postRepository = FakeReplyPostRepository()
        val dependencies = threadDependencies(postRepository = postRepository)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.sendReply(
            ReplyDraft(
                topicId = "t1",
                sourceId = "discourse",
                text = "引用别处",
                quotePostId = "p999",
            ),
        ).getOrThrow()

        val draft = postRepository.drafts.single()
        assertEquals("p999", draft.quotePostId)
        assertNull(draft.quotePostFloor)
    }

    /**
     * 楼中楼 must be read from the connector, not from the inline preview.
     *
     * This is the seam that hid the earlier defect: the page only ever showed the ≤4 preview
     * rows and never asked `pbFloor` for the rest, so a 660-reply thread looked empty.
     */
    @Test
    fun nestedRepliesComeFromTheConnectorAndCarryAnOpaqueCursor() = runTest {
        val connector = FakeSubComments(
            pages = mapOf(
                1 to SubCommentPage(
                    comments = listOf(threadComment("s1", "a1", 1), threadComment("s2", "a2", 2)),
                    hasMore = true,
                    currentPage = 1,
                    totalPages = 2,
                ),
                SubCommentCursor.decode(SubCommentCursor.next(1, SubCommentPage(emptyList(), true, 1))!!) to
                    SubCommentPage(
                        comments = listOf(threadComment("s3", "a3", 3)),
                        hasMore = false,
                        currentPage = 2,
                        totalPages = 2,
                    ),
            ),
        )
        val deps = threadDependencies(subComments = connector)
        deps.loadThread(threadRequest()).getOrThrow()

        val first = deps.loadNestedReplies("t1", "p2").getOrThrow()

        assertEquals(listOf("s1", "s2"), first.replies.map { it.id })
        assertEquals("subcomment:page:2", first.nextCursor)
        assertEquals(listOf(1), connector.requestedPages)

        val second = deps.loadNestedReplies("t1", "p2", first.nextCursor).getOrThrow()

        assertEquals(listOf("s3"), second.replies.map { it.id })
        assertNull(second.nextCursor, "the server said this was the last page")
        assertEquals(listOf(1, 2), connector.requestedPages)
    }

    @Test
    fun aSourceWithoutSubCommentsReportsHonestlyInsteadOfEmpty() = runTest {
        val deps = threadDependencies()
        deps.loadThread(threadRequest()).getOrThrow()

        val result = deps.loadNestedReplies("t1", "p2")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun theReadersOwnPostIsRecognisedThroughThePerSourceResolver() = runTest {
        // 生产里一个账号在每个站点有不同的 id，构造时抓一个值会永远匹配不上，
        // 于是"编辑/删除"对作者本人也一直不出现。这里验证按 source 解析的那条路径。
        val requestedSources = mutableListOf<String>()
        val deps = threadDependencies(
            currentUserIdFor = { sourceId ->
                requestedSources += sourceId
                "a2"
            },
        )

        val page = deps.loadThread(threadRequest()).getOrThrow()

        assertEquals(listOf("discourse"), requestedSources)
        val mine = page.posts.single { it.id == "p2" }
        val other = page.posts.single { it.id == "p3" }
        assertTrue(mine.isOwn, "the reply authored by the resolved reader is the reader's own")
        assertFalse(other.isOwn)
    }

    @Test
    fun aFailingReaderResolverKeepsTheThreadReadable() = runTest {
        // 账号查询失败不能把整条帖子读挂掉：读仍然成功，只是自己帖子的操作不出现。
        val deps = threadDependencies(currentUserIdFor = { error("account store unavailable") })

        val page = deps.loadThread(threadRequest()).getOrThrow()

        assertTrue(page.posts.isNotEmpty())
        assertTrue(page.posts.none { it.isOwn })
    }

    @Test
    fun pmParticipantsComeFromTheCapableConnector() = runTest {
        val pm = FakePmParticipants()
        val deps = threadDependencies(pm = pm)
        assertTrue(deps.supportsPmParticipants("discourse"))
        deps.loadThread(threadRequest()).getOrThrow()

        val participants = deps.pmParticipants("t1").getOrThrow()
        deps.addPmParticipant("t1", "carol").getOrThrow()
        deps.removePmParticipant("t1", "bob").getOrThrow()

        assertEquals(listOf("bob"), participants.map { it.username })
        assertEquals("2", participants.single().userId)
        assertEquals(listOf("t1" to "carol"), pm.added)
        assertEquals(listOf("t1" to "bob"), pm.removed)
    }

    @Test
    fun pmParticipantsStayUnsupportedWithoutACapableConnector() = runTest {
        val deps = threadDependencies()

        assertFalse(deps.supportsPmParticipants("discourse"))
        val failure = deps.pmParticipants("t1").exceptionOrNull()
        assertTrue(failure is UnsupportedOperationException)
    }

    @Test
    fun thePrivateMessageRouteFlagSurvivesTheLoad() = runTest {
        val deps = threadDependencies()

        val page = deps.loadThread(threadRequest().copy(privateMessage = true)).getOrThrow()

        assertTrue(page.header.privateMessage)
    }

    @Test
    fun pageSliceUsesTheTokenPageAndTheServerDeclaredTotal() = runTest {
        val repository = FakeThreadTopicRepository().apply {
            comments = listOf(threadComment("p2", "a2", 2))
            tokenPageResult = {
                Result.success(
                    Page(
                        items = comments,
                        next = ai.saniou.thread.domain.paging.PageToken("next"),
                        hasMore = true,
                        totalPages = 13,
                        pageIndex = 1,
                    ),
                )
            }
        }

        val data = threadDependencies(repository).loadThread(threadRequest()).getOrThrow()

        assertEquals(1, repository.tokenPageRequests.size)
        assertEquals(13, data.totalPages)
        assertTrue(data.hasNext)
        assertEquals(ai.saniou.thread.domain.paging.PageToken("next"), data.nextToken)
        assertEquals(listOf(2L), data.posts.filter { it.kind == ai.saniou.thread.feature.thread.PostKind.Reply }.mapNotNull { it.floor })
    }

    @Test
    fun aFilteredReadGoesThroughTheTopicWindowWithTheFilterArguments() = runTest {
        // `filter` / `username_filters` / `filter_top_level_replies` only exist on
        // `/t/{id}.json`; a filtered read must not fall into the posts-only window.
        val stream = FakeTopicStream()
        val deps = threadDependencies(stream = stream)

        deps.loadThread(
            threadRequest().copy(filter = "summary", filterTopLevelReplies = true),
        ).getOrThrow()

        val window = stream.requests.single()
        assertEquals("summary", window.filter)
        assertTrue(window.filterTopLevelReplies)
        assertNull(window.usernameFilters)
        assertNull(window.postNumber)
    }

    @Test
    fun aFilteredFloorJumpCarriesTheFloorOnTheTopicWindow() = runTest {
        val stream = FakeTopicStream()
        val deps = threadDependencies(stream = stream)

        deps.loadThread(threadRequest().copy(postNumber = 7, usernameFilters = "bob")).getOrThrow()

        val window = stream.requests.single()
        assertEquals(7, window.postNumber)
        assertEquals("bob", window.usernameFilters)
        assertNull(window.filter)
    }

    @Test
    fun anUnfilteredPostIdWindowStillUsesThePostsEndpoint() = runTest {
        val stream = FakeTopicStream()
        val deps = threadDependencies(stream = stream)

        deps.loadThread(threadRequest().copy(postIds = listOf("p2"))).getOrThrow()

        assertTrue(stream.requests.isEmpty())
        assertEquals(listOf("p2"), stream.postIdReads.single())
    }
}
