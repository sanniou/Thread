package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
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
import ai.saniou.thread.domain.model.forum.PostFlagReason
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
import ai.saniou.thread.v2.thread.ReplyDraftV2
import ai.saniou.thread.v2.thread.SetLikeV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import ai.saniou.thread.v2.thread.ThreadWatchLevelV2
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
 * Thread action adapter: every menu action must reach the real connector (or fail
 * loudly), original-post ids must be translated, and markRead must hit both the
 * visit tracker and the local last-read marker.
 */
class DomainThreadDependenciesV2Test {

    @Test
    fun likeAndUnlikeCallThePostActionConnector() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        assertNull(dependencies.setPostLiked(SetLikeV2("t1", "p2", liked = true)).getOrThrow())
        assertNull(dependencies.setPostLiked(SetLikeV2("t1", "p2", liked = false)).getOrThrow())

        assertEquals(listOf("p2"), actions.likes)
        assertEquals(listOf("p2"), actions.unlikes)
    }

    @Test
    fun originalPostUsesTheTopicIdAsServerPostId() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.setPostLiked(SetLikeV2("t1", "op-t1", liked = true)).getOrThrow()

        assertEquals(listOf("t1"), actions.likes)
    }

    @Test
    fun saveCreatesPostBookmarkUpdatesItAndDeletesIt() = runTest {
        val bookmarks = FakeBookmarks("discourse")
        val dependencies = dependencies(bookmarks = bookmarks)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.setPostSaved("t1", "p2", saved = true).getOrThrow()
        // Saving again must update the remembered entry, not create a second one.
        dependencies.setPostSaved("t1", "p2", saved = true).getOrThrow()
        dependencies.setPostSaved("t1", "p2", saved = false).getOrThrow()

        assertEquals(
            listOf(BookmarkTarget(BookmarkableType.POST, "p2")),
            bookmarks.created,
        )
        assertEquals(listOf("b1"), bookmarks.updated)
        assertEquals(listOf("b1"), bookmarks.deleted)
    }

    @Test
    fun originalPostSaveTargetsTheTopicBookmark() = runTest {
        val bookmarks = FakeBookmarks("discourse")
        val dependencies = dependencies(bookmarks = bookmarks)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.setPostSaved("t1", "op-t1", saved = true).getOrThrow()
        dependencies.setPostSaved("t1", "op-t1", saved = false).getOrThrow()

        assertEquals(
            listOf(BookmarkTarget(BookmarkableType.TOPIC, "t1")),
            bookmarks.created,
        )
        assertEquals(listOf("b1"), bookmarks.deleted)
    }

    @Test
    fun unsaveWithoutAKnownBookmarkIdFails() = runTest {
        val bookmarks = FakeBookmarks("discourse")
        val dependencies = dependencies(bookmarks = bookmarks)
        dependencies.loadThread(request()).getOrThrow()

        val result = dependencies.setPostSaved("t1", "p2", saved = false)

        assertTrue(result.isFailure)
        assertTrue(bookmarks.deleted.isEmpty())
    }

    @Test
    fun reportUsesTheFirstFlagReasonAndFlagsTheOriginalTopic() = runTest {
        val actions = FakePostActions("discourse").apply {
            reasons = listOf(
                PostFlagReason(id = 3, name = "点赞", isFlag = false),
                PostFlagReason(id = 7, name = "垃圾内容"),
                PostFlagReason(id = 8, name = "其他"),
            )
        }
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.reportPost("t1", "p2").getOrThrow()
        dependencies.reportPost("t1", "op-t1").getOrThrow()

        assertEquals(
            listOf(
                PostReport(postId = "p2", reasonId = 7, flagTopic = false),
                PostReport(postId = "t1", reasonId = 7, flagTopic = true),
            ),
            actions.reports,
        )
    }

    @Test
    fun reportStillSubmitsZeroReasonWhenFlagReasonsAreUnavailable() = runTest {
        val actions = FakePostActions("discourse").apply {
            reasonsResult = Result.failure(IllegalStateException("no reasons"))
        }
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.reportPost("t1", "p2").getOrThrow()

        assertEquals(0, actions.reports.single().reasonId)
    }

    @Test
    fun chosenReportReasonAndMessageAreSubmitted() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.reportPost("t1", "p2", reasonId = 8, message = "  广告  ").getOrThrow()
        dependencies.reportPost("t1", "p2", reasonId = 7, message = "   ").getOrThrow()

        assertEquals(
            listOf(
                PostReport(postId = "p2", reasonId = 8, message = "广告", flagTopic = false),
                PostReport(postId = "p2", reasonId = 7, message = null, flagTopic = false),
            ),
            actions.reports,
        )
    }

    @Test
    fun reportReasonsExposeOnlyFlags() = runTest {
        val actions = FakePostActions("discourse").apply {
            reasons = listOf(
                PostFlagReason(id = 3, name = "点赞", isFlag = false),
                PostFlagReason(id = 7, name = "垃圾内容", requireMessage = true),
                PostFlagReason(id = 8, name = "其他"),
            )
        }
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        assertEquals(
            listOf(
                ai.saniou.thread.v2.thread.ReportReasonV2(id = 7, label = "垃圾内容", requiresMessage = true),
                ai.saniou.thread.v2.thread.ReportReasonV2(id = 8, label = "其他"),
            ),
            dependencies.reportReasons("t1").getOrThrow(),
        )
    }

    @Test
    fun deletePostCallsTheConnectorWithTheRealPostId() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.deletePost("t1", "p2").getOrThrow()
        dependencies.deletePost("t1", "op-t1").getOrThrow()

        assertEquals(listOf("p2", "t1"), actions.deleted)
    }

    @Test
    fun recoverPostTranslatesTheOriginalIdAndKeepsTheServerFailure() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.recoverPost("t1", "p2").getOrThrow()
        assertEquals(listOf("p2"), actions.recovered)

        actions.recoverResult = Result.failure(IllegalStateException("已经恢复过了"))
        val refused = dependencies.recoverPost("t1", "p2")
        assertTrue(refused.isFailure)
        assertEquals("已经恢复过了", refused.exceptionOrNull()?.message)
    }

    @Test
    fun editPostTranslatesTheOriginalIdAndForwardsTheBody() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.editPost("t1", "p2", "改过的正文").getOrThrow()
        // `op-<topicId>` is the presented id of the original post; the connector wants the
        // real one, exactly as delete does.
        dependencies.editPost("t1", "op-t1", "楼主改过的正文").getOrThrow()

        assertEquals(
            listOf("p2" to "改过的正文", "t1" to "楼主改过的正文"),
            actions.edits,
        )
    }

    @Test
    fun aRejectedEditSurfacesTheServerMessage() = runTest {
        val actions = FakePostActions("discourse")
        actions.editResult = Result.failure(IllegalStateException("您不能编辑该帖子的作者"))
        val dependencies = dependencies(actions = actions)
        dependencies.loadThread(request()).getOrThrow()

        val result = dependencies.editPost("t1", "p2", "nope")

        assertTrue(result.isFailure)
        assertEquals("您不能编辑该帖子的作者", result.exceptionOrNull()?.message)
    }

    @Test
    fun missingConnectorsFailInsteadOfFakingSuccess() = runTest {
        val dependencies = dependencies()
        dependencies.loadThread(request()).getOrThrow()

        assertTrue(dependencies.setPostLiked(SetLikeV2("t1", "p2", liked = true)).isFailure)
        assertTrue(dependencies.setPostSaved("t1", "p2", saved = true).isFailure)
        assertTrue(dependencies.reportPost("t1", "p2").isFailure)
        assertTrue(dependencies.deletePost("t1", "p2").isFailure)
        assertTrue(dependencies.editPost("t1", "p2", "x").isFailure)
        assertTrue(dependencies.blockAuthor("discourse", "a2").isFailure)
    }

    @Test
    fun markReadTracksTheVisitAndUpdatesTheLocalMarker() = runTest {
        val repository = FakeThreadTopicRepository()
        val tracking = FakeTopicTracking("discourse")
        val dependencies = dependencies(repository = repository, tracking = tracking)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.markRead("discourse", "t1", setOf("p2")).getOrThrow()

        assertEquals(listOf("t1"), tracking.visits)
        assertEquals(listOf(Triple("discourse", "t1", "p2")), repository.lastReadUpdates)
    }

    @Test
    fun settingAWatchLevelReachesTheTrackingConnector() = runTest {
        val tracking = FakeTopicTracking("discourse")
        val dependencies = dependencies(tracking = tracking)

        dependencies.setWatchLevel("discourse", "t1", ThreadWatchLevelV2.Watching).getOrThrow()

        assertEquals(listOf("t1" to 3), tracking.levels)
    }

    @Test
    fun settingAWatchLevelWithoutTheConnectorFailsInsteadOfPretending() = runTest {
        val dependencies = dependencies()

        val failure = dependencies
            .setWatchLevel("tieba", "t1", ThreadWatchLevelV2.Muted)
            .exceptionOrNull()

        assertTrue(failure is UnsupportedOperationException)
    }

    @Test
    fun markingATopicUnreadResetsTheServerAndTheLocalMarker() = runTest {
        val repository = FakeThreadTopicRepository()
        val tracking = FakeTopicTracking("discourse")
        val dependencies = dependencies(repository = repository, tracking = tracking)

        dependencies.markTopicUnread("discourse", "t1").getOrThrow()

        assertEquals(listOf("t1" to false), tracking.unreadCalls)
        assertEquals(
            listOf(Triple<String, String, Long?>("discourse", "t1", null)),
            repository.lastAccessUpdates,
        )
    }

    @Test
    fun aFailedServerResetLeavesTheLocalMarkerAlone() = runTest {
        val repository = FakeThreadTopicRepository()
        val tracking = FakeTopicTracking(
            sourceId = "discourse",
            markUnreadResult = Result.failure(IllegalStateException("网络不可用")),
        )
        val dependencies = dependencies(repository = repository, tracking = tracking)

        val failure = dependencies.markTopicUnread("discourse", "t1").exceptionOrNull()

        assertEquals("网络不可用", failure?.message)
        assertTrue(
            repository.lastAccessUpdates.isEmpty(),
            "the local read marker must not be cleared when the server refused",
        )
    }

    @Test
    fun repeatedMarkReadTracksTheVisitOnlyOnce() = runTest {
        val repository = FakeThreadTopicRepository()
        val tracking = FakeTopicTracking("discourse")
        val dependencies = dependencies(repository = repository, tracking = tracking)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.markRead("discourse", "t1", setOf("p2")).getOrThrow()
        dependencies.markRead("discourse", "t1", setOf("p3")).getOrThrow()

        assertEquals(listOf("t1"), tracking.visits)
        assertEquals(
            listOf(
                Triple("discourse", "t1", "p2"),
                Triple("discourse", "t1", "p3"),
            ),
            repository.lastReadUpdates,
        )
    }

    @Test
    fun blockAuthorPersistsALocalRuleAndHidesBlockedRepliesOnReload() = runTest {
        val blocks = FakeContentBlocks()
        val repository = FakeThreadTopicRepository()
        val dependencies = dependencies(repository = repository, blocks = blocks)
        assertEquals(
            listOf("op-t1", "p2", "p3"),
            dependencies.loadThread(request()).getOrThrow().posts.map { it.id },
        )

        dependencies.blockAuthor("discourse", "a2").getOrThrow()

        assertEquals(listOf("a2"), blocks.addedUserIds)
        // A blocked floor keeps its place as a 已屏蔽 row: a silently missing floor reads as a
        // lost reply, so the row stays and explains itself instead of vanishing.
        val reloaded = dependencies.loadThread(request()).getOrThrow()
        assertEquals(listOf("op-t1", "p2", "p3"), reloaded.posts.map { it.id })
        assertEquals("用户 a2", reloaded.posts[1].blockedReason)
        assertNull(reloaded.posts[0].blockedReason)
    }

    @Test
    fun blockAuthorAlsoAppliesToNestedReplyRows() = runTest {
        val repository = FakeThreadTopicRepository().apply {
            comments = listOf(
                threadComment("p2", "a2", 2).copy(
                    subCommentCount = 2,
                    subCommentsPreview = listOf(
                        threadComment("n1", "a9", 21),
                        threadComment("n2", "a3", 22),
                    ),
                ),
            )
        }
        val blocks = FakeContentBlocks().apply {
            blocks += ContentBlock(
                id = 1,
                type = ContentBlockType.USER,
                userId = "a9",
            )
        }
        val dependencies = dependencies(repository = repository, blocks = blocks)

        val page = dependencies.loadThread(request()).getOrThrow()

        // The old gap: nested rows were mapped without consulting the rule store, so a blocked
        // author survived inside 楼中楼 while the flat floor disappeared.
        val nested = page.posts.first { it.id == "p2" }.nestedReplies
        assertEquals(listOf("n1", "n2"), nested.map { it.id })
        assertEquals("用户 a9", nested[0].blockedReason)
        assertNull(nested[1].blockedReason)
    }

    @Test
    fun keywordRuleHidesMatchingFloorsThroughTheSameMatcher() = runTest {
        val repository = FakeThreadTopicRepository().apply {
            comments = listOf(
                threadComment("p2", "a2", 2).copy(content = "这里有剧透内容"),
                threadComment("p3", "a3", 3),
            )
        }
        val blocks = FakeContentBlocks().apply {
            blocks += ContentBlock(
                id = 1,
                type = ContentBlockType.KEYWORD,
                keywords = listOf("剧透"),
            )
        }

        val page = dependencies(repository = repository, blocks = blocks)
            .loadThread(request())
            .getOrThrow()

        assertEquals("关键词 剧透", page.posts[1].blockedReason)
        assertNull(page.posts[2].blockedReason)
    }

    @Test
    fun channelScopedRuleOnlyFiresInsideItsChannel() = runTest {
        val repository = FakeThreadTopicRepository()
        val blocks = FakeContentBlocks().apply {
            blocks += ContentBlock(
                id = 1,
                type = ContentBlockType.USER,
                userId = "a2",
                scope = ContentBlockScope(kind = ContentBlockScopeKind.CHANNEL, sourceId = "discourse", targetId = "other"),
            )
        }

        val page = dependencies(repository = repository, blocks = blocks)
            .loadThread(request())
            .getOrThrow()

        // The topic's channel is not `other`, so a scoped rule must not fire here.
        assertNull(page.posts[1].blockedReason)
    }

    @Test
    fun aChannelScopedRuleMatchesTheBoardIdAndNotItsDisplayName() = runTest {
        val repository = FakeThreadTopicRepository()
        // "c1" is the board id; "开发" is only what the reader sees.
        val byName = FakeContentBlocks().apply {
            blocks += ContentBlock(
                id = 1,
                type = ContentBlockType.USER,
                userId = "a2",
                scope = ContentBlockScope(
                    kind = ContentBlockScopeKind.CHANNEL,
                    sourceId = "discourse",
                    targetId = "开发",
                ),
            )
        }
        val byId = FakeContentBlocks().apply {
            blocks += ContentBlock(
                id = 2,
                type = ContentBlockType.USER,
                userId = "a2",
                scope = ContentBlockScope(
                    kind = ContentBlockScopeKind.CHANNEL,
                    sourceId = "discourse",
                    targetId = "c1",
                ),
            )
        }

        val named = dependencies(repository = repository, blocks = byName)
            .loadThread(request())
            .getOrThrow()
        val identified = dependencies(repository = repository, blocks = byId)
            .loadThread(request())
            .getOrThrow()

        // A rule that names the display text must not hide anything — two boards may share a name.
        assertNull(named.posts[1].blockedReason)
        assertNotNull(identified.posts[1].blockedReason)
    }

    @Test
    fun replyDraftsUseTheRealRepositoryUnderTheTopicKey() = runTest {
        val store = FakePostDraftStoreV2()
        val dependencies = dependencies(draftRepository = store)
        dependencies.loadThread(request()).getOrThrow()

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
        val store = FakePostDraftStoreV2()
        store.save(
            SavedPostDraft(
                key = PostDraftKey("discourse", PostDraftTargetKind.TOPIC, "t1"),
                draft = PostDraft(content = "早期草稿"),
                updatedAtEpochMillis = 1,
            ),
        )
        val dependencies = dependencies(draftRepository = store)

        // No loadThread yet: the adapter must find the draft through the index.
        assertEquals("早期草稿", dependencies.loadDraft("t1"))
        dependencies.discardDraft("t1")
        assertNull(dependencies.loadDraft("t1"))
    }

    @Test
    fun sendReplyCarriesThePickedAttachmentIntoTheConnectorDraft() = runTest {
        val postRepository = FakeReplyPostRepository()
        val attachment = PostAttachment("pic.png", byteArrayOf(1), "image/png")
        val dependencies = dependencies(
            postRepository = postRepository,
            picker = AttachmentPicker { attachment },
        )
        dependencies.loadThread(request()).getOrThrow()

        dependencies.sendReply(
            ReplyDraftV2(
                topicId = "t1",
                sourceId = "discourse",
                text = "看图",
                attachment = attachment,
            ),
        ).getOrThrow()

        assertEquals(attachment, postRepository.drafts.single().attachment)
        assertEquals("看图", postRepository.drafts.single().content)
        assertEquals(attachment, dependencies.pickAttachment())
    }

    /**
     * Discourse threads a reply by floor, but the composer only knows the quoted post id, so the
     * adapter resolves it from the loaded window instead of sending a guessed number.
     */
    @Test
    fun sendReplyResolvesTheQuotedPostIdToItsFloor() = runTest {
        val postRepository = FakeReplyPostRepository()
        val dependencies = dependencies(postRepository = postRepository)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.sendReply(
            ReplyDraftV2(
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

    /** A quote target outside the loaded window posts unthreaded instead of claiming a floor. */
    @Test
    fun aQuoteTargetOutsideTheLoadedWindowSendsNoFloor() = runTest {
        val postRepository = FakeReplyPostRepository()
        val dependencies = dependencies(postRepository = postRepository)
        dependencies.loadThread(request()).getOrThrow()

        dependencies.sendReply(
            ReplyDraftV2(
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
        val deps = dependencies(subComments = connector)
        deps.loadThread(request()).getOrThrow()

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
        val deps = dependencies()
        deps.loadThread(request()).getOrThrow()

        val result = deps.loadNestedReplies("t1", "p2")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is UnsupportedOperationException)
    }

    @Test
    fun theReadersOwnPostIsRecognisedThroughThePerSourceResolver() = runTest {
        // 生产里一个账号在每个站点有不同的 id，构造时抓一个值会永远匹配不上，
        // 于是"编辑/删除"对作者本人也一直不出现。这里验证按 source 解析的那条路径。
        val requestedSources = mutableListOf<String>()
        val deps = dependencies(
            currentUserIdFor = { sourceId ->
                requestedSources += sourceId
                "a2"
            },
        )

        val page = deps.loadThread(request()).getOrThrow()

        assertEquals(listOf("discourse"), requestedSources)
        val mine = page.posts.single { it.id == "p2" }
        val other = page.posts.single { it.id == "p3" }
        assertTrue(mine.isOwn, "the reply authored by the resolved reader is the reader's own")
        assertFalse(other.isOwn)
    }

    @Test
    fun aFailingReaderResolverKeepsTheThreadReadable() = runTest {
        // 账号查询失败不能把整条帖子读挂掉：读仍然成功，只是自己帖子的操作不出现。
        val deps = dependencies(currentUserIdFor = { error("account store unavailable") })

        val page = deps.loadThread(request()).getOrThrow()

        assertTrue(page.posts.isNotEmpty())
        assertTrue(page.posts.none { it.isOwn })
    }

    private fun dependencies(
        repository: FakeThreadTopicRepository = FakeThreadTopicRepository(),
        actions: FakePostActions? = null,
        bookmarks: FakeBookmarks? = null,
        tracking: FakeTopicTracking? = null,
        blocks: FakeContentBlocks? = null,
        postRepository: PostRepository? = null,
        draftRepository: FakePostDraftStoreV2? = null,
        picker: AttachmentPicker? = null,
        pm: PrivateMessageConnector? = null,
        subComments: SubCommentConnector? = null,
        currentUserIdFor: (suspend (String) -> String?)? = null,
        stream: TopicStreamConnector? = null,
    ): DomainThreadDependenciesV2 = DomainThreadDependenciesV2(
        topicRepository = repository,
        sourceRepository = FakeThreadSourceRepository(),
        postRepository = postRepository,
        registry = DefaultConnectorRegistry(
            sources = emptySet(),
            postActionConnectors = setOfNotNull<PostActionConnector>(actions),
            bookmarkConnectors = setOfNotNull<BookmarkConnector>(bookmarks),
            topicTrackingConnectors = setOfNotNull<TopicTrackingConnector>(tracking),
            privateMessageConnectors = setOfNotNull(pm),
            subCommentConnectors = setOfNotNull(subComments),
            topicStreamConnectors = setOfNotNull(stream),
        ),
        postDraftRepository = draftRepository,
        attachmentPicker = picker,
        contentBlockRepository = blocks,
        currentUserIdFor = currentUserIdFor,
    )

    @Test
    fun pmParticipantsComeFromTheCapableConnector() = runTest {
        val pm = FakePmParticipants()
        val deps = dependencies(pm = pm)
        assertTrue(deps.supportsPmParticipants("discourse"))
        deps.loadThread(request()).getOrThrow()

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
        val deps = dependencies()

        assertFalse(deps.supportsPmParticipants("discourse"))
        val failure = deps.pmParticipants("t1").exceptionOrNull()
        assertTrue(failure is UnsupportedOperationException)
    }

    @Test
    fun thePrivateMessageRouteFlagSurvivesTheLoad() = runTest {
        val deps = dependencies()

        val page = deps.loadThread(request().copy(privateMessage = true)).getOrThrow()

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

        val data = dependencies(repository).loadThread(request()).getOrThrow()

        assertEquals(1, repository.tokenPageRequests.size)
        assertEquals(13, data.totalPages)
        assertTrue(data.hasNext)
        assertEquals(ai.saniou.thread.domain.paging.PageToken("next"), data.nextToken)
        assertEquals(listOf(2L), data.posts.filter { it.kind == ai.saniou.thread.v2.thread.PostKindV2.Reply }.mapNotNull { it.floor })
    }

    @Test
    fun aFilteredReadGoesThroughTheTopicWindowWithTheFilterArguments() = runTest {
        // `filter` / `username_filters` / `filter_top_level_replies` only exist on
        // `/t/{id}.json`; a filtered read must not fall into the posts-only window.
        val stream = FakeTopicStream()
        val deps = dependencies(stream = stream)

        deps.loadThread(
            request().copy(filter = "summary", filterTopLevelReplies = true),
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
        val deps = dependencies(stream = stream)

        deps.loadThread(request().copy(postNumber = 7, usernameFilters = "bob")).getOrThrow()

        val window = stream.requests.single()
        assertEquals(7, window.postNumber)
        assertEquals("bob", window.usernameFilters)
        assertNull(window.filter)
    }

    @Test
    fun anUnfilteredPostIdWindowStillUsesThePostsEndpoint() = runTest {
        val stream = FakeTopicStream()
        val deps = dependencies(stream = stream)

        deps.loadThread(request().copy(postIds = listOf("p2"))).getOrThrow()

        assertTrue(stream.requests.isEmpty())
        assertEquals(listOf("p2"), stream.postIdReads.single())
    }

    private fun request(): ThreadRequestV2 = ThreadRequestV2(topicId = "t1", sourceId = "discourse")
}

private class FakePmParticipants(
    override val sourceId: String = "discourse",
) : PrivateMessageConnector {
    override val supportsParticipantManagement: Boolean = true
    val added = mutableListOf<Pair<String, String>>()
    val removed = mutableListOf<Pair<String, String>>()

    override suspend fun participants(topicId: String): Result<List<PmParticipant>> =
        Result.success(listOf(PmParticipant(userId = "2", username = "bob", name = "Bob")))

    override suspend fun addParticipant(topicId: String, username: String): Result<Unit> {
        added += topicId to username
        return Result.success(Unit)
    }

    override suspend fun removeParticipant(topicId: String, username: String): Result<Unit> {
        removed += topicId to username
        return Result.success(Unit)
    }
}

private fun threadTopic(): Topic = Topic(
    id = "t1",
    channelId = "c1",
    channelName = "开发",
    title = "主题",
    content = "主楼",
    summary = null,
    author = Author(id = "a1", name = "楼主"),
    createdAt = Instant.fromEpochMilliseconds(0),
    commentCount = 2,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://example.com/t1",
)

private fun threadMetadata(): TopicMetadata = TopicMetadata(
    id = "t1",
    channelId = "c1",
    channelName = "开发",
    title = "主题",
    author = Author(id = "a1", name = "楼主"),
    createdAt = Instant.fromEpochMilliseconds(0),
    commentCount = 2,
    sourceName = "Discourse",
    sourceUrl = "https://example.com/t1",
    capabilities = SourceCapabilities(
        supportsReplies = true,
        supportsReport = true,
        supportsPostActions = true,
        supportsTopicWindow = true,
        supportsTopicViewFilters = true,
    ),
)

private fun threadComment(
    id: String,
    authorId: String,
    floor: Long,
): Comment = Comment(
    id = id,
    topicId = "t1",
    author = Author(id = authorId, name = "用户 $authorId"),
    createdAt = Instant.fromEpochMilliseconds(floor * 1_000),
    title = null,
    content = "回复 $id",
    isAdmin = false,
    floor = floor,
    sourceId = "discourse",
)

private class FakeThreadTopicRepository : TopicRepository {
    var topic: Topic = threadTopic()
    var metadata: TopicMetadata = threadMetadata()
    var comments: List<Comment> = listOf(
        threadComment("p2", "a2", 2),
        threadComment("p3", "a3", 3),
    )
    val lastReadUpdates = mutableListOf<Triple<String, String, String>>()
    val tokenPageRequests = mutableListOf<PageRequest>()
    var tokenPageResult: ((PageRequest) -> Result<Page<Comment>>)? = null

    override suspend fun getTopicCommentsPage(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> {
        tokenPageRequests += request
        tokenPageResult?.let { return it(request) }
        return Result.success(
            Page(
                items = comments,
                totalItems = comments.size.toLong(),
                pageIndex = 1,
            ),
        )
    }

    override fun getTopicDetail(sourceId: String, id: String, forceRefresh: Boolean): Flow<Topic> =
        flowOf(topic)

    override fun getTopicMetadata(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<TopicMetadata> = flowOf(metadata)

    override fun getTopicCommentsPager(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        startPage: Int,
    ): Flow<PagingData<Comment>> = flowOf(PagingData.empty())

    override suspend fun getSubComments(
        sourceId: String,
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> = Result.success(SubCommentPage(emptyList(), hasMore = false))

    override fun getTopicImages(sourceId: String, threadId: String): Flow<List<Image>> =
        flowOf(emptyList())

    override suspend fun fetchTopicImagePage(
        sourceId: String,
        threadId: String,
        channelId: String,
        channelName: String,
        picId: String,
        picIndex: String,
        seeLz: Boolean,
        forward: Boolean,
        batchSize: Int,
    ): Result<List<Image>> = Result.success(emptyList())

    override fun getTopicComments(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
    ): Flow<List<Comment>> = flowOf(comments)

    val lastAccessUpdates = mutableListOf<Triple<String, String, Long?>>()

    override suspend fun updateTopicLastAccessTime(
        sourceId: String,
        topicId: String,
        visitedAt: Long?,
    ): Result<Unit> {
        lastAccessUpdates += Triple(sourceId, topicId, visitedAt)
        return Result.success(Unit)
    }

    override suspend fun updateTopicLastReadCommentId(
        sourceId: String,
        threadId: String,
        replyId: String,
    ) {
        lastReadUpdates += Triple(sourceId, threadId, replyId)
    }
}

private class FakeThreadSourceRepository : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = emptyList()

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(emptyList())

    override fun getSource(sourceId: String): Source = FakeThreadSource(sourceId)
}

private class FakeThreadSource(override val id: String) : Source {
    override val name: String = "来源 $id"
    // The window path is only entered when the source advertises it; the filter flags make
    // the filtered-read tests exercise the same branch a real Discourse source uses.
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsTopicWindow = true,
        supportsTopicViewFilters = true,
    )
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile("discourse", surface)

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class FakeTopicStream(
    override val sourceId: String = "discourse",
) : TopicStreamConnector {
    val requests = mutableListOf<TopicWindowRequest>()
    val postIdReads = mutableListOf<List<String>>()

    override suspend fun getTopicWindow(request: TopicWindowRequest): Result<TopicWindow> {
        requests += request
        return Result.success(
            TopicWindow(
                topic = threadTopic(),
                posts = listOf(threadComment("p1", "a1", 1), threadComment("p2", "a2", 2)),
            ),
        )
    }

    override suspend fun getPostWindow(
        topicId: String,
        postIds: List<String>,
        postNumber: Int?,
        ascending: Boolean,
        includeSuggested: Boolean,
    ): Result<TopicWindow> {
        postIdReads += postIds
        return Result.success(
            TopicWindow(
                topic = threadTopic(),
                posts = listOf(threadComment("p1", "a1", 1), threadComment("p2", "a2", 2)),
            ),
        )
    }

    override suspend fun getPostByNumber(topicId: String, postNumber: Int): Result<Comment> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))
}

private class FakePostActions(override val sourceId: String) : PostActionConnector {
    val likes = mutableListOf<String>()
    val unlikes = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val recovered = mutableListOf<String>()
    var recoverResult: Result<Unit> = Result.success(Unit)
    val edits = mutableListOf<Pair<String, String>>()
    var editResult: Result<Unit> = Result.success(Unit)
    val reports = mutableListOf<PostReport>()
    var reasons: List<PostFlagReason> = listOf(PostFlagReason(7, "垃圾内容"))
    var reasonsResult: Result<List<PostFlagReason>> = Result.success(reasons)

    override suspend fun like(topicId: String, postId: String): Result<Unit> {
        likes += postId
        return Result.success(Unit)
    }

    override suspend fun unlike(topicId: String, postId: String): Result<Unit> {
        unlikes += postId
        return Result.success(Unit)
    }

    override suspend fun flagReasons(): Result<List<PostFlagReason>> =
        if (reasonsResult.isSuccess) Result.success(reasons) else reasonsResult

    override suspend fun report(request: PostReport): Result<Unit> {
        reports += request
        return Result.success(Unit)
    }

    override suspend fun deletePost(postId: String): Result<Unit> {
        deleted += postId
        return Result.success(Unit)
    }

    override suspend fun recoverPost(postId: String): Result<Unit> {
        recovered += postId
        return recoverResult
    }

    override suspend fun editPost(postId: String, raw: String): Result<Unit> {
        edits += postId to raw
        return editResult
    }
}

private class FakeBookmarks(override val sourceId: String) : BookmarkConnector {
    val created = mutableListOf<BookmarkTarget>()
    val updated = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var nextId: String = "b1"

    override suspend fun getUserBookmarks(
        username: String,
        page: Int,
        limit: Int,
    ): Result<PagedResult<BookmarkEntry>> = Result.success(PagedResult(emptyList()))

    override suspend fun createBookmark(
        target: BookmarkTarget,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> {
        created += target
        return Result.success(
            BookmarkEntry(id = nextId, type = target.type, bookmarkableId = target.id),
        )
    }

    override suspend fun updateBookmark(
        id: String,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> {
        updated += id
        return Result.success(BookmarkEntry(id = id, type = BookmarkableType.POST, bookmarkableId = "p2"))
    }

    override suspend fun deleteBookmark(id: String): Result<Unit> {
        deleted += id
        return Result.success(Unit)
    }

    override suspend fun clearReminders(ids: List<String>): Result<Unit> = Result.success(Unit)
}

private class FakeTopicTracking(
    override val sourceId: String,
    private val markUnreadResult: Result<Unit> = Result.success(Unit),
) : TopicTrackingConnector {
    val visits = mutableListOf<String>()
    val unreadCalls = mutableListOf<Pair<String, Boolean>>()
    val levels = mutableListOf<Pair<String, Int>>()

    override suspend fun trackVisit(topicId: String): Result<Unit> {
        visits += topicId
        return Result.success(Unit)
    }

    override suspend fun markUnread(topicId: String, all: Boolean): Result<Unit> {
        unreadCalls += topicId to all
        return markUnreadResult
    }

    override suspend fun setNotificationLevel(
        topicId: String,
        level: ai.saniou.thread.domain.model.forum.TopicNotificationLevel,
    ): Result<Unit> {
        levels += topicId to level.apiValue
        return Result.success(Unit)
    }
}

private class FakeContentBlocks : ContentBlockRepository {
    val blocks = mutableListOf<ContentBlock>()
    val addedUserIds = mutableListOf<String>()

    override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(blocks)

    override suspend fun getBlocks(): List<ContentBlock> = blocks.toList()

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock {
        val block = ContentBlock(
            id = (blocks.size + 1).toLong(),
            type = ContentBlockType.KEYWORD,
            keywords = keywords,
        )
        blocks += block
        return block
    }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock {
        userId?.let { addedUserIds += it }
        val block = ContentBlock(
            id = (blocks.size + 1).toLong(),
            type = ContentBlockType.USER,
            userId = userId,
            userName = userName,
        )
        blocks += block
        return block
    }

    override suspend fun removeBlock(id: Long) {
        blocks.removeAll { it.id == id }
    }

    override suspend fun clearBlocks() {
        blocks.clear()
    }
}

private class FakeReplyPostRepository : PostRepository {
    val drafts: MutableList<PostDraft> = mutableListOf()

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult = PostResult(sourceId = sourceId)

    override suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult {
        drafts += draft
        return PostResult(sourceId = sourceId)
    }
}

/** Records the native pages the adapter asked for, so cursor math is observable. */
private class FakeSubComments(
    override val sourceId: String = "discourse",
    private val pages: Map<Int, SubCommentPage> = emptyMap(),
) : SubCommentConnector {
    val requestedPages = mutableListOf<Int>()

    override suspend fun getSubComments(
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> {
        requestedPages += page
        val value = pages[page]
            ?: return Result.failure(IllegalStateException("unexpected page $page"))
        return Result.success(value)
    }
}
