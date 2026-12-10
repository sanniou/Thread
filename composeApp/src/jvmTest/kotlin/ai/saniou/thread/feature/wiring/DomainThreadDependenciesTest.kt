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
 * Thread action adapter: every menu action must reach the real connector (or fail
 * loudly), original-post ids must be translated, and markRead must hit both the
 * visit tracker and the local last-read marker.
 */
class DomainThreadDependenciesTest {

    @Test
    fun shareWithoutAPlatformPortFailsInsteadOfPretending() {
        val result = threadDependencies().share("标题", "https://example.test/t/1")

        assertTrue(result.isFailure)
        assertEquals("当前宿主没有接入分享", result.exceptionOrNull()?.message)
    }

    @Test
    fun likeAndUnlikeCallThePostActionConnector() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

        assertNull(dependencies.setPostLiked(SetLike("t1", "p2", liked = true)).getOrThrow())
        assertNull(dependencies.setPostLiked(SetLike("t1", "p2", liked = false)).getOrThrow())

        assertEquals(listOf("p2"), actions.likes)
        assertEquals(listOf("p2"), actions.unlikes)
    }

    @Test
    fun originalPostUsesTheTopicIdAsServerPostId() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.setPostLiked(SetLike("t1", "op-t1", liked = true)).getOrThrow()

        assertEquals(listOf("t1"), actions.likes)
    }

    @Test
    fun saveCreatesPostBookmarkUpdatesItAndDeletesIt() = runTest {
        val bookmarks = FakeBookmarks("discourse")
        val dependencies = threadDependencies(bookmarks = bookmarks)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(bookmarks = bookmarks)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(bookmarks = bookmarks)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.reportPost("t1", "p2").getOrThrow()

        assertEquals(0, actions.reports.single().reasonId)
    }

    @Test
    fun chosenReportReasonAndMessageAreSubmitted() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

        assertEquals(
            listOf(
                ai.saniou.thread.feature.thread.ReportReason(id = 7, label = "垃圾内容", requiresMessage = true),
                ai.saniou.thread.feature.thread.ReportReason(id = 8, label = "其他"),
            ),
            dependencies.reportReasons("t1").getOrThrow(),
        )
    }

    @Test
    fun deletePostCallsTheConnectorWithTheRealPostId() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.deletePost("t1", "p2").getOrThrow()
        dependencies.deletePost("t1", "op-t1").getOrThrow()

        assertEquals(listOf("p2", "t1"), actions.deleted)
    }

    @Test
    fun recoverPostTranslatesTheOriginalIdAndKeepsTheServerFailure() = runTest {
        val actions = FakePostActions("discourse")
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(actions = actions)
        dependencies.loadThread(threadRequest()).getOrThrow()

        val result = dependencies.editPost("t1", "p2", "nope")

        assertTrue(result.isFailure)
        assertEquals("您不能编辑该帖子的作者", result.exceptionOrNull()?.message)
    }

    @Test
    fun missingConnectorsFailInsteadOfFakingSuccess() = runTest {
        val dependencies = threadDependencies()
        dependencies.loadThread(threadRequest()).getOrThrow()

        assertTrue(dependencies.setPostLiked(SetLike("t1", "p2", liked = true)).isFailure)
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
        val dependencies = threadDependencies(repository = repository, tracking = tracking)
        dependencies.loadThread(threadRequest()).getOrThrow()

        dependencies.markRead("discourse", "t1", setOf("p2")).getOrThrow()

        assertEquals(listOf("t1"), tracking.visits)
        assertEquals(listOf(Triple("discourse", "t1", "p2")), repository.lastReadUpdates)
    }

    @Test
    fun settingAWatchLevelReachesTheTrackingConnector() = runTest {
        val tracking = FakeTopicTracking("discourse")
        val dependencies = threadDependencies(tracking = tracking)

        dependencies.setWatchLevel("discourse", "t1", ThreadWatchLevel.Watching).getOrThrow()

        assertEquals(listOf("t1" to 3), tracking.levels)
    }

    @Test
    fun settingAWatchLevelWithoutTheConnectorFailsInsteadOfPretending() = runTest {
        val dependencies = threadDependencies()

        val failure = dependencies
            .setWatchLevel("tieba", "t1", ThreadWatchLevel.Muted)
            .exceptionOrNull()

        assertTrue(failure is UnsupportedOperationException)
    }

    @Test
    fun markingATopicUnreadResetsTheServerAndTheLocalMarker() = runTest {
        val repository = FakeThreadTopicRepository()
        val tracking = FakeTopicTracking("discourse")
        val dependencies = threadDependencies(repository = repository, tracking = tracking)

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
        val dependencies = threadDependencies(repository = repository, tracking = tracking)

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
        val dependencies = threadDependencies(repository = repository, tracking = tracking)
        dependencies.loadThread(threadRequest()).getOrThrow()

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
        val dependencies = threadDependencies(repository = repository, blocks = blocks)
        assertEquals(
            listOf("op-t1", "p2", "p3"),
            dependencies.loadThread(threadRequest()).getOrThrow().posts.map { it.id },
        )

        dependencies.blockAuthor("discourse", "a2").getOrThrow()

        assertEquals(listOf("a2"), blocks.addedUserIds)
        // A blocked floor keeps its place as a 已屏蔽 row: a silently missing floor reads as a
        // lost reply, so the row stays and explains itself instead of vanishing.
        val reloaded = dependencies.loadThread(threadRequest()).getOrThrow()
        assertEquals(listOf("op-t1", "p2", "p3"), reloaded.posts.map { it.id })
        assertEquals("用户 a2", reloaded.posts[1].blockedReason)
        assertNull(reloaded.posts[0].blockedReason)
    }

    @Test
    fun blockPostWritesAPostScopedRuleAndHidesOnlyThatFloor() = runTest {
        val blocks = FakeContentBlocks()
        val repository = FakeThreadTopicRepository()
        val dependencies = threadDependencies(repository = repository, blocks = blocks)

        dependencies.blockPost("discourse", "p2").getOrThrow()

        assertEquals(listOf("p2"), blocks.addedPostIds)
        assertEquals(ContentBlockScopeKind.POST, blocks.blocks.single().scope.kind)
        assertEquals("p2", blocks.blocks.single().scope.targetId)
        // On the next read only that floor is hidden; its neighbours stay intact.
        val reloaded = dependencies.loadThread(threadRequest()).getOrThrow()
        assertEquals(listOf("op-t1", "p2", "p3"), reloaded.posts.map { it.id })
        assertEquals("楼层 p2", reloaded.posts[1].blockedReason)
        assertNull(reloaded.posts[2].blockedReason)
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
        val dependencies = threadDependencies(repository = repository, blocks = blocks)

        val page = dependencies.loadThread(threadRequest()).getOrThrow()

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

        val page = threadDependencies(repository = repository, blocks = blocks)
            .loadThread(threadRequest())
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

        val page = threadDependencies(repository = repository, blocks = blocks)
            .loadThread(threadRequest())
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

        val named = threadDependencies(repository = repository, blocks = byName)
            .loadThread(threadRequest())
            .getOrThrow()
        val identified = threadDependencies(repository = repository, blocks = byId)
            .loadThread(threadRequest())
            .getOrThrow()

        // A rule that names the display text must not hide anything — two boards may share a name.
        assertNull(named.posts[1].blockedReason)
        assertNotNull(identified.posts[1].blockedReason)
    }

}
