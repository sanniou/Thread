package ai.saniou.thread.feature.preview

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedSource
import ai.saniou.thread.feature.feed.FeedState
import ai.saniou.thread.feature.thread.ComposerState
import ai.saniou.thread.feature.thread.PostBadgeTone
import ai.saniou.thread.feature.thread.PostIdentityBadge
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.PostMedia
import ai.saniou.thread.feature.thread.PostQuote
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadPhase
import ai.saniou.thread.feature.thread.ThreadPollOption
import ai.saniou.thread.feature.thread.ThreadPoll
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadVariant

/** Tieba-like fixtures: floors, one-level nesting, PO-only, pages. */
internal val PreviewTiebaCapabilities = SourceCapabilities(
    supportsFeedAggregation = true,
    supportsLogin = true,
    supportsReplies = true,
    supportsAttachments = true,
    supportsPagination = true,
    supportsTopicCreation = true,
    commentPageSize = 30,
    hasSubComments = true,
    // The real Tieba source agrees sub-posts with `obj_type=2`; previews must match it or the
    // nested 赞/举报 actions disappear from every screenshot while working in production.
    supportsNestedReplyActions = true,
    hasUpvote = true,
    hasDownvote = true,
    hasPoOnly = true,
    hasJumpPage = true,
    supportsReport = true,
    // Tieba really submits a dislike (`submitDislike`); the feed fixture must keep the
    // same promise as `TiebaSource.capabilities`, or previews hide a working action.
    supportsNotInterested = true,
    // Tieba renders its own `#(name)` emoticon tokens; the preview must match the real
    // source or the composer's 表情 tab disappears from every screenshot.
    supportsEmoticonTokens = true,
)

/** Discourse-like fixtures: post numbers, tree nesting, filters, polls, drafts. */
internal val PreviewDiscourseCapabilities = SourceCapabilities(
    supportsFeedAggregation = true,
    supportsReplies = true,
    supportsAttachments = true,
    supportsPagination = true,
    feed = FeedCapabilities(
        filters = setOf(
            FeedFilter.LATEST,
            FeedFilter.NEW,
            FeedFilter.UNREAD,
            FeedFilter.UNSEEN,
            FeedFilter.HOT,
            FeedFilter.TOP,
        ),
        supportsSort = true,
        supportsPeriod = true,
        supportsTags = true,
        supportsCategories = true,
        supportsSubset = true,
    ),
    supportsTopicWindow = true,
    supportsTopicTracking = true,
    supportsServerBookmarks = true,
    supportsServerDrafts = true,
    supportsPostActions = true,
    supportsPostEditing = true,
    supportsNotifications = true,
    supportsReport = true,
    hasSubComments = true,
    hasUpvote = true,
    hasPoll = true,
    supportsPollVoting = true,
    supportsPostReactions = true,
    supportsTopicVote = true,
    supportsAcceptedAnswer = true,
    // Discourse 真实来源声明了两个可选插件路由；预览必须同承诺，否则 平铺/树形 与
    // 本主题内搜索在截图里消失，而生产页面其实有它们。
    supportsNestedTree = true,
    supportsTopicSearch = true,
    supportsMiniApps = true,
    // 1.4 的四个 Discourse 插件能力：目录、AI 总结、编辑历史、MessageBus 实时更新。
    // 预览与真实来源同承诺，否则这些入口只在生产页面出现，截图与测试都看不到。
    supportsTopicViewFilters = true,
    supportsPostRevisions = true,
    supportsTopicSummary = true,
    supportsTopicLive = true,
    commentPageSize = 20,
)

internal val PreviewSources = listOf(
    FeedSource("tieba", "贴吧", ThreadSource.Tieba, PreviewTiebaCapabilities, unreadCount = 12),
    FeedSource("discourse", "Linux.do", ThreadSource.Discourse, PreviewDiscourseCapabilities),
    FeedSource("nmb", "NMBXD", ThreadSource.Nmbxd, SourceCapabilities(supportsFeedAggregation = true)),
)

internal fun previewFeedItem(
    index: Int,
    unread: Boolean = index < 3,
    saved: Boolean = index == 1,
): FeedItem {
    val sources = listOf(
        Triple("tieba", "贴吧", "吧名"),
        Triple("discourse", "Linux.do", "开发调优"),
        Triple("nmb", "NMBXD", "综合版1"),
    )
    val (sourceId, sourceName, channel) = sources[index % sources.size]
    return FeedItem(
        id = "$sourceId:$index",
        sourceId = sourceId,
        sourceName = sourceName,
        channelName = channel,
        title = listOf(
            "桌面端多窗口阅读体验的下一步",
            "有没有人试过在 Compose 里做虚拟化楼层流",
            "这周的开源项目盘点：七个值得收藏的仓库",
            "求助：Discourse 的 nested reply 怎么只展开两层",
            "把「只看楼主」做成一个持久化状态合理吗",
            "浅谈移动端输入法与发送按钮的位置",
        )[index % 6],
        excerpt = "这里是一行摘要，用来验证 FeedRow 只保留一行正文并且不挤压标题。",
        authorName = listOf("alice", "bob", "carol")[index % 3],
        replyCount = 12L + index * 7,
        timeLabel = "${index + 1} 小时前",
        unread = unread,
        visited = !unread,
        saved = saved,
        tags = if (index % 2 == 0) listOf("经验", "讨论") else listOf("求助"),
        pinned = index == 0,
        link = "https://example.test/t/$index",
    )
}

internal val PreviewFeedState = FeedState(
    sources = PreviewSources,
    items = List(8) { previewFeedItem(it) },
    phase = ai.saniou.thread.feature.feed.FeedLoadPhase.Ready,
    hasMore = true,
)

internal fun previewHeader(
    capabilities: SourceCapabilities = PreviewTiebaCapabilities,
    variant: ThreadVariant = ThreadVariant.Discussion,
): ThreadHeader = ThreadHeader(
    topicId = "1001",
    sourceId = if (capabilities.hasPoOnly) "tieba" else "discourse",
    sourceName = if (capabilities.hasPoOnly) "贴吧" else "Linux.do",
    accent = if (capabilities.hasPoOnly) ThreadSource.Tieba else ThreadSource.Discourse,
    channelName = "开发调优",
    title = "Thread 2.0 的阅读列应该多宽？",
    authorName = "alice",
    replyCount = 24,
    viewCount = 3_200,
    lastReplyLabel = "2 小时前",
    tags = listOf("设计", "Compose"),
    variant = variant,
    link = "https://example.test/t/1001",
)

internal fun previewPosts(): List<ThreadPost> = listOf(
    ThreadPost(
        id = "op-1001",
        topicId = "1001",
        kind = PostKind.Original,
        floor = 1,
        authorId = "u1",
        authorName = "alice",
        identityBadges = listOf(
            PostIdentityBadge("楼主", PostBadgeTone.Accent),
            PostIdentityBadge("LV7", PostBadgeTone.Neutral),
        ),
        timeLabel = "3 小时前",
        body = "正文是阅读页的主角。42em、24 的行高、16 的段间距，配上 720 的最大宽度，" +
            "在 1280 的窗口里刚好落在视觉中心。\n\n这是第二段，用来验证多段文本的行高与选择行为。",
        images = listOf(PostMedia("m1", "https://example.test/1.jpg", width = 1600, height = 900)),
        poll = ThreadPoll(
            name = "reading-width",
            question = "你更习惯哪种阅读宽度？",
            options = listOf(
                ThreadPollOption("a", "42em（推荐）", 0.62f, 128),
                ThreadPollOption("b", "36em", 0.24f, 50),
                ThreadPollOption("c", "不限宽", 0.14f, 28),
            ),
            totalVotes = 206,
        ),
        likeCount = 42,
        liked = true,
        saved = true,
        link = "https://example.test/t/1001",
    ),
    ThreadPost(
        id = "r2",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        identityBadges = listOf(PostIdentityBadge("LV3", PostBadgeTone.Neutral)),
        timeLabel = "2 小时前",
        body = "我投 42em 一票。再宽眼睛会来回扫。",
        quote = PostQuote(
            postId = "op-1001",
            authorName = "alice",
            excerpt = "正文是阅读页的主角。42em、24 的行高……",
            refLabel = "#1",
        ),
        likeCount = 8,
        nestedReplies = listOf(
            ThreadNestedReply(
                id = "r2-1",
                authorName = "alice",
                body = "同意，阅读列再宽就会失去焦点。",
                timeLabel = "1 小时前",
                depth = 0,
                replyToName = "bob",
            ),
            ThreadNestedReply(
                id = "r2-2",
                authorName = "carol",
                body = "手机上其实无所谓，反正只有一列。",
                timeLabel = "40 分钟前",
                depth = 1,
                replyToName = "alice",
            ),
        ),
        nestedTotal = 5,
        nestedTotalKnown = true,
        link = "https://example.test/t/1001#floor-2",
    ),
    ThreadPost(
        id = "r3",
        topicId = "1001",
        kind = PostKind.Reply,
        floor = 3,
        authorId = "u3",
        authorName = "carol",
        identityBadges = listOf(PostIdentityBadge("楼主", PostBadgeTone.Accent)),
        timeLabel = "1 小时前",
        body = "补充一下：行动栏只保留一条，顶部不再重复回复按钮。",
        likeCount = 3,
        link = "https://example.test/t/1001#floor-3",
    ),
)

internal fun previewThreadState(
    capabilities: SourceCapabilities = PreviewTiebaCapabilities,
    variant: ThreadVariant = ThreadVariant.Discussion,
): ThreadState = ThreadState(
    header = previewHeader(capabilities, variant),
    dialect = threadDialect(capabilities),
    posts = previewPosts(),
    phase = ThreadPhase.Ready,
    pageIndex = 1,
    totalPages = 3,
    hasNext = true,
    firstUnreadPostId = "r2",
    composer = ComposerState(expanded = false, text = ""),
    // Production fills this from the source's paging profile; a preview without it
    // renders the ⋯ menu's 跳转 entry but the reducer refuses to open the dialog,
    // which is exactly the kind of dead control previews exist to catch.
    jumpCapability = if (capabilities.hasJumpPage) {
        JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE)
    } else {
        null
    },
)
